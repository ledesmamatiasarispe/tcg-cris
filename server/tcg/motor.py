"""Motor del juego: el campo, los turnos y las reglas. El servidor es la única autoridad:
los teléfonos solo piden acciones y reciben el estado.

Reglas base:
- Cada jugador empieza con 20 de vida, un mazo de 20 cartas y 4 cartas en la mano
  (el que juega segundo recibe 5).
- Al empezar tu turno: tu maná máximo sube 1 (hasta 10), se recarga, y robás una carta.
  Si no quedan cartas en el mazo, perdés 2 de vida en su lugar.
- Las criaturas van al campo (hasta 5 lugares). No pueden atacar el turno en que entran.
- Cada criatura ataca una vez por turno, a una criatura rival o directo al jugador.
  En un combate entre criaturas las dos se hacen daño.
- Gana quien deja al rival en 0 de vida, o si el rival se rinde o abandona.
"""
from __future__ import annotations

import random
from dataclasses import dataclass, field

from .cartas import CATALOGO, MAZO_INICIAL, Efecto, Instancia, Tipo

VIDA_INICIAL = 20
MANA_MAXIMO = 10
LUGARES_CAMPO = 5
MANO_MAXIMA = 10
DANO_MAZO_VACIO = 2


class ErrorJugada(Exception):
    """La acción no es válida. El mensaje se le muestra (y lee) al jugador."""


@dataclass
class Jugador:
    nombre: str
    mazo: list[Instancia] = field(default_factory=list)
    mano: list[Instancia] = field(default_factory=list)
    campo: list[Instancia | None] = field(default_factory=lambda: [None] * LUGARES_CAMPO)
    cementerio: list[Instancia] = field(default_factory=list)
    vida: int = VIDA_INICIAL
    mana: int = 0
    mana_max: int = 0

    def criaturas(self) -> list[Instancia]:
        return [c for c in self.campo if c is not None]

    def buscar_en_campo(self, uid: int) -> tuple[int, Instancia]:
        for i, c in enumerate(self.campo):
            if c is not None and c.uid == uid:
                return i, c
        raise ErrorJugada("Esa criatura no está en el campo.")


