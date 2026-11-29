"""Motor base: el campo, las zonas, la memoria y los turnos. NO son las reglas finales.

El servidor es la única autoridad: los teléfonos piden acciones y reciben el estado.

Zonas de cada jugador:
  mazo (oculto) · mazo de huevos (oculto) · mano (oculta al rival) · escudos (ocultos)
  crianza (una pila) · batalla (varias pilas) · descarte (a la vista)

Memoria compartida (de -10 a 10), contada desde el jugador que tiene el turno:
  - Pagar baja la memoria. Si queda por debajo de 0, el turno pasa al rival
    con esa misma cantidad a su favor.
  - Pasar el turno a mano deja al rival con 3.

Lo que la base hace sola: robar al empezar el turno, enderezar tus pilas, cobrar
memoria al jugar o evolucionar (y robar 1 al evolucionar), pasar el turno por memoria.
El combate y los efectos de las cartas todavía se hacen a mano (girar, romper escudo, descartar).
"""
from __future__ import annotations

import random
from dataclasses import dataclass, field

from .cartas import CATALOGO, MAZO_HUEVOS, MAZO_PRINCIPAL, Instancia, Pila, Tipo

MEMORIA_MAXIMA = 10
MEMORIA_AL_PASAR = 3
MANO_INICIAL = 5
ESCUDOS = 5


class ErrorJugada(Exception):
    """La acción no es válida. El mensaje se le muestra (y lee) al jugador."""


@dataclass
class Jugador:
    nombre: str
    mazo: list[Instancia] = field(default_factory=list)
    huevos: list[Instancia] = field(default_factory=list)
    mano: list[Instancia] = field(default_factory=list)
    escudos: list[Instancia] = field(default_factory=list)
    crianza: Pila | None = None
    batalla: list[Pila] = field(default_factory=list)
    descarte: list[Instancia] = field(default_factory=list)

    def pila(self, uid: int) -> tuple[str, Pila]:
        if self.crianza is not None and self.crianza.uid == uid:
            return "crianza", self.crianza
        for p in self.batalla:
            if p.uid == uid:
                return "batalla", p
        raise ErrorJugada("Esa pila no está en tu campo.")

    def de_mano(self, uid: int) -> Instancia:
        for c in self.mano:
            if c.uid == uid:
                return c
        raise ErrorJugada("Esa carta no está en tu mano.")


