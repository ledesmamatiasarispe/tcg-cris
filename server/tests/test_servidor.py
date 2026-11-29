import os, tempfile
os.environ["TCG_DB"] = tempfile.mktemp(suffix=".db")
os.environ["TCG_PAUSA_MAQUINA"] = "0"
from fastapi.testclient import TestClient
from tcg.servidor import app

c = TestClient(app)


def cuenta(nombre):
    r = c.post("/api/registro", json={"usuario": nombre, "contrasena": "secreto1"})
    assert r.status_code == 200, r.text
    return r.json()["token"]


def test_cuentas():
    cuenta("ana")
    assert c.post("/api/registro", json={"usuario": "ANA", "contrasena": "secreto1"}).status_code == 400
    assert c.post("/api/registro", json={"usuario": "x", "contrasena": "secreto1"}).status_code == 400
    assert c.post("/api/login", json={"usuario": "ana", "contrasena": "mal"}).status_code == 401
    t = c.post("/api/login", json={"usuario": "ana", "contrasena": "secreto1"}).json()["token"]
    assert c.get("/api/yo", headers={"Authorization": f"Bearer {t}"}).json()["usuario"] == "ana"
    assert c.get("/api/yo").status_code == 401


def esperar(ws, tipo):
    while True:
        m = ws.receive_json()
        if m["t"] == tipo:
            return m


def test_partida_online_entre_dos():
    ta, tb = cuenta("uno"), cuenta("dos")
    with c.websocket_connect(f"/ws?token={ta}") as a, c.websocket_connect(f"/ws?token={tb}") as b:
        esperar(a, "hola"); esperar(b, "hola")
        a.send_json({"t": "buscar"}); esperar(a, "esperando")
        b.send_json({"t": "buscar"})
        ea, eb = esperar(a, "estado"), esperar(b, "estado")
        assert ea["partida"]["mi_turno"] != eb["partida"]["mi_turno"]
        quien, otro = (a, b) if ea["partida"]["mi_turno"] else (b, a)
        otro.send_json({"t": "fin_turno"})
        assert "No es tu turno" in esperar(otro, "error")["texto"]
        quien.send_json({"t": "fin_turno"})
        assert esperar(otro, "estado")["partida"]["mi_turno"]
        quien.send_json({"t": "rendirse"})
        fin = esperar(quien, "estado")
        while not fin["partida"]["terminada"]:
            fin = esperar(quien, "estado")
        assert fin["partida"]["terminada"] and fin["partida"]["gane"] is False


def test_practica_y_reconexion():
    t = cuenta("tres")
    with c.websocket_connect(f"/ws?token={t}") as w:
        esperar(w, "hola")
        w.send_json({"t": "practica"})
        m = esperar(w, "estado")
        while not m["partida"]["mi_turno"]:
            m = esperar(w, "estado")
    with c.websocket_connect(f"/ws?token={t}") as w:   # vuelve a la misma partida
        esperar(w, "hola")
        m = esperar(w, "estado")
        assert m["partida"]["mi_turno"] and m["eventos"]
        w.send_json({"t": "fin_turno"})
        m = esperar(w, "estado")
        while not m["partida"]["mi_turno"]:
            m = esperar(w, "estado")
        assert m["partida"]["memoria"] == 3           # el muñeco pasó y me dejó 3
        w.send_json({"t": "incubar"})
        m = esperar(w, "estado")
        assert m["partida"]["yo"]["crianza"] is not None
        w.send_json({"t": "rendirse"})
        m = esperar(w, "estado")
        assert m["partida"]["terminada"]
    s = c.get("/api/yo", headers={"Authorization": f"Bearer {t}"}).json()
    assert s["perdidas"] == 1
