package com.juegotcg.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Opciones: lo que casi nunca hace falta tocar.
 * - Actualizaciones: versión instalada, buscar a mano y el permiso para que se actualice sola.
 * - Avanzado: la dirección del servidor (viene configurada de fábrica).
 */
class OpcionesActivity : AppCompatActivity() {
    private lateinit var sesion: Sesion
    private lateinit var avisoVersion: TextView
    private lateinit var permitir: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sesion = Sesion(this)
        val p = pantalla()
        p.titulo("Opciones", grande = true)

        p.titulo("Actualizaciones")
        avisoVersion = p.texto("Versión instalada: ${Updater.currentVersionName(this)}.", aviso = true)
        p.boton("Buscar actualizaciones", Colores.PRINCIPAL) {
            avisoVersion.text = "Buscando actualizaciones…"
            lifecycleScope.launch {
                avisoVersion.text = withContext(Dispatchers.IO) {
                    try { Updater.checkAndInstall(this@OpcionesActivity, force = true) }
                    catch (e: Exception) { "No pude actualizar: ${e.message}" }
                } ?: "Ya tenés la última versión."
            }
        }
        permitir = p.boton("Permitir actualizaciones automáticas") {
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
        }

        p.titulo("Avanzado")
        p.texto("La app ya viene conectada al servidor del juego. Cambiá esto solo si te pasaron otra dirección.")
        val aviso = p.texto(aviso = true)
        val campo = p.campoTexto("Dirección del servidor").apply { setText(sesion.servidor) }
        p.boton("Guardar dirección") { cambiar(campo.text.toString(), aviso) }
        p.boton("Volver a la dirección de fábrica") {
            campo.setText(BuildConfig.SERVIDOR)
            cambiar(BuildConfig.SERVIDOR, aviso)
        }
        p.boton("Probar la conexión") {
            aviso.text = "Probando…"
            lifecycleScope.launch {
                aviso.text = withContext(Dispatchers.IO) {
                    try {
                        Api.http.newCall(Request.Builder().url(sesion.servidor + "/api/cartas").build()).execute().use { r ->
                            if (r.isSuccessful) "El servidor responde bien." else "El servidor respondió con error ${r.code}."
                        }
                    } catch (e: Exception) { "No pude conectar con ${sesion.servidor}." }
                }
            }
        }

        p.titulo("")
        p.boton("Volver", Colores.GRIS) { finish() }
    }

    override fun onStart() {
        super.onStart()
        permitir.visibility = if (Updater.canInstall(this)) View.GONE else View.VISIBLE
    }

    /** Cambia el servidor. La sesión es de un servidor, así que si cambia hay que entrar de nuevo. */
    private fun cambiar(nueva: String, aviso: TextView) {
        val limpia = nueva.trim().trimEnd('/')
        if (!limpia.startsWith("http://") && !limpia.startsWith("https://")) {
            aviso.text = "La dirección tiene que empezar con https:// o http://."; return
        }
        if (limpia == sesion.servidor) { aviso.text = "Esa ya es la dirección que está usando."; return }
        val habiaSesion = sesion.token != null
        lifecycleScope.launch {
            if (habiaSesion) { Conexion.desconectar(); Api.salir(sesion) }
            sesion.servidor = limpia
            if (habiaSesion) {
                startActivity(Intent(this@OpcionesActivity, LoginActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                finish()
            } else aviso.text = "Dirección guardada."
        }
    }
}
