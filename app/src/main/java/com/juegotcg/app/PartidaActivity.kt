package com.juegotcg.app

import android.os.Bundle
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * El campo de juego. Se lee de arriba hacia abajo:
 * aviso de lo último que pasó → rival → campo del rival → tu campo → tu mano → vos → acciones.
 * Tocar una carta de la mano la juega; tocar una criatura tuya elige a quién atacar.
 */
class PartidaActivity : AppCompatActivity() {
    private lateinit var aviso: android.widget.TextView
    private lateinit var rival: android.widget.TextView
    private lateinit var campoRival: LinearLayout
    private lateinit var campoMio: LinearLayout
    private lateinit var mano: LinearLayout
    private lateinit var yo: android.widget.TextView
    private lateinit var finTurno: MaterialButton
    private var estado: EstadoPartida? = null
    private val historial = mutableListOf<String>()
    private var finMostrado = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = pantalla()
        aviso = p.texto(aviso = true).apply { textSize = 19f }
        p.titulo("Rival"); rival = p.texto()
        p.titulo("Campo del rival"); campoRival = columna(p)
        p.titulo("Tu campo"); campoMio = columna(p)
        p.titulo("Tu mano"); mano = columna(p)
        p.titulo("Vos"); yo = p.texto()
        p.titulo("Acciones")
        finTurno = p.boton("Terminar el turno", Colores.PRINCIPAL) { Conexion.enviar("fin_turno") }
        p.boton("Escuchar lo último que pasó") { mostrarHistorial() }
        p.boton("Rendirse", Colores.GRIS) { confirmarRendirse() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (estado?.terminada != false) finish() else confirmarRendirse()
            }
        })

        Conexion.ultimaPartida?.let { estado = EstadoPartida.desde(it) }
        tomarEventos()
        estado?.let { mostrar(it) }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    Conexion.mensajes.collect { m ->
                        when (m.optString("t")) {
                            "estado" -> {
                                val e = EstadoPartida.desde(m.getJSONObject("partida"))
                                estado = e
                                tomarEventos()
                                mostrar(e)
                            }
                            "error" -> aviso.text = m.getString("texto")
                        }
                    }
                }
                launch {
                    Conexion.estado.collect { e ->
                        if (e == Conexion.Estado.DESCONECTADO) aviso.text = "Se cortó la conexión. Reconectando…"
                        if (e == Conexion.Estado.CONECTADO) Conexion.ultimaPartida?.let { mostrar(EstadoPartida.desde(it)) }
                    }
                }
            }
        }
    }

    private fun columna(p: LinearLayout) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        p.addView(this)
    }

    /** Lee los eventos nuevos (texto para el aviso hablado). */
    private fun tomarEventos() {
        if (Conexion.eventosPendientes.isEmpty()) return
        val nuevos = Conexion.eventosPendientes.toList()
        Conexion.eventosPendientes.clear()
        historial += nuevos
        while (historial.size > 30) historial.removeAt(0)
        val e = estado
        val extra = if (e != null && e.miTurno) " Es tu turno. Tenés ${e.yo.mana} de maná." else ""
        aviso.text = nuevos.joinToString(" ") + extra
    }

    private fun mostrar(e: EstadoPartida) {
        estado = e
        rival.text = e.rival.resumen()
        yo.text = e.yo.resumen() + if (e.miTurno) " Es tu turno." else " Turno del rival."
        finTurno.isEnabled = e.miTurno

        campoRival.removeAllViews()
        if (e.rival.criaturas.isEmpty()) campoRival.texto("Vacío.")
        e.rival.campo.forEachIndexed { i, c ->
            if (c != null) campoRival.boton("Lugar ${i + 1}: ${c.descripcionEnCampo()}", Colores.RIVAL) {
                info(c.carta)
            }
        }

        campoMio.removeAllViews()
        if (e.yo.criaturas.isEmpty()) campoMio.texto("Vacío.")
        e.yo.campo.forEachIndexed { i, c ->
            if (c != null) campoMio.boton("Lugar ${i + 1}: ${c.descripcionEnCampo()}", Colores.CRIATURA) {
                elegirAtaque(c)
            }
        }

        mano.removeAllViews()
        if (e.yo.mano.isEmpty()) mano.texto("No tenés cartas.")
        for (c in e.yo.mano) {
            val alcanza = c.carta.coste <= e.yo.mana
            val texto = c.carta.descripcion() + if (e.miTurno && !alcanza) " No te alcanza el maná." else ""
            mano.boton(texto, if (c.carta.tipo == Carta.Tipo.CRIATURA) Colores.CRIATURA else Colores.HECHIZO) {
                jugar(c)
            }.alpha = if (e.miTurno && alcanza) 1f else 0.6f
        }

        if (e.terminada && !finMostrado) {
            finMostrado = true
            MaterialAlertDialogBuilder(this)
                .setTitle(if (e.gane == true) "¡Ganaste!" else "Perdiste")
                .setMessage(historial.takeLast(3).joinToString("\n"))
                .setPositiveButton("Volver al menú") { _, _ -> finish() }
                .setCancelable(false)
                .show()
        }
    }

    private fun info(c: Carta) {
        MaterialAlertDialogBuilder(this).setTitle(c.nombre).setMessage(c.descripcion())
            .setPositiveButton("Listo", null).show()
    }

    private fun jugar(c: Instancia) {
        val e = estado ?: return
        if (!e.miTurno) { info(c.carta); return }
        val carta = c.carta
        if (carta.necesitaObjetivo) {
            val blancos = e.rival.criaturas
            if (blancos.isEmpty()) { aviso.text = "El rival no tiene criaturas para ${carta.nombre}."; return }
            MaterialAlertDialogBuilder(this)
                .setTitle("${carta.nombre}: ¿a qué criatura?")
                .setItems(blancos.map { it.descripcionEnCampo() }.toTypedArray()) { _, i ->
                    Conexion.enviar("jugar", "uid" to c.uid, "objetivo" to blancos[i].uid)
                }
                .setNegativeButton("Cancelar", null).show()
        } else {
            MaterialAlertDialogBuilder(this)
                .setTitle(carta.nombre)
                .setMessage(carta.descripcion())
                .setPositiveButton(if (carta.tipo == Carta.Tipo.CRIATURA) "Jugar al campo" else "Lanzar") { _, _ ->
                    Conexion.enviar("jugar", "uid" to c.uid)
                }
                .setNegativeButton("Cancelar", null).show()
        }
    }

    private fun elegirAtaque(a: Instancia) {
        val e = estado ?: return
        if (!e.miTurno || !a.puedeAtacar) {
            aviso.text = if (!e.miTurno) "No es tu turno." else "${a.carta.nombre} no puede atacar todavía."
            return
        }
        val blancos = e.rival.criaturas
        val opciones = listOf("Directo a ${e.rival.nombre}, que tiene ${e.rival.vida} de vida") +
            blancos.map { it.descripcionEnCampo() }
        MaterialAlertDialogBuilder(this)
            .setTitle("${a.carta.nombre} ataca a…")
            .setItems(opciones.toTypedArray()) { _, i ->
                Conexion.enviar("atacar", "atacante" to a.uid, "objetivo" to if (i == 0) null else blancos[i - 1].uid)
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun mostrarHistorial() {
        MaterialAlertDialogBuilder(this).setTitle("Lo último que pasó")
            .setMessage(historial.takeLast(12).joinToString("\n").ifEmpty { "Todavía no pasó nada." })
            .setPositiveButton("Listo", null).show()
    }

    private fun confirmarRendirse() {
        MaterialAlertDialogBuilder(this).setTitle("¿Rendirte?").setMessage("Perdés la partida.")
            .setPositiveButton("Sí, rendirme") { _, _ -> Conexion.enviar("rendirse") }
            .setNegativeButton("Seguir jugando", null).show()
    }
}
