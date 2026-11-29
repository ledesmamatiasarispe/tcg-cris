#!/bin/bash
# Arranca el servidor del juego en el puerto 8200 (todas las interfaces, para la red local y Tailscale).
cd "$(dirname "$0")"
exec .venv/bin/uvicorn tcg.servidor:app --host 0.0.0.0 --port 8200
