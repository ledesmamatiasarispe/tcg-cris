package com.juegotcg.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** Inicio de sesión y creación de cuenta (usuario y contraseña). */
class LoginActivity : AppCompatActivity() {
    private lateinit var sesion: Sesion

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sesion = Sesion(this)
        val p = pantalla()
        p.titulo("Juego TCG", grande = true)
        val aviso = p.texto(aviso = true)

        val usuario = p.campoTexto("Usuario").apply { setText(sesion.usuario ?: "") }
        val contrasena = p.campoTexto("Contraseña", contrasena = true)
        val botones = mutableListOf<View>()

        fun entrar(crear: Boolean) {
            val u = usuario.text.toString().trim()
            val c = contrasena.text.toString()
            if (u.isEmpty() || c.isEmpty()) { aviso.text = "Escribí el usuario y la contraseña."; return }
            botones.forEach { it.isEnabled = false }
            aviso.text = if (crear) "Creando la cuenta…" else "Entrando…"
            lifecycleScope.launch {
                try {
                    Api.entrar(sesion, u, c, crear)
                    irAlLobby()
                } catch (e: ErrorServidor) {
                    aviso.text = e.message
                } finally {
                    botones.forEach { it.isEnabled = true }
                }
            }
        }

        botones += p.boton("Entrar", Colores.PRINCIPAL) { entrar(crear = false) }
        botones += p.boton("Crear cuenta nueva") { entrar(crear = true) }
        p.texto("El nombre de usuario lleva de 3 a 20 letras o números. La contraseña, al menos 6 caracteres.")

        p.titulo("Servidor")
        val servidor = p.campoTexto("Dirección del servidor").apply { setText(sesion.servidor) }
        botones += p.boton("Guardar dirección del servidor") {
            sesion.servidor = servidor.text.toString()
            aviso.text = "Dirección guardada."
        }

        // Si ya había una sesión guardada, se entra directo.
        if (sesion.token != null) {
            aviso.text = "Entrando como ${sesion.usuario}…"
            lifecycleScope.launch {
                try {
                    Api.yo(sesion)
                    irAlLobby()
                } catch (e: ErrorServidor) {
                    if (e.codigo == 401) { sesion.token = null; aviso.text = "La sesión venció. Entrá de nuevo." }
                    else aviso.text = e.message
                }
            }
        }
    }

    private fun irAlLobby() {
        startActivity(Intent(this, LobbyActivity::class.java))
        finish()
    }
}
