"""Las cartas como objetos.

Una `Carta` es la definición (lo que está impreso). Una `Instancia` es una copia concreta
de esa carta dentro de una partida: tiene su propio identificador y su vida actual.
"""
from __future__ import annotations

import itertools
from dataclasses import dataclass, field, asdict
from enum import Enum


class Tipo(str, Enum):
    CRIATURA = "criatura"
    HECHIZO = "hechizo"


class Efecto(str, Enum):
    NINGUNO = "ninguno"
    DANO_RIVAL = "dano_rival"          # hace N de daño al jugador rival
    DANO_CRIATURA = "dano_criatura"    # hace N de daño a una criatura rival (elige objetivo)
    CURAR = "curar"                    # te cura N de vida
    ROBAR = "robar"                    # robás N cartas


@dataclass(frozen=True)
class Carta:
    id: str
    nombre: str
    tipo: Tipo
    coste: int
    ataque: int = 0
    vida: int = 0
    efecto: Efecto = Efecto.NINGUNO
    valor: int = 0
    texto: str = ""

    def a_dict(self) -> dict:
        d = asdict(self)
        d["tipo"] = self.tipo.value
        d["efecto"] = self.efecto.value
        return d

    @property
    def necesita_objetivo(self) -> bool:
        return self.efecto == Efecto.DANO_CRIATURA


_uid = itertools.count(1)


@dataclass
class Instancia:
    carta: Carta
    uid: int = field(default_factory=lambda: next(_uid))
    vida: int = 0
    puede_atacar: bool = False

    def __post_init__(self):
        if not self.vida:
            self.vida = self.carta.vida

    def a_dict(self) -> dict:
        return {
            "uid": self.uid,
            "carta": self.carta.id,
            "vida": self.vida,
            "puede_atacar": self.puede_atacar,
        }


def _c(id, nombre, tipo, coste, ataque=0, vida=0, efecto=Efecto.NINGUNO, valor=0, texto=""):
    return Carta(id, nombre, tipo, coste, ataque, vida, efecto, valor, texto)


C, H = Tipo.CRIATURA, Tipo.HECHIZO

CATALOGO: dict[str, Carta] = {c.id: c for c in [
    _c("rata", "Rata del puerto", C, 1, 1, 2),
    _c("escudero", "Escudero", C, 1, 1, 3),
    _c("lobo", "Lobo gris", C, 2, 3, 2),
    _c("guardia", "Guardia de la muralla", C, 2, 1, 5),
    _c("arquera", "Arquera del bosque", C, 3, 3, 3),
    _c("oso", "Oso de las cavernas", C, 4, 4, 5),
    _c("caballero", "Caballero errante", C, 5, 5, 5),
    _c("dragon", "Dragón rojo", C, 7, 7, 7),
    _c("chispa", "Chispa", H, 1, efecto=Efecto.DANO_CRIATURA, valor=2,
       texto="Hace 2 de daño a una criatura rival."),
    _c("rayo", "Rayo", H, 2, efecto=Efecto.DANO_RIVAL, valor=3,
       texto="Hace 3 de daño al jugador rival."),
    _c("pocion", "Poción de vida", H, 2, efecto=Efecto.CURAR, valor=5,
       texto="Te cura 5 de vida."),
    _c("sabiduria", "Sabiduría antigua", H, 3, efecto=Efecto.ROBAR, valor=2,
       texto="Robás 2 cartas."),
    _c("bola_fuego", "Bola de fuego", H, 4, efecto=Efecto.DANO_CRIATURA, valor=6,
       texto="Hace 6 de daño a una criatura rival."),
]}

# Mazo inicial de 20 cartas: el mismo para todos, por ahora.
MAZO_INICIAL: list[str] = (
    ["rata"] * 2 + ["escudero"] + ["lobo"] * 3 + ["guardia"] + ["arquera"] * 2
    + ["oso"] * 2 + ["caballero"] + ["dragon"] + ["chispa"] * 2 + ["rayo"] * 2
    + ["pocion"] + ["sabiduria"] + ["bola_fuego"]
)
assert len(MAZO_INICIAL) == 20, len(MAZO_INICIAL)
