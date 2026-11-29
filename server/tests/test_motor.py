import pytest
from tcg.cartas import CATALOGO, Instancia, Pila
from tcg.motor import Partida, ErrorJugada


def partida():
    p = Partida("ana", "beto", semilla=1)
    return p, p.turno


def dar(p, i, id):
    c = Instancia(CATALOGO[id]); p.jugadores[i].mano.append(c); return c


def test_inicio():
    p, t = partida()
    for j in p.jugadores:
        assert len(j.escudos) == 5 and len(j.huevos) == 5 and len(j.mazo) == 20
    assert len(p.jugadores[t].mano) == 5          # el primero no roba
    assert p.memoria == 0


def test_jugar_paga_memoria_y_pasa_turno():
    p, t = partida()
    p.memoria = 3
    c = dar(p, t, "chispon")
    p.jugar(t, c.uid)
    assert p.memoria == 0 and p.turno == t and len(p.jugadores[t].batalla) == 1
    c2 = dar(p, t, "llamarin")
    p.jugar(t, c2.uid)                             # paga 5 con 0 → queda en -5
    assert p.turno == 1 - t and p.memoria == 5     # el rival empieza con 5


def test_pasar_turno_deja_3():
    p, t = partida()
    p.terminar_turno(t)
    assert p.turno == 1 - t and p.memoria == 3
    assert len(p.jugadores[1 - t].mano) == 6       # robó al empezar


def test_incubar_evolucionar_y_mover():
    p, t = partida()
    j = p.jugadores[t]
    j.huevos.append(Instancia(CATALOGO["huevo_brasa"]))
    p.incubar(t)
    with pytest.raises(ErrorJugada):
        p.incubar(t)
    with pytest.raises(ErrorJugada):
        p.a_batalla(t, j.crianza.uid)              # un huevo no sale
    azul = dar(p, t, "burbujo")
    with pytest.raises(ErrorJugada):
        p.jugar(t, azul.uid, sobre=j.crianza.uid)  # color distinto
    p.memoria = 5
    roja = dar(p, t, "chispon")
    mano_antes = len(j.mano)
    p.jugar(t, roja.uid, sobre=j.crianza.uid)
    assert j.crianza.arriba is roja and len(j.crianza.cartas) == 2
    assert len(j.mano) == mano_antes               # sale una, roba una
    assert p.memoria == 4
    pila = j.crianza.uid
    p.a_batalla(t, pila)
    assert j.crianza is None and j.batalla[0].uid == pila


def test_girar_descartar_y_escudos():
    p, t = partida()
    j, r = p.jugadores[t], p.jugadores[1 - t]
    pila = Pila([Instancia(CATALOGO["chispon"])]); j.batalla.append(pila)
    p.girar(t, pila.uid); assert pila.girada
    p.descartar(t, pila=pila.uid); assert not j.batalla and len(j.descarte) == 1
    for k in range(5):
        p.romper_escudo(t)
    assert not r.escudos and len(r.descarte) == 5 and p.ganador is None
    p.romper_escudo(t)
    assert p.ganador == t


def test_turno_y_vista():
    p, t = partida()
    with pytest.raises(ErrorJugada):
        p.terminar_turno(1 - t)
    p.memoria = 2
    v, w = p.vista(t), p.vista(1 - t)
    assert v["memoria"] == 2 and w["memoria"] == -2
    assert "mano" in v["yo"] and "mano" not in v["rival"]
