# Juego TCG

Base de programación de un juego de cartas coleccionables para Android, con partidas en línea.
Todavía no tiene las reglas finales: es el esqueleto sobre el que se va a construir el juego.

## Qué hay

- **server/**: servidor en Python (FastAPI + SQLite). Cuentas con usuario y contraseña,
  partidas en vivo por WebSocket, búsqueda de rival y motor del campo. El servidor es la única
  autoridad: los teléfonos piden acciones y reciben el estado.
- **app/**: app Android en Kotlin. Inicio de sesión, menú, campo de juego con arrastrar y soltar,
  y lista de cartas. Se puede usar completa con TalkBack (cada carta tiene sus acciones).

## El campo

Cada jugador tiene mazo, mazo de huevos, zona de crianza, zona de batalla (con pilas de evolución),
escudos, descarte y mano. La memoria es compartida (de -10 a 10): jugar cartas la gasta, y si
cruza al lado del rival, el turno pasa. El combate y los efectos de las cartas, por ahora, se hacen a mano.

## Servidor

```
cd server
python3 -m venv .venv && .venv/bin/pip install fastapi 'uvicorn[standard]' pytest httpx websockets
./iniciar.sh                 # puerto 8200
.venv/bin/python -m pytest   # pruebas
```

Para abrirlo a internet, ver `server/CLOUDFLARE.md`.

## App

```
JAVA_HOME=/var/opt/android-studio/jbr ./gradlew assembleRelease
```

La dirección del servidor se puede cambiar en la pantalla de inicio de sesión.

## Actualizaciones automáticas

Cada versión se publica en Releases con la etiqueta `v<versionCode>` y el APK adjunto.
La app revisa al abrir el menú (como mucho cada 15 minutos) y se instala sola.
Para publicar: subir `versionCode` y `versionName` en `app/build.gradle.kts` y correr `scripts/publicar.sh`.
La clave de firma vive fuera del repositorio (`~/.android-keys/juegotcg.*`); sin ella no se pueden publicar actualizaciones.
