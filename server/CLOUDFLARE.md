# Publicar el juego en Internet con Cloudflare

## Situación actual: túnel temporal (sin dominio)

- Programa instalado: `~/.local/bin/cloudflared` (sin permisos de administrador).
- Script: `tunel-temporal.sh` (en esta misma carpeta). Abre un túnel gratuito de
  trycloudflare.com hacia el juego (puerto 8200), sin cuenta.
- La dirección pública queda escrita en `url-publica.txt`. El registro del túnel
  queda en `tunel-temporal.log`.
- **Importante:** la dirección cambia cada vez que se reinicia el túnel (o la
  PC). Por eso hace falta un dominio propio para tener una dirección fija.

Para arrancarlo a mano en segundo plano:

```
cd ~/Escritorio/juego-tcg/server
setsid nohup ./tunel-temporal.sh >/dev/null 2>&1 < /dev/null &
cat url-publica.txt
```

Para apagarlo: `pkill -f "cloudflared tunnel --no-autoupdate --url"`

## Futuro: túnel con nombre y dominio fijo

Una vez comprado el dominio (en `<dominio>` va, por ejemplo, `midominio.com`):

### 1. Agregar el dominio a Cloudflare

1. Crear una cuenta gratuita en https://dash.cloudflare.com.
2. "Add a site" / "Agregar sitio", escribir el dominio y elegir el plan Free.
3. Cloudflare muestra dos "nameservers". Ir al panel del sitio donde se compró
   el dominio (por ejemplo NIC Argentina para .com.ar) y reemplazar los
   nameservers por los de Cloudflare.
4. Esperar a que Cloudflare diga que el dominio está "Active" (puede tardar de
   minutos a 24 horas).

### 2. Iniciar sesión de cloudflared (necesita el navegador del usuario)

```
cloudflared tunnel login
```

Abre una página en el navegador: elegir el dominio y autorizar. Se guarda el
certificado en `~/.cloudflared/cert.pem`.

### 3. Crear el túnel

```
cloudflared tunnel create juego-tcg
```

Muestra un ID (una cadena larga tipo `1234abcd-...`) y crea el archivo
`~/.cloudflared/<ID>.json` con las credenciales. No borrar ni compartir ese archivo.

### 4. Archivo de configuración

Ya existe una plantilla en `~/.cloudflared/config.yml.ejemplo`:

```
cp ~/.cloudflared/config.yml.ejemplo ~/.cloudflared/config.yml
```

y en `config.yml` reemplazar `<ID-DEL-TUNEL>` por el ID del paso 3 y
`<dominio>` por el dominio. Contenido esperado:

```yaml
tunnel: <ID-DEL-TUNEL>
credentials-file: /home/matias/.cloudflared/<ID-DEL-TUNEL>.json

ingress:
  - hostname: juego.<dominio>
    service: http://localhost:8200
  - hostname: gym.<dominio>        # opcional (GymApp)
    service: http://localhost:8100
  - service: http_status:404
```

Verificar: `cloudflared tunnel ingress validate`

### 5. Crear los registros DNS

```
cloudflared tunnel route dns juego-tcg juego.<dominio>
cloudflared tunnel route dns juego-tcg gym.<dominio>     # opcional
```

### 6. Probar

```
cloudflared tunnel run juego-tcg
```

y abrir `https://juego.<dominio>/api/salud` (debe responder `{"ok":true}`).
El WebSocket queda en `wss://juego.<dominio>/ws`.

Cuando ande el túnel con nombre, ya no hace falta `tunel-temporal.sh`.

### 7. Dejarlo como servicio de usuario (arranca solo, sin sudo)

Crear `~/.config/systemd/user/cloudflared-juego.service` con:

```ini
[Unit]
Description=Túnel Cloudflare juego-tcg
After=network-online.target
Wants=network-online.target

[Service]
ExecStart=%h/.local/bin/cloudflared --no-autoupdate tunnel run juego-tcg
Restart=on-failure
RestartSec=5

[Install]
WantedBy=default.target
```

Activarlo:

```
systemctl --user daemon-reload
systemctl --user enable --now cloudflared-juego.service
loginctl enable-linger matias    # para que siga andando aunque no haya sesión abierta
```

Ver estado: `systemctl --user status cloudflared-juego`
Ver registro: `journalctl --user -u cloudflared-juego -f`

## Actualizar cloudflared

El programa no se actualiza solo. Para actualizarlo, descargar de nuevo
`cloudflared-linux-amd64` desde
https://github.com/cloudflare/cloudflared/releases/latest y reemplazar
`~/.local/bin/cloudflared`.
