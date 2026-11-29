package com.juegotcg.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

/** Menú principal: buscar rival en línea, mesa de práctica, ver las cartas, actualizaciones. */
class LobbyActivity : AppCompatActivity() {
    private lateinit var sesion: Sesion
    private var buscando = false
    private lateinit var avisoVersion: TextView
    private lateinit var permitir: com.google.android.material.button.MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        delegate.localNightMode = AppCompatDelegate.MODE_NIGHT_YES // la portada siempre es oscura
        super.onCreate(savedInstanceState)
        sesion = Sesion(this)
        val p = pantallaPortada()
        p.logo("Juego TCG", "CARTAS · DUELOS · EVOLUCIÓN")
        val abanico = AbanicoCartas(this)
        p.addView(abanico)

        val ficha = p.panel()
        ficha.textoClaro("Hola, ${sesion.usuario}").apply {
            setTextColor(Portada.ORO); textSize = 22f; typeface = android.graphics.Typeface.DEFAULT_BOLD
            androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
        }
        val conexion = ficha.textoClaro(aviso = true)
        val stats = ficha.textoClaro()

        lateinit var buscar: com.google.android.material.button.MaterialButton
        buscar = p.botonEpico("⚔️ Buscar rival en línea", Portada.FUEGO) {
            if (buscando) Conexion.enviar("cancelar") else Conexion.enviar("buscar")
        }
        val maquina = p.botonEpico("🛡️ Mesa de práctica (solo)", Portada.BOSQUE) { Conexion.enviar("practica") }
        p.botonEpico("📖 Álbum de cartas", Portada.MAR) { startActivity(Intent(this, AlbumActivity::class.java)) }
        // Aviso de actualizaciones: solo se ve cuando hay algo que decir (instalando o falta el permiso).
        avisoVersion = p.textoClaro(aviso = true)
        permitir = p.botonEpico("Permitir actualizaciones automáticas", Portada.MAGIA) {
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
        }
        p.botonSuave("⚙️ Opciones") { startActivity(Intent(this, OpcionesActivity::class.java)) }
        if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)

        p.botonSuave("Cerrar sesión") {
            lifecycleScope.launch {
                Conexion.desconectar()
                Api.salir(sesion)
                startActivity(Intent(this@LobbyActivity, LoginActivity::class.java))
                finish()
            }
        }

        fun actualizarBuscar() {
            buscar.text = if (buscando) "✋ Cancelar la búsqueda" else "⚔️ Buscar rival en línea"
        }

        lifecycleScope.launch {
            try {
                Api.cargarCatalogo(sesion)
                abanico.mostrar(Catalogo.cartas.values.filter { it.tipo == Carta.Tipo.CRIATURA }.shuffled().take(5))
            } catch (e: ErrorServidor) { conexion.text = e.message }
            Conexion.conectar(sesion)
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    runCatching { Api.yo(sesion) }.onSuccess {
                        stats.text = "Partidas ganadas: ${it.getInt("ganadas")}. Perdidas: ${it.getInt("perdidas")}."
                    }
                }
                launch {
                    Conexion.estado.collect { e ->
                        val listo = e == Conexion.Estado.CONECTADO
                        buscar.isEnabled = listo; maquina.isEnabled = listo
                        buscar.alpha = if (listo) 1f else 0.5f; maquina.alpha = if (listo) 1f else 0.5f
                        conexion.text = when (e) {
                            Conexion.Estado.CONECTADO -> "Conectado."
                            Conexion.Estado.CONECTANDO -> "Conectando con el servidor…"
                            Conexion.Estado.DESCONECTADO -> "Sin conexión. Reintentando…"
                            Conexion.Estado.SESION_INVALIDA -> "La sesión venció. Cerrá sesión y entrá de nuevo."
                            Conexion.Estado.REEMPLAZADA -> "Entraste con esta cuenta desde otro teléfono."
                        }
                        if (!listo) { buscando = false; actualizarBuscar() }
                    }
                }
                launch {
                    Conexion.mensajes.collect { m ->
                        when (m.optString("t")) {
                            "esperando" -> { buscando = true; actualizarBuscar(); conexion.text = "Buscando un rival. Esperá a que alguien más busque." }
                            "cancelado" -> { buscando = false; actualizarBuscar(); conexion.text = "Búsqueda cancelada." }
                            "error" -> conexion.text = m.getString("texto")
                            "estado" -> if (!m.getJSONObject("partida").getBoolean("terminada")) {
                                buscando = false; actualizarBuscar()
                                startActivity(Intent(this@LobbyActivity, PartidaActivity::class.java))
                            }
                        }
                    }
                }
            }
        }
    }

    /** Al volver al menú: revisa (como mucho cada 15 minutos) si hay versión nueva y la instala. */
    override fun onStart() {
        super.onStart()
        val puede = Updater.canInstall(this)
        permitir.visibility = if (puede) android.view.View.GONE else android.view.View.VISIBLE
        avisoVersion.text = if (puede) "" else
            "Para que el juego se actualice solo, tocá «Permitir actualizaciones automáticas» y activá el permiso."
        lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) { Updater.quickCheck(this@LobbyActivity) } ?: return@launch
            avisoVersion.text = "Instalando la versión nueva ${r.name}…"
            try { withContext(Dispatchers.IO) { Updater.installRelease(this@LobbyActivity, r) } }
            catch (e: Exception) { avisoVersion.text = "No pude actualizar: ${e.message}" }
        }
    }
}
