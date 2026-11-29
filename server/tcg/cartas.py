"""Las cartas como objetos.

`Carta` = la definición (lo impreso). `Instancia` = una copia concreta dentro de una partida.
Los efectos escritos en `texto` NO se aplican solos: esto es la base, las reglas finales vienen después.
"""
from __future__ import annotations

import itertools
from dataclasses import asdict, dataclass, field
from enum import Enum


class Tipo(str, Enum):
    HUEVO = "huevo"          # va al mazo de huevos; se incuba en la zona de crianza
    CRIATURA = "criatura"    # se juega a la zona de batalla o evoluciona sobre otra
    OPCION = "opcion"        # se paga y va al descarte (efecto a mano, por ahora)
    APOYO = "apoyo"          # queda en la zona de batalla


@dataclass(frozen=True)
class Carta:
    id: str
    nombre: str
    tipo: Tipo
    color: str
    nivel: int = 0
    coste: int = 0              # memoria para jugarla desde la mano
    coste_evolucion: int = 0    # memoria para evolucionarla sobre una del nivel anterior
    poder: int = 0
    texto: str = ""

    def a_dict(self) -> dict:
        d = asdict(self)
        d["tipo"] = self.tipo.value
        return d

    def puede_evolucionar_sobre(self, otra: "Carta") -> bool:
        return (self.tipo == Tipo.CRIATURA and self.coste_evolucion > 0
                and otra.tipo in (Tipo.CRIATURA, Tipo.HUEVO)
                and otra.nivel == self.nivel - 1 and otra.color == self.color)


_uid = itertools.count(1)


@dataclass
class Instancia:
    carta: Carta
    uid: int = field(default_factory=lambda: next(_uid))

    def a_dict(self) -> dict:
        return {"uid": self.uid, "carta": self.carta.id}


@dataclass
class Pila:
    """Una criatura en juego con sus evoluciones debajo. La de arriba es la última."""
    cartas: list[Instancia]
    uid: int = field(default_factory=lambda: next(_uid))
    girada: bool = False

    @property
    def arriba(self) -> Instancia:
        return self.cartas[-1]

    def a_dict(self) -> dict:
        return {"uid": self.uid, "girada": self.girada, "cartas": [c.a_dict() for c in self.cartas]}


H, C, O, A = Tipo.HUEVO, Tipo.CRIATURA, Tipo.OPCION, Tipo.APOYO

# Cartas de prueba, con nombres inventados.
CATALOGO: dict[str, Carta] = {c.id: c for c in [
    Carta("huevo_brasa", "Huevo de brasa", H, "rojo", nivel=2),
    Carta("huevo_marea", "Huevo de marea", H, "azul", nivel=2),
    Carta("chispon", "Chispón", C, "rojo", 3, coste=3, coste_evolucion=1, poder=2000),
    Carta("llamarin", "Llamarín", C, "rojo", 4, coste=5, coste_evolucion=2, poder=4000),
    Carta("volcanor", "Volcanor", C, "rojo", 5, coste=7, coste_evolucion=3, poder=7000),
    Carta("solaris", "Solaris", C, "rojo", 6, coste=11, coste_evolucion=4, poder=12000),
    Carta("burbujo", "Burbujo", C, "azul", 3, coste=3, coste_evolucion=1, poder=2000),
    Carta("coralion", "Coralión", C, "azul", 4, coste=5, coste_evolucion=2, poder=5000),
    Carta("abisaurio", "Abisaurio", C, "azul", 5, coste=7, coste_evolucion=3, poder=7000),
    Carta("leviatron", "Leviatrón", C, "azul", 6, coste=12, coste_evolucion=4, poder=13000),
    Carta("golpe_fuego", "Golpe de fuego", O, "rojo", coste=2, texto="Una criatura tuya gana 3000 de poder este turno."),
    Carta("muralla_agua", "Muralla de agua", O, "azul", coste=2, texto="Una criatura rival pierde 3000 de poder este turno."),
    Carta("domadora", "Domadora Lía", A, "rojo", coste=3, texto="Al empezar tu turno, ganás 1 de memoria."),
]}

MAZO_HUEVOS: list[str] = ["huevo_brasa"] * 3 + ["huevo_marea"] * 2
MAZO_PRINCIPAL: list[str] = (
    ["chispon"] * 4 + ["llamarin"] * 3 + ["volcanor"] * 2 + ["solaris"]
    + ["burbujo"] * 4 + ["coralion"] * 3 + ["abisaurio"] * 2 + ["leviatron"]
    + ["golpe_fuego"] * 3 + ["muralla_agua"] * 3 + ["domadora"] * 4
)
assert len(MAZO_PRINCIPAL) == 30, len(MAZO_PRINCIPAL)
