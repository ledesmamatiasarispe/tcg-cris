import pytest
from tcg.cartas import CATALOGO, Instancia
from tcg.motor import Partida, ErrorJugada
from tcg import maquina


def partida():
    p = Partida("ana", "beto", semilla=1)
    return p, p.turno


def test_inicio():
    p, t = partida()
    assert len(p.jugadores[t].mano) == 5          # 4 + robo del turno
    assert len(p.jugadores[1 - t].mano) == 5      # 4 + compensación
    assert p.jugadores[t].mana == 1


def test_jugar_y_atacar():
    p, t = partida()
    j = p.jugadores[t]
    lobo = Instancia(CATALOGO["lobo"]); j.mano.append(lobo); j.mana = 2
    p.jugar_carta(t, lobo.uid)
    assert j.campo[0] is lobo
    with pytest.raises(ErrorJugada):
        p.atacar(t, lobo.uid, None)               # recién jugada
    p.terminar_turno(t); p.terminar_turno(1 - t)
    p.atacar(t, lobo.uid, None)
    assert p.jugadores[1 - t].vida == 17


def test_combate_y_muerte():
    p, t = partida()
    a, r = p.jugadores[t], p.jugadores[1 - t]
    lobo = Instancia(CATALOGO["lobo"], puede_atacar=True); a.campo[0] = lobo
    rata = Instancia(CATALOGO["rata"]); r.campo[2] = rata
    p.atacar(t, lobo.uid, rata.uid)
    assert r.campo[2] is None and rata in r.cementerio
    assert lobo.vida == 1


def test_errores():
    p, t = partida()
    with pytest.raises(ErrorJugada):
        p.terminar_turno(1 - t)
    caro = Instancia(CATALOGO["dragon"]); p.jugadores[t].mano.append(caro)
    with pytest.raises(ErrorJugada):
        p.jugar_carta(t, caro.uid)


def test_hechizos():
    p, t = partida()
    j, r = p.jugadores[t], p.jugadores[1 - t]
    j.mana = 10
    rayo = Instancia(CATALOGO["rayo"]); j.mano.append(rayo)
    p.jugar_carta(t, rayo.uid); assert r.vida == 17
    oso = Instancia(CATALOGO["oso"]); r.campo[0] = oso
    bola = Instancia(CATALOGO["bola_fuego"]); j.mano.append(bola)
    with pytest.raises(ErrorJugada):
        p.jugar_carta(t, bola.uid)               # falta objetivo
    p.jugar_carta(t, bola.uid, objetivo=oso.uid)
    assert r.campo[0] is None


def test_vista_oculta_mano_rival():
    p, t = partida()
    v = p.vista(t)
    assert "mano" in v["yo"] and "mano" not in v["rival"]
    assert v["mi_turno"]


def test_maquina_contra_maquina_termina():
    for s in range(20):
        p = Partida("a", "b", semilla=s)
        for _ in range(200):
            if p.ganador is not None:
                break
            maquina.jugar_turno(p, p.turno)
        assert p.ganador is not None
