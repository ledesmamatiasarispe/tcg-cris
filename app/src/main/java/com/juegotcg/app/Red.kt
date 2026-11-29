package com.juegotcg.app

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Lo que queda guardado en el teléfono: dirección del servidor, usuario y token de sesión. */
class Sesion(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("sesion", Context.MODE_PRIVATE)

    init {
        // La dirección vieja (por Tailscale, solo dentro de casa) se cambia sola por la de fábrica.
        // Es el mismo servidor, así que la sesión sigue sirviendo.
        if (prefs.getString("servidor", null) == "http://100.116.77.80:8200") prefs.edit().remove("servidor").apply()
    }
    var servidor: String
        get() = prefs.getString("servidor", null) ?: BuildConfig.SERVIDOR
        set(v) = prefs.edit().putString("servidor", v.trim().trimEnd('/')).apply()
    var usuario: String?
        get() = prefs.getString("usuario", null)
        set(v) = prefs.edit().putString("usuario", v).apply()
    var token: String?
        get() = prefs.getString("token", null)
        set(v) = prefs.edit().putString("token", v).apply()
}

class ErrorServidor(mensaje: String, val codigo: Int = 0) : IOException(mensaje)

/** Llamadas HTTP: cuentas y catálogo. */
object Api {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
    private val JSON = "application/json".toMediaType()

    private suspend fun llamar(req: Request): JSONObject = withContext(Dispatchers.IO) {
        try {
            http.newCall(req).execute().use { r ->
                val cuerpo = r.body?.string().orEmpty()
                val o = runCatching { JSONObject(cuerpo) }.getOrDefault(JSONObject())
                if (!r.isSuccessful) throw ErrorServidor(o.optString("detail", "El servidor respondió con error ${r.code}."), r.code)
                o
            }
        } catch (e: ErrorServidor) {
            throw e
        } catch (e: IOException) {
            throw ErrorServidor("No se pudo conectar con el servidor. Revisá la conexión a internet.")
        }
    }

    private fun post(s: Sesion, ruta: String, cuerpo: JSONObject) = Request.Builder()
        .url(s.servidor + ruta).post(cuerpo.toString().toRequestBody(JSON))
        .apply { s.token?.let { header("Authorization", "Bearer $it") } }.build()

    private fun get(s: Sesion, ruta: String) = Request.Builder().url(s.servidor + ruta)
        .apply { s.token?.let { header("Authorization", "Bearer $it") } }.build()

    /** crear = true registra una cuenta nueva; si no, inicia sesión. Guarda el token en la sesión. */
    suspend fun entrar(s: Sesion, usuario: String, contrasena: String, crear: Boolean) {
        val o = llamar(post(s, if (crear) "/api/registro" else "/api/login",
            JSONObject().put("usuario", usuario).put("contrasena", contrasena)))
        s.token = o.getString("token")
        s.usuario = o.getString("usuario")
    }

    suspend fun yo(s: Sesion): JSONObject = llamar(get(s, "/api/yo"))

    suspend fun cargarCatalogo(s: Sesion) = Catalogo.cargar(llamar(get(s, "/api/cartas")))

    suspend fun salir(s: Sesion) {
        runCatching { llamar(post(s, "/api/salir", JSONObject())) }
        s.token = null
    }
}

/**
 * Conexión en vivo con el servidor (WebSocket). Una sola para toda la app.
 * Si se corta, se reconecta sola; el servidor espera un minuto antes de dar la partida por abandonada.
 */
object Conexion {
    enum class Estado { DESCONECTADO, CONECTANDO, CONECTADO, SESION_INVALIDA, REEMPLAZADA }

    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var ws: WebSocket? = null
    private var sesion: Sesion? = null
    private var quiereConectar = false
    private var intentos = 0

    private val _estado = MutableStateFlow(Estado.DESCONECTADO)
    val estado = _estado.asStateFlow()

    private val _mensajes = MutableSharedFlow<JSONObject>(extraBufferCapacity = 64)
    val mensajes = _mensajes.asSharedFlow()

    /** Último estado de partida recibido, para que la pantalla de juego arranque con algo. */
    var ultimaPartida: JSONObject? = null
        private set
    /** Eventos que llegaron y nadie mostró todavía. */
    val eventosPendientes = mutableListOf<String>()

    fun conectar(s: Sesion) {
        sesion = s
        quiereConectar = true
        if (ws == null) abrir()
    }

    fun desconectar() {
        quiereConectar = false
        ws?.close(1000, "chau")
        ws = null
        ultimaPartida = null
        _estado.value = Estado.DESCONECTADO
    }

    fun enviar(t: String, vararg datos: Pair<String, Any?>): Boolean {
        val o = JSONObject().put("t", t)
        for ((k, v) in datos) if (v != null) o.put(k, v)
        return ws?.send(o.toString()) ?: false
    }

    private fun abrir() {
        val s = sesion ?: return
        val token = s.token ?: return
        _estado.value = Estado.CONECTANDO
        val url = s.servidor.replaceFirst("http", "ws") + "/ws?token=" + token
        ws = Api.http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                alcance.launch { intentos = 0; _estado.value = Estado.CONECTADO }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val o = runCatching { JSONObject(text) }.getOrNull() ?: return
                alcance.launch {
                    if (o.optString("t") == "estado") {
                        ultimaPartida = o.getJSONObject("partida")
                        eventosPendientes += o.getJSONArray("eventos").textos()
                    }
                    _mensajes.emit(o)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = cerrado(webSocket, code)
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = cerrado(webSocket, 0)
        })
    }

    private fun cerrado(cual: WebSocket, codigo: Int) {
        alcance.launch {
            if (ws !== cual) return@launch
            ws = null
            when (codigo) {
                4401 -> { quiereConectar = false; _estado.value = Estado.SESION_INVALIDA }
                4001 -> { quiereConectar = false; _estado.value = Estado.REEMPLAZADA }
                else -> {
                    _estado.value = Estado.DESCONECTADO
                    if (quiereConectar) {
                        delay(minOf(10_000L, 1000L * (1 shl minOf(intentos++, 4))))
                        if (quiereConectar && ws == null) abrir()
                    }
                }
            }
        }
    }
}