class Partida:
    def __init__(self, nombre_a: str, nombre_b: str, semilla: int | None = None):
        self.rng = random.Random(semilla)
        self.jugadores = [Jugador(nombre_a), Jugador(nombre_b)]
        for j in self.jugadores:
            j.mazo = [Instancia(CATALOGO[i]) for i in MAZO_PRINCIPAL]
            j.huevos = [Instancia(CATALOGO[i]) for i in MAZO_HUEVOS]
            self.rng.shuffle(j.mazo)
            self.rng.shuffle(j.huevos)
            j.escudos = [j.mazo.pop() for _ in range(ESCUDOS)]
            j.mano = [j.mazo.pop() for _ in range(MANO_INICIAL)]
        self.turno = self.rng.randrange(2)
        self.memoria = 0            # siempre desde el punto de vista de quien tiene el turno
        self.numero_turno = 0
        self.ganador: int | None = None
        self.eventos: list[str] = []
        self._empezar_turno(robar=False)   # el primero no roba

    # ---------- utilidades ----------
    def rival(self, i: int) -> int:
        return 1 - i

    def _evento(self, texto: str):
        self.eventos.append(texto)

    def _robar(self, i: int):
        j = self.jugadores[i]
        if not j.mazo:
            self._evento(f"{j.nombre} no puede robar: no le quedan cartas en el mazo.")
            self._ganar(self.rival(i), f"{j.nombre} se quedó sin mazo")
            return
        j.mano.append(j.mazo.pop())

    def _ganar(self, i: int, motivo: str):
        if self.ganador is None:
            self.ganador = i
            self._evento(f"{motivo}. Gana {self.jugadores[i].nombre}.")

    def _empezar_turno(self, robar: bool = True):
        self.numero_turno += 1
        j = self.jugadores[self.turno]
        for p in j.batalla:
            p.girada = False
        self._evento(f"Turno {self.numero_turno}: juega {j.nombre}, con {self.memoria} de memoria.")
        if robar:
            self._robar(self.turno)

    def _pagar(self, i: int, coste: int):
        self.memoria -= coste
        if self.memoria < 0:
            self._pasar(i, max(-MEMORIA_MAXIMA, self.memoria))

    def _pasar(self, i: int, memoria_de_i: int):
        """Pasa el turno al rival. memoria_de_i es la memoria vista por i (negativa = a favor del rival)."""
        self.turno = self.rival(i)
        self.memoria = -memoria_de_i
        self._empezar_turno()

    def _validar_turno(self, i: int):
        if self.ganador is not None:
            raise ErrorJugada("La partida ya terminó.")
        if i != self.turno:
            raise ErrorJugada("No es tu turno.")

    # ---------- acciones ----------
    def jugar(self, i: int, uid: int, sobre: int | None = None):
        """Juega una carta de la mano. Con `sobre` (uid de una pila), la evoluciona encima."""
        self._validar_turno(i)
        j = self.jugadores[i]
        inst = j.de_mano(uid)
        carta = inst.carta
        if sobre is not None:
            zona, pila = j.pila(sobre)
            if not carta.puede_evolucionar_sobre(pila.arriba.carta):
                raise ErrorJugada(f"{carta.nombre} no puede evolucionar sobre {pila.arriba.carta.nombre}: "
                                  f"tiene que ser del nivel {carta.nivel - 1} y color {carta.color}.")
            j.mano.remove(inst)
            debajo = pila.arriba.carta.nombre
            pila.cartas.append(inst)
            self._evento(f"{j.nombre} evoluciona {debajo} a {carta.nombre}, nivel {carta.nivel}, "
                         f"poder {carta.poder}, pagando {carta.coste_evolucion}.")
            self._robar(i)
            self._pagar(i, carta.coste_evolucion)
            return
        if carta.tipo == Tipo.HUEVO:
            raise ErrorJugada("Los huevos no se juegan desde la mano.")
        j.mano.remove(inst)
        if carta.tipo == Tipo.OPCION:
            j.descarte.append(inst)
            self._evento(f"{j.nombre} usa {carta.nombre}, pagando {carta.coste}. {carta.texto}")
        else:
            j.batalla.append(Pila([inst]))
            self._evento(f"{j.nombre} juega {carta.nombre} a la zona de batalla, pagando {carta.coste}.")
        self._pagar(i, carta.coste)

    def incubar(self, i: int):
        self._validar_turno(i)
        j = self.jugadores[i]
        if j.crianza is not None:
            raise ErrorJugada("La zona de crianza ya está ocupada.")
        if not j.huevos:
            raise ErrorJugada("No te quedan huevos.")
        j.crianza = Pila([j.huevos.pop()])
        self._evento(f"{j.nombre} incuba {j.crianza.arriba.carta.nombre} en la zona de crianza.")

    def a_batalla(self, i: int, pila: int):
        """Mueve la pila de la zona de crianza a la de batalla (tiene que ser nivel 3 o más)."""
        self._validar_turno(i)
        j = self.jugadores[i]
        zona, p = j.pila(pila)
        if zona != "crianza":
            raise ErrorJugada("Esa pila ya está en la zona de batalla.")
        if p.arriba.carta.nivel < 3:
            raise ErrorJugada("Un huevo no puede salir de la zona de crianza; primero evolucionalo.")
        j.crianza = None
        j.batalla.append(p)
        self._evento(f"{j.nombre} mueve {p.arriba.carta.nombre} a la zona de batalla.")

    def girar(self, i: int, pila: int):
        self._validar_turno(i)
        zona, p = self.jugadores[i].pila(pila)
        if zona != "batalla":
            raise ErrorJugada("Solo se giran las pilas de la zona de batalla.")
        p.girada = not p.girada
        self._evento(f"{p.arriba.carta.nombre} queda {'girada' if p.girada else 'derecha'}.")

    def descartar(self, i: int, uid: int | None = None, pila: int | None = None):
        """Manda al descarte una carta de la mano o una pila entera del campo."""
        self._validar_turno(i)
        j = self.jugadores[i]
        if uid is not None:
            inst = j.de_mano(uid)
            j.mano.remove(inst)
            j.descarte.append(inst)
            self._evento(f"{j.nombre} descarta {inst.carta.nombre} de la mano.")
        elif pila is not None:
            zona, p = j.pila(pila)
            if zona == "crianza":
                j.crianza = None
            else:
                j.batalla.remove(p)
            j.descarte.extend(p.cartas)
            self._evento(f"{p.arriba.carta.nombre} de {j.nombre} va al descarte.")
        else:
            raise ErrorJugada("Falta qué descartar.")

    def romper_escudo(self, i: int):
        """Rompe el escudo de arriba del rival: se muestra y va a su descarte."""
        self._validar_turno(i)
        r = self.jugadores[self.rival(i)]
        if not r.escudos:
            self._ganar(i, f"{r.nombre} no tiene más escudos")
            return
        e = r.escudos.pop()
        r.descarte.append(e)
        self._evento(f"Se rompe un escudo de {r.nombre}: era {e.carta.nombre}. Le quedan {len(r.escudos)}.")

    def ajustar_memoria(self, i: int, delta: int):
        self._validar_turno(i)
        self.memoria = max(-MEMORIA_MAXIMA, min(MEMORIA_MAXIMA, self.memoria + delta))
        self._evento(f"La memoria queda en {self.memoria} para {self.jugadores[i].nombre}.")
        if self.memoria < 0:
            self._pasar(i, self.memoria)

    def terminar_turno(self, i: int):
        self._validar_turno(i)
        self._pasar(i, min(self.memoria, -MEMORIA_AL_PASAR))

    def rendirse(self, i: int, motivo: str = "se rinde"):
        self._ganar(self.rival(i), f"{self.jugadores[i].nombre} {motivo}")

    # ---------- lo que ve cada jugador ----------
    def vista(self, i: int) -> dict:
        def jugador(k: int, propio: bool) -> dict:
            p = self.jugadores[k]
            d = {
                "nombre": p.nombre,
                "mazo": len(p.mazo), "huevos": len(p.huevos), "escudos": len(p.escudos),
                "mano_cantidad": len(p.mano),
                "crianza": p.crianza.a_dict() if p.crianza else None,
                "batalla": [x.a_dict() for x in p.batalla],
                "descarte": [c.a_dict() for c in p.descarte],
            }
            if propio:
                d["mano"] = [c.a_dict() for c in p.mano]
            return d
        return {
            "yo": jugador(i, True),
            "rival": jugador(self.rival(i), False),
            "mi_turno": self.turno == i and self.ganador is None,
            # memoria vista por este jugador: positiva = a su favor
            "memoria": self.memoria if self.turno == i else -self.memoria,
            "numero_turno": self.numero_turno,
            "terminada": self.ganador is not None,
            "gane": None if self.ganador is None else self.ganador == i,
        }
