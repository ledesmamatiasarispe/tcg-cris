package com.juegotcg.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** Inicio de sesión y creación de cuenta (usuario y contraseña). */
class LoginActivity : AppCompatActivity() {
    private lateinit var sesion: Sesion

    override fun onCreate(savedInstanceState: Bundle?) {
        delegate.localNightMode = AppCompatDelegate.MODE_NIGHT_YES // la portada siempre es oscura
        super.onCreate(savedInstanceState)
        sesion = Sesion(this)
        val p = pantallaPortada()
        p.logo("Juego TCG", "CARTAS · DUELOS · EVOLUCIÓN")
        val abanico = AbanicoCartas(this)
        p.addView(abanico)
        lifecycleScope.launch {
            // El catálogo es público: con él, el abanico muestra cartas de verdad.
            runCatching { Api.cargarCatalogo(sesion) }.onSuccess {
                abanico.mostrar(Catalogo.cartas.values.filter { it.tipo == Carta.Tipo.CRIATURA }.shuffled().take(5))
            }
        }
        val aviso = p.textoClaro(aviso = true, centrado = true)

        val caja = p.panel()
        val usuario = caja.campoTexto("Usuario").apply { setText(sesion.usuario ?: "") }
        val contrasena = caja.campoTexto("Contraseña", contrasena = true)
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

        botones += p.botonEpico("⚔️ Entrar a jugar", Portada.FUEGO) { entrar(crear = false) }
        botones += p.botonEpico("✨ Crear cuenta nueva", Portada.MAGIA) { entrar(crear = true) }
        p.textoClaro("El nombre de usuario lleva de 3 a 20 letras o números. La contraseña, al menos 6 caracteres.", centrado = true)
            .apply { alpha = 0.8f; textSize = 14f }
        p.botonSuave("⚙️ Opciones") { startActivity(Intent(this, OpcionesActivity::class.java)) }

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