class Partida:
    def __init__(self, nombre_a: str, nombre_b: str, semilla: int | None = None):
        self.rng = random.Random(semilla)
        self.jugadores = [Jugador(nombre_a), Jugador(nombre_b)]
        for j in self.jugadores:
            j.mazo = [Instancia(CATALOGO[i]) for i in MAZO_INICIAL]
            self.rng.shuffle(j.mazo)
        self.turno = self.rng.randrange(2)   # índice del jugador que juega
        self.numero_turno = 0
        self.ganador: int | None = None
        self.eventos: list[str] = []          # registro de lo que pasó, en texto para leer
        for _ in range(4):
            self._robar(0)
            self._robar(1)
        self._robar(1 - self.turno)           # compensación para el que juega segundo
        self._empezar_turno()

    # ---------- utilidades ----------
    def rival(self, i: int) -> int:
        return 1 - i

    def _evento(self, texto: str):
        self.eventos.append(texto)

    def _robar(self, i: int):
        j = self.jugadores[i]
        if not j.mazo:
            j.vida -= DANO_MAZO_VACIO
            self._evento(f"{j.nombre} no tiene cartas en el mazo y pierde {DANO_MAZO_VACIO} de vida.")
            self._revisar_fin()
            return
        c = j.mazo.pop()
        if len(j.mano) >= MANO_MAXIMA:
            j.cementerio.append(c)
            self._evento(f"{j.nombre} tiene la mano llena: {c.carta.nombre} va al cementerio.")
        else:
            j.mano.append(c)

    def _empezar_turno(self):
        self.numero_turno += 1
        j = self.jugadores[self.turno]
        j.mana_max = min(MANA_MAXIMO, j.mana_max + 1)
        j.mana = j.mana_max
        for c in j.criaturas():
            c.puede_atacar = True
        self._evento(f"Turno {self.numero_turno}: juega {j.nombre}.")
        self._robar(self.turno)

    def _revisar_fin(self):
        if self.ganador is not None:
            return
        for i, j in enumerate(self.jugadores):
            if j.vida <= 0:
                self.ganador = self.rival(i)
                self._evento(f"{j.nombre} se quedó sin vida. Gana {self.jugadores[self.ganador].nombre}.")
                return

    def _limpiar_muertas(self):
        for j in self.jugadores:
            for k, c in enumerate(j.campo):
                if c is not None and c.vida <= 0:
                    j.campo[k] = None
                    c.vida = c.carta.vida
                    j.cementerio.append(c)
                    self._evento(f"{c.carta.nombre} de {j.nombre} muere.")

    def _validar_turno(self, i: int):
        if self.ganador is not None:
            raise ErrorJugada("La partida ya terminó.")
        if i != self.turno:
            raise ErrorJugada("No es tu turno.")

    # ---------- acciones ----------
    def jugar_carta(self, i: int, uid: int, lugar: int | None = None, objetivo: int | None = None):
        self._validar_turno(i)
        j, r = self.jugadores[i], self.jugadores[self.rival(i)]
        inst = next((c for c in j.mano if c.uid == uid), None)
        if inst is None:
            raise ErrorJugada("Esa carta no está en tu mano.")
        carta = inst.carta
        if carta.coste > j.mana:
            raise ErrorJugada(f"No te alcanza el maná: {carta.nombre} cuesta {carta.coste} y tenés {j.mana}.")

        if carta.tipo == Tipo.CRIATURA:
            libres = [k for k, c in enumerate(j.campo) if c is None]
            if not libres:
                raise ErrorJugada("Tu campo está lleno.")
            if lugar is None:
                lugar = libres[0]
            if not (0 <= lugar < LUGARES_CAMPO) or j.campo[lugar] is not None:
                raise ErrorJugada("Ese lugar del campo no está libre.")
            j.mano.remove(inst)
            j.mana -= carta.coste
            inst.puede_atacar = False
            j.campo[lugar] = inst
            self._evento(f"{j.nombre} juega {carta.nombre}, ataque {carta.ataque} vida {carta.vida}, en el lugar {lugar + 1}.")
        else:
            victima = None
            if carta.necesita_objetivo:
                if objetivo is None:
                    raise ErrorJugada("Elegí una criatura rival como objetivo.")
                _, victima = r.buscar_en_campo(objetivo)
            j.mano.remove(inst)
            j.mana -= carta.coste
            j.cementerio.append(inst)
            self._evento(f"{j.nombre} lanza {carta.nombre}.")
            self._aplicar_efecto(i, carta.efecto, carta.valor, victima)
        self._limpiar_muertas()
        self._revisar_fin()

    def _aplicar_efecto(self, i: int, efecto: Efecto, valor: int, victima: Instancia | None):
        j, r = self.jugadores[i], self.jugadores[self.rival(i)]
        if efecto == Efecto.DANO_RIVAL:
            r.vida -= valor
            self._evento(f"{r.nombre} recibe {valor} de daño. Le queda {r.vida} de vida.")
        elif efecto == Efecto.DANO_CRIATURA and victima is not None:
            victima.vida -= valor
            self._evento(f"{victima.carta.nombre} recibe {valor} de daño.")
        elif efecto == Efecto.CURAR:
            j.vida = min(VIDA_INICIAL, j.vida + valor)
            self._evento(f"{j.nombre} se cura. Tiene {j.vida} de vida.")
        elif efecto == Efecto.ROBAR:
            for _ in range(valor):
                self._robar(i)
            self._evento(f"{j.nombre} roba {valor} cartas.")

    def atacar(self, i: int, atacante: int, objetivo: int | None):
        """objetivo None = atacar directo al jugador rival."""
        self._validar_turno(i)
        j, r = self.jugadores[i], self.jugadores[self.rival(i)]
        _, a = j.buscar_en_campo(atacante)
        if not a.puede_atacar:
            raise ErrorJugada(f"{a.carta.nombre} no puede atacar todavía.")
        a.puede_atacar = False
        if objetivo is None:
            r.vida -= a.carta.ataque
            self._evento(f"{a.carta.nombre} ataca a {r.nombre} y le hace {a.carta.ataque}. Le queda {r.vida} de vida.")
        else:
            _, d = r.buscar_en_campo(objetivo)
            d.vida -= a.carta.ataque
            a.vida -= d.carta.ataque
            self._evento(f"{a.carta.nombre} ataca a {d.carta.nombre}: le hace {a.carta.ataque} y recibe {d.carta.ataque}.")
        self._limpiar_muertas()
        self._revisar_fin()

    def terminar_turno(self, i: int):
        self._validar_turno(i)
        self.turno = self.rival(i)
        self._empezar_turno()

    def rendirse(self, i: int, motivo: str = "se rinde"):
        if self.ganador is not None:
            return
        self.ganador = self.rival(i)
        self._evento(f"{self.jugadores[i].nombre} {motivo}. Gana {self.jugadores[self.ganador].nombre}.")

    # ---------- lo que ve cada jugador ----------
    def vista(self, i: int) -> dict:
        """Estado visto por el jugador i: su mano completa, de la del rival solo la cantidad."""
        def jugador(k: int, propio: bool) -> dict:
            p = self.jugadores[k]
            d = {
                "nombre": p.nombre, "vida": p.vida, "mana": p.mana, "mana_max": p.mana_max,
                "mazo": len(p.mazo), "mano_cantidad": len(p.mano),
                "campo": [c.a_dict() if c else None for c in p.campo],
                "cementerio": [c.carta.id for c in p.cementerio],
            }
            if propio:
                d["mano"] = [c.a_dict() for c in p.mano]
            return d
        return {
            "yo": jugador(i, True),
            "rival": jugador(self.rival(i), False),
            "mi_turno": self.turno == i and self.ganador is None,
            "numero_turno": self.numero_turno,
            "terminada": self.ganador is not None,
            "gane": None if self.ganador is None else self.ganador == i,
        }
