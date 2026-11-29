"""Servidor: cuentas por HTTP y partidas en vivo por WebSocket.

Mensajes del teléfono al servidor (JSON, campo "t"):
  buscar              → entra a la cola para jugar contra otra persona
  cancelar            → sale de la cola
  maquina             → empieza una partida contra la computadora
  jugar   {uid, lugar?, objetivo?}
  atacar  {atacante, objetivo?}   (sin objetivo = directo al jugador)
  fin_turno
  rendirse
Mensajes del servidor al teléfono:
  hola     {usuario}               al conectar
  esperando                        estás en la cola
  cancelado
  estado   {partida, eventos}      cada vez que cambia algo (eventos = textos nuevos para leer)
  error    {texto}
"""
from __future__ import annotations

import asyncio
import itertools
import os
from dataclasses import dataclass, field

from fastapi import FastAPI, Header, HTTPException, WebSocket, WebSocketDisconnect
from pydantic import BaseModel

from . import maquina
from .cartas import CATALOGO, MAZO_INICIAL
from .motor import ErrorJugada, Partida
from .usuarios import ErrorUsuario, Usuarios

MAQUINA = "Máquina"
ESPERA_RECONEXION = float(os.environ.get("TCG_ESPERA_RECONEXION", "60"))
PAUSA_MAQUINA = float(os.environ.get("TCG_PAUSA_MAQUINA", "1.0"))

usuarios = Usuarios(os.environ.get("TCG_DB", os.path.join(os.path.dirname(__file__), "..", "tcg.db")))
app = FastAPI(title="Juego TCG")
_ids = itertools.count(1)


@dataclass
class Mesa:
    id: int
    partida: Partida
    nombres: list[str]                       # índice 0 y 1; MAQUINA si es la computadora
    leidos: list[int] = field(default_factory=lambda: [0, 0])  # eventos ya enviados a cada uno
    abandono: dict[int, asyncio.Task] = field(default_factory=dict)
    guardada: bool = False

    @property
    def contra_maquina(self) -> bool:
        return MAQUINA in self.nombres

    def indice(self, nombre: str) -> int:
        return self.nombres.index(nombre)


class Sala:
    def __init__(self):
        self.conexiones: dict[str, WebSocket] = {}
        self.cola: list[str] = []
        self.mesa_de: dict[str, Mesa] = {}

    async def enviar(self, nombre: str, mensaje: dict):
        ws = self.conexiones.get(nombre)
        if ws is not None:
            try:
                await ws.send_json(mensaje)
            except Exception:
                pass

    async def publicar(self, mesa: Mesa, completo_para: str | None = None):
        """Manda el estado a los dos jugadores, con los eventos que cada uno todavía no recibió."""
        p = mesa.partida
        for i, nombre in enumerate(mesa.nombres):
            if nombre == MAQUINA:
                continue
            nuevos = p.eventos[mesa.leidos[i]:]
            if nombre == completo_para:
                nuevos = p.eventos[-8:]
            mesa.leidos[i] = len(p.eventos)
            await self.enviar(nombre, {"t": "estado", "mesa": mesa.id, "partida": p.vista(i), "eventos": nuevos})
        if p.ganador is not None:
            self._cerrar(mesa)

    def _cerrar(self, mesa: Mesa):
        if not mesa.guardada:
            mesa.guardada = True
            g = mesa.nombres[mesa.partida.ganador]
            pe = mesa.nombres[1 - mesa.partida.ganador]
            usuarios.guardar_resultado(g, pe, mesa.contra_maquina)
        for t in mesa.abandono.values():
            t.cancel()
        for n in mesa.nombres:
            if self.mesa_de.get(n) is mesa:
                del self.mesa_de[n]

    async def nueva_mesa(self, a: str, b: str):
        mesa = Mesa(next(_ids), Partida(a, b), [a, b])
        for n in (a, b):
            if n != MAQUINA:
                self.mesa_de[n] = mesa
        await self.publicar(mesa)
        await self.turno_maquina(mesa)

    async def turno_maquina(self, mesa: Mesa):
        p = mesa.partida
        if MAQUINA not in mesa.nombres or p.ganador is not None:
            return
        i = mesa.indice(MAQUINA)
        if p.turno == i:
            await asyncio.sleep(PAUSA_MAQUINA)
            maquina.jugar_turno(p, i)
            await self.publicar(mesa)

    async def conectar(self, nombre: str, ws: WebSocket):
        viejo = self.conexiones.get(nombre)
        self.conexiones[nombre] = ws
        if viejo is not None and viejo is not ws:
            try:
                await viejo.close(code=4001, reason="Entraste desde otro lugar")
            except Exception:
                pass
        await self.enviar(nombre, {"t": "hola", "usuario": nombre})
        mesa = self.mesa_de.get(nombre)
        if mesa is not None:   # volvió a una partida en curso
            i = mesa.indice(nombre)
            tarea = mesa.abandono.pop(i, None)
            if tarea:
                tarea.cancel()
            await self.publicar(mesa, completo_para=nombre)

    async def desconectar(self, nombre: str, ws: WebSocket):
        if self.conexiones.get(nombre) is not ws:
            return  # ya lo reemplazó una conexión nueva
        del self.conexiones[nombre]
        if nombre in self.cola:
            self.cola.remove(nombre)
        mesa = self.mesa_de.get(nombre)
        if mesa is not None:
            i = mesa.indice(nombre)
            mesa.abandono[i] = asyncio.create_task(self._abandono(mesa, i))

    async def _abandono(self, mesa: Mesa, i: int):
        await asyncio.sleep(ESPERA_RECONEXION)
        mesa.partida.rendirse(i, "abandonó la partida")
        mesa.abandono.pop(i, None)
        await self.publicar(mesa)

    async def mensaje(self, nombre: str, m: dict):
        t = m.get("t")
        mesa = self.mesa_de.get(nombre)
        if t == "buscar":
            if mesa:
                raise ErrorJugada("Ya estás en una partida.")
            if nombre not in self.cola:
                self.cola.append(nombre)
            if len(self.cola) >= 2:
                a, b = self.cola.pop(0), self.cola.pop(0)
                await self.nueva_mesa(a, b)
            else:
                await self.enviar(nombre, {"t": "esperando"})
        elif t == "cancelar":
            if nombre in self.cola:
                self.cola.remove(nombre)
            await self.enviar(nombre, {"t": "cancelado"})
        elif t == "maquina":
            if mesa:
                raise ErrorJugada("Ya estás en una partida.")
            if nombre in self.cola:
                self.cola.remove(nombre)
            await self.nueva_mesa(nombre, MAQUINA)
        elif t in ("jugar", "atacar", "fin_turno", "rendirse"):
            if mesa is None:
                raise ErrorJugada("No estás en ninguna partida.")
            p, i = mesa.partida, mesa.indice(nombre)
            if t == "jugar":
                p.jugar_carta(i, int(m["uid"]), m.get("lugar"), m.get("objetivo"))
            elif t == "atacar":
                p.atacar(i, int(m["atacante"]), m.get("objetivo"))
            elif t == "fin_turno":
                p.terminar_turno(i)
            else:
                p.rendirse(i)
            await self.publicar(mesa)
            await self.turno_maquina(mesa)
        else:
            raise ErrorJugada("Mensaje desconocido.")


