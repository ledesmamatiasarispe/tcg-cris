"""Usuarios y contraseñas (SQLite). Las contraseñas se guardan con scrypt + sal, nunca en texto."""
from __future__ import annotations

import hashlib
import hmac
import os
import re
import secrets
import sqlite3
import threading
import time

NOMBRE_VALIDO = re.compile(r"^[A-Za-z0-9_ñÑáéíóúÁÉÍÓÚ]{3,20}$")
CONTRASENA_MINIMA = 6


class ErrorUsuario(Exception):
    pass


def _hash(contrasena: str, sal: bytes) -> bytes:
    return hashlib.scrypt(contrasena.encode(), salt=sal, n=2**14, r=8, p=1, dklen=32)


class Usuarios:
    def __init__(self, ruta: str):
        self.db = sqlite3.connect(ruta, check_same_thread=False)
        self.lock = threading.Lock()
        with self.lock, self.db:
            self.db.executescript("""
                CREATE TABLE IF NOT EXISTS usuarios (
                    id INTEGER PRIMARY KEY,
                    nombre TEXT UNIQUE COLLATE NOCASE NOT NULL,
                    sal BLOB NOT NULL, hash BLOB NOT NULL,
                    creado REAL NOT NULL);
                CREATE TABLE IF NOT EXISTS sesiones (
                    token TEXT PRIMARY KEY,
                    usuario_id INTEGER NOT NULL REFERENCES usuarios(id),
                    creado REAL NOT NULL);
                CREATE TABLE IF NOT EXISTS resultados (
                    id INTEGER PRIMARY KEY,
                    ganador TEXT NOT NULL, perdedor TEXT NOT NULL,
                    contra_maquina INTEGER NOT NULL, fecha REAL NOT NULL);
            """)

    def registrar(self, nombre: str, contrasena: str) -> str:
        nombre = nombre.strip()
        if not NOMBRE_VALIDO.match(nombre):
            raise ErrorUsuario("El nombre de usuario tiene que tener entre 3 y 20 letras o números, sin espacios.")
        if nombre.lower() == "maquina" or nombre.lower() == "máquina":
            raise ErrorUsuario("Ese nombre está reservado.")
        if len(contrasena) < CONTRASENA_MINIMA:
            raise ErrorUsuario(f"La contraseña tiene que tener al menos {CONTRASENA_MINIMA} caracteres.")
        sal = os.urandom(16)
        try:
            with self.lock, self.db:
                self.db.execute("INSERT INTO usuarios(nombre, sal, hash, creado) VALUES (?,?,?,?)",
                                (nombre, sal, _hash(contrasena, sal), time.time()))
        except sqlite3.IntegrityError:
            raise ErrorUsuario("Ese nombre de usuario ya existe.")
        return self.entrar(nombre, contrasena)

    def entrar(self, nombre: str, contrasena: str) -> str:
        with self.lock:
            fila = self.db.execute("SELECT id, sal, hash FROM usuarios WHERE nombre = ?",
                                   (nombre.strip(),)).fetchone()
        if fila is None or not hmac.compare_digest(_hash(contrasena, fila[1]), fila[2]):
            raise ErrorUsuario("Usuario o contraseña incorrectos.")
        token = secrets.token_urlsafe(32)
        with self.lock, self.db:
            self.db.execute("INSERT INTO sesiones(token, usuario_id, creado) VALUES (?,?,?)",
                            (token, fila[0], time.time()))
        return token

    def por_token(self, token: str | None) -> str | None:
        if not token:
            return None
        with self.lock:
            fila = self.db.execute(
                "SELECT u.nombre FROM sesiones s JOIN usuarios u ON u.id = s.usuario_id WHERE s.token = ?",
                (token,)).fetchone()
        return fila[0] if fila else None

    def salir(self, token: str):
        with self.lock, self.db:
            self.db.execute("DELETE FROM sesiones WHERE token = ?", (token,))

    def guardar_resultado(self, ganador: str, perdedor: str, contra_maquina: bool):
        with self.lock, self.db:
            self.db.execute("INSERT INTO resultados(ganador, perdedor, contra_maquina, fecha) VALUES (?,?,?,?)",
                            (ganador, perdedor, int(contra_maquina), time.time()))

    def estadisticas(self, nombre: str) -> dict:
        with self.lock:
            g = self.db.execute("SELECT COUNT(*) FROM resultados WHERE ganador = ? COLLATE NOCASE", (nombre,)).fetchone()[0]
            p = self.db.execute("SELECT COUNT(*) FROM resultados WHERE perdedor = ? COLLATE NOCASE", (nombre,)).fetchone()[0]
        return {"ganadas": g, "perdidas": p}
