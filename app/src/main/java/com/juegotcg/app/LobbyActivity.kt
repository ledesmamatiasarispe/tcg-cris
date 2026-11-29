package com.juegotcg.app

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

/** Menú principal: buscar rival en línea, jugar contra la máquina, ver las cartas. */
class LobbyActivity : AppCompatActivity() {
    private lateinit var sesion: Sesion
    private var buscando = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sesion = Sesion(this)
        val p = pantalla()
        p.titulo("Hola, ${sesion.usuario}", grande = true)
        val conexion = p.texto(aviso = true)
        val stats = p.texto()

        lateinit var buscar: com.google.android.material.button.MaterialButton
        buscar = p.boton("Buscar rival en línea", Colores.PRINCIPAL) {
            if (buscando) Conexion.enviar("cancelar") else Conexion.enviar("buscar")
        }
        val maquina = p.boton("Mesa de práctica (solo)", Colores.CRIATURA) { Conexion.enviar("practica") }
        p.boton("Ver las cartas") { startActivity(Intent(this, CartasActivity::class.java)) }
        p.boton("Cerrar sesión", Colores.GRIS) {
            lifecycleScope.launch {
                Conexion.desconectar()
                Api.salir(sesion)
                startActivity(Intent(this@LobbyActivity, LoginActivity::class.java))
                finish()
            }
        }

        fun actualizarBuscar() {
            buscar.text = if (buscando) "Cancelar la búsqueda" else "Buscar rival en línea"
        }

        lifecycleScope.launch {
            try { Api.cargarCatalogo(sesion) } catch (e: ErrorServidor) { conexion.text = e.message }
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
}