sala = Sala()


# ---------------- HTTP ----------------
class Credenciales(BaseModel):
    usuario: str
    contrasena: str


def _usuario(authorization: str | None) -> str:
    token = (authorization or "").removeprefix("Bearer ").strip()
    nombre = usuarios.por_token(token)
    if nombre is None:
        raise HTTPException(401, "Tenés que iniciar sesión.")
    return nombre


@app.get("/api/salud")
def salud():
    return {"ok": True}


@app.post("/api/registro")
def registro(c: Credenciales):
    try:
        return {"token": usuarios.registrar(c.usuario, c.contrasena), "usuario": c.usuario.strip()}
    except ErrorUsuario as e:
        raise HTTPException(400, str(e))


@app.post("/api/login")
def login(c: Credenciales):
    try:
        token = usuarios.entrar(c.usuario, c.contrasena)
    except ErrorUsuario as e:
        raise HTTPException(401, str(e))
    return {"token": token, "usuario": usuarios.por_token(token)}


@app.post("/api/salir")
def salir(authorization: str | None = Header(None)):
    _usuario(authorization)
    usuarios.salir((authorization or "").removeprefix("Bearer ").strip())
    return {"ok": True}


@app.get("/api/yo")
def yo(authorization: str | None = Header(None)):
    nombre = _usuario(authorization)
    return {"usuario": nombre, **usuarios.estadisticas(nombre)}


@app.get("/api/cartas")
def cartas():
    return {"cartas": [c.a_dict() for c in CATALOGO.values()], "mazo": MAZO_INICIAL}


# ---------------- WebSocket ----------------
@app.websocket("/ws")
async def ws(websocket: WebSocket, token: str = ""):
    nombre = usuarios.por_token(token)
    await websocket.accept()
    if nombre is None:
        await websocket.close(code=4401, reason="Sesión no válida")
        return
    await sala.conectar(nombre, websocket)
    try:
        while True:
            m = await websocket.receive_json()
            try:
                await sala.mensaje(nombre, m)
            except (ErrorJugada, KeyError, ValueError, TypeError) as e:
                texto = str(e) if isinstance(e, ErrorJugada) else "Mensaje mal armado."
                await websocket.send_json({"t": "error", "texto": texto})
    except (WebSocketDisconnect, RuntimeError):
        pass
    finally:
        await sala.desconectar(nombre, websocket)
