"""Rival controlado por la computadora, simple y codicioso. Sirve para probar solo."""
from __future__ import annotations

from .cartas import Efecto, Tipo
from .motor import ErrorJugada, Partida


def jugar_turno(p: Partida, i: int):
    j, r = p.jugadores[i], p.jugadores[p.rival(i)]
    # 1) Jugar cartas, las más caras primero, mientras alcance el maná.
    seguir = True
    while seguir and p.ganador is None and p.turno == i:
        seguir = False
        for c in sorted(j.mano, key=lambda c: -c.carta.coste):
            carta = c.carta
            if carta.coste > j.mana:
                continue
            try:
                if carta.tipo == Tipo.CRIATURA:
                    p.jugar_carta(i, c.uid)
                elif carta.efecto == Efecto.DANO_CRIATURA:
                    blancos = sorted(r.criaturas(), key=lambda x: -x.carta.ataque)
                    if not blancos:
                        continue
                    p.jugar_carta(i, c.uid, objetivo=blancos[0].uid)
                elif carta.efecto == Efecto.CURAR and j.vida > 14:
                    continue
                else:
                    p.jugar_carta(i, c.uid)
                seguir = True
                break
            except ErrorJugada:
                continue
    # 2) Atacar: cambia criaturas si gana el cambio; si no, va directo al jugador.
    for a in list(j.criaturas()):
        if p.ganador is not None:
            return
        if not a.puede_atacar:
            continue
        objetivo = None
        for d in sorted(r.criaturas(), key=lambda x: -x.carta.ataque):
            if d.vida <= a.carta.ataque and a.vida > d.carta.ataque:
                objetivo = d.uid
                break
        p.atacar(i, a.uid, objetivo)
    if p.ganador is None and p.turno == i:
        p.terminar_turno(i)
