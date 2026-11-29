#!/bin/bash
# Abre un túnel temporal de Cloudflare (trycloudflare.com, sin cuenta) hacia el juego en el puerto 8200.
# La dirección pública se guarda en url-publica.txt. OJO: cambia cada vez que se reinicia este script.
cd "$(dirname "$0")"
CLOUDFLARED="$HOME/.local/bin/cloudflared"
URL_FILE="url-publica.txt"
LOG_FILE="tunel-temporal.log"

: > "$URL_FILE"
"$CLOUDFLARED" tunnel --no-autoupdate --url http://127.0.0.1:8200 2>&1 | tee "$LOG_FILE" | while IFS= read -r linea; do
    url=$(printf '%s\n' "$linea" | grep -oE 'https://[a-z0-9-]+\.trycloudflare\.com' | head -n1)
    if [ -n "$url" ]; then
        printf '%s\n' "$url" > "$URL_FILE"
    fi
done
