package com.juegotcg.app

import android.content.ClipData
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * El campo de juego, con arrastrar y soltar. De arriba hacia abajo:
 *   aviso · zonas del rival (descarte, huevos, mazo, escudos) · crianza y batalla del rival
 *   · medidor de memoria · tu crianza y tu batalla · tus zonas · tu mano · botones.
 *
 * Mantener apretada una carta la levanta; se suelta en la zona destino (se ilumina dónde se puede).
 * Tocarla abre la lista de lo que se puede hacer con ella. Las mismas opciones están como
 * acciones de TalkBack (menú de acciones), así se juega igual sin arrastrar.
 */
class PartidaActivity : AppCompatActivity() {

    /** Lo que se está arrastrando. */
    private sealed interface Origen {
        data class DeMano(val inst: Instancia) : Origen
        data object Huevo : Origen
        data class PilaMia(val pila: Pila, val enCrianza: Boolean) : Origen
    }

    /** Dónde se puede soltar. */
    private sealed interface Destino {
        data object Batalla : Destino
        data object Crianza : Destino
        data object Descarte : Destino
        data object EscudosRival : Destino
        data class SobrePila(val pila: Pila) : Destino
    }

    private lateinit var aviso: TextView
    private lateinit var zonasRival: LinearLayout
    private lateinit var campoRival: LinearLayout
    private lateinit var memoria: LinearLayout
    private lateinit var campoMio: LinearLayout
    private lateinit var zonasMias: LinearLayout
    private lateinit var mano: LinearLayout
    private lateinit var pasar: MaterialButton
    private var estado: EstadoPartida? = null
    private val historial = mutableListOf<String>()
    private var finMostrado = false

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
    private val cartaAncho by lazy { dp(66) }
    private val cartaAlto by lazy { dp(92) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setBackgroundColor(Color.parseColor("#1B1F2A"))
        }
        ViewCompat.setOnApplyWindowInsetsListener(raiz) { v, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(top = b.top + dp(4), bottom = b.bottom + dp(4)); ins
        }
        setContentView(raiz)

        aviso = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 15f; maxLines = 3
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        raiz.addView(aviso)
        zonasRival = fila(raiz)
        campoRival = fila(raiz)
        memoria = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        raiz.addView(memoria, LinearLayout.LayoutParams(-1, dp(34)).apply { setMargins(0, dp(6), 0, dp(6)) })
        campoMio = fila(raiz)
        zonasMias = fila(raiz)
        mano = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        raiz.addView(HorizontalScrollView(this).apply { addView(mano) },
            LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(4) })
        ViewCompat.setAccessibilityPaneTitle(mano, "Tu mano")

        val botones = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        raiz.addView(botones)
        fun boton(texto: String, peso: Float, color: Int, f: () -> Unit) = MaterialButton(this).apply {
            text = texto; isAllCaps = false; textSize = 15f; setOnClickListener { f() }
            backgroundTintList = android.content.res.ColorStateList.valueOf(color)
            botones.addView(this, LinearLayout.LayoutParams(0, dp(56), peso).apply { marginEnd = dp(4) })
        }
        boton("−", 0.6f, Colores.GRIS) { Conexion.enviar("memoria", "delta" to -1) }.contentDescription = "Bajar memoria"
        boton("+", 0.6f, Colores.GRIS) { Conexion.enviar("memoria", "delta" to 1) }.contentDescription = "Subir memoria"
        pasar = boton("Pasar turno", 1.6f, Colores.PRINCIPAL) { Conexion.enviar("fin_turno") }
        boton("Más", 1f, Colores.GRIS) { menuGeneral() }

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
                    }
                }
            }
        }
    }

    private fun fila(padre: LinearLayout) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        padre.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
    }

    // ---------------- dibujo ----------------

    private fun colorDe(c: Carta) = when (c.color) {
        "rojo" -> if (c.tipo == Carta.Tipo.HUEVO) Color.parseColor("#E57373") else Color.parseColor("#C62828")
        "azul" -> if (c.tipo == Carta.Tipo.HUEVO) Color.parseColor("#64B5F6") else Color.parseColor("#1565C0")
        else -> Color.parseColor("#546E7A")
    }

    private fun fondo(color: Int, borde: Int = Color.WHITE) = GradientDrawable().apply {
        cornerRadius = dp(8).toFloat(); setColor(color); setStroke(dp(2), borde)
    }

    /** Una carta o un montón dibujado como carta. */
    private fun carta(texto: String, color: Int, descripcion: String): TextView = TextView(this).apply {
        text = texto
        contentDescription = descripcion
        gravity = Gravity.CENTER
        textSize = 11f
        setTextColor(Color.WHITE)
        background = fondo(color)
        setPadding(dp(3), dp(3), dp(3), dp(3))
        layoutParams = LinearLayout.LayoutParams(cartaAncho, cartaAlto).apply { marginEnd = dp(5) }
        isFocusable = true
    }

    private fun monton(nombre: String, cantidad: Int, color: Int, descripcion: String) =
        carta("$nombre\n$cantidad", color, descripcion)

    /** Una zona contenedora (crianza o batalla), con su título. */
    private fun zona(titulo: String, ancho: Int, descripcion: String): Pair<LinearLayout, LinearLayout> {
        val caja = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = fondo(Color.parseColor("#262C3A"), Color.parseColor("#3D4659"))
            setPadding(dp(4), dp(2), dp(4), dp(4))
            contentDescription = descripcion
            minimumHeight = cartaAlto + dp(22)
        }
        caja.addView(TextView(this).apply {
            text = titulo; textSize = 11f; setTextColor(Color.parseColor("#B0BEC5"))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        val contenido = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        caja.addView(contenido)
        caja.layoutParams = if (ancho > 0) LinearLayout.LayoutParams(ancho, -2).apply { marginEnd = dp(5) }
        else LinearLayout.LayoutParams(0, -2, 1f)
        return caja to contenido
    }

    private fun mostrar(e: EstadoPartida) {
        val yo = e.yo
        val rv = e.rival
        val gris = Color.parseColor("#37474F")

        // ---- Rival ----
        zonasRival.removeAllViews()
        zonasRival.addView(monton("Descarte", rv.descarte.size, gris, "Descarte del rival: ${rv.descarte.size} cartas.").apply {
            setOnClickListener { verDescarte(rv) }
        })
        zonasRival.addView(monton("Huevos", rv.huevos, gris, "Huevos del rival: ${rv.huevos}."))
        zonasRival.addView(monton("Mazo", rv.mazo, gris, "Mazo del rival: ${rv.mazo} cartas."))
        zonasRival.addView(monton("Escudos", rv.escudos, Color.parseColor("#6A1B9A"),
            "Escudos del rival: ${rv.escudos}. Soltá acá una criatura tuya para atacarlos.").also {
            destino(it, Destino.EscudosRival)
        })
        zonasRival.addView(TextView(this).apply {
            text = "${rv.nombre}\nMano: ${rv.manoCantidad}"
            setTextColor(Color.WHITE); textSize = 13f
            contentDescription = rv.resumen()
        })

        campoRival.removeAllViews()
        val (criR, criRc) = zona("Crianza", cartaAncho + dp(10), "Zona de crianza del rival")
        rv.crianza?.let { criRc.addView(vistaPila(it, mia = false)) }
            ?: criR.apply { contentDescription = "Zona de crianza del rival: vacía." }
        val (batR, batRc) = zona("Batalla del rival", 0, "Zona de batalla del rival")
        if (rv.batalla.isEmpty()) batR.contentDescription = "Zona de batalla del rival: vacía."
        rv.batalla.forEach { batRc.addView(vistaPila(it, mia = false)) }
        campoRival.addView(criR); campoRival.addView(conScroll(batR))

        // ---- Memoria ----
        memoria.removeAllViews()
        memoria.contentDescription = e.memoriaTexto() + if (e.miTurno) " Es tu turno." else " Turno del rival."
        memoria.isFocusable = true
        for (v in -10..10) {
            val activo = v == e.memoria
            memoria.addView(TextView(this).apply {
                text = if (activo || v == 0 || v % 5 == 0) "${kotlin.math.abs(v)}" else ""
                gravity = Gravity.CENTER; textSize = 10f
                setTextColor(Color.WHITE)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                background = fondo(
                    when {
                        activo -> Color.parseColor("#FFC107")
                        v > 0 -> Color.parseColor("#2E4A7A")
                        v < 0 -> Color.parseColor("#7A2E2E")
                        else -> Color.parseColor("#455A64")
                    }, Color.parseColor("#1B1F2A"))
                if (activo) setTextColor(Color.BLACK)
            }, LinearLayout.LayoutParams(0, -1, 1f))
        }

        // ---- Yo ----
        campoMio.removeAllViews()
        val (cri, cric) = zona("Crianza", cartaAncho + dp(10), "Tu zona de crianza")
        yo.crianza?.let { cric.addView(vistaPila(it, mia = true)) }
            ?: cri.apply { contentDescription = "Tu zona de crianza: vacía. Soltá acá un huevo." }
        destino(cri, Destino.Crianza)
        val (bat, batc) = zona("Tu batalla", 0, "Tu zona de batalla")
        if (yo.batalla.isEmpty()) bat.contentDescription = "Tu zona de batalla: vacía. Soltá acá una carta de la mano."
        yo.batalla.forEach { batc.addView(vistaPila(it, mia = true)) }
        destino(bat, Destino.Batalla)
        campoMio.addView(cri); campoMio.addView(conScroll(bat))

        zonasMias.removeAllViews()
        zonasMias.addView(monton("Escudos", yo.escudos, Color.parseColor("#6A1B9A"), "Tus escudos: ${yo.escudos}."))
        zonasMias.addView(monton("Mazo", yo.mazo, gris, "Tu mazo: ${yo.mazo} cartas."))
        zonasMias.addView(monton("Huevos", yo.huevos, Color.parseColor("#8D6E63"), "Tus huevos: ${yo.huevos}.").also {
            fuente(it, Origen.Huevo, "Huevo")
        })
        zonasMias.addView(monton("Descarte", yo.descarte.size, gris, "Tu descarte: ${yo.descarte.size} cartas.").also {
            destino(it, Destino.Descarte)
            it.setOnClickListener { verDescarte(yo) }
        })

        mano.removeAllViews()
        if (yo.mano.isEmpty()) mano.addView(TextView(this).apply { text = "Sin cartas en la mano."; setTextColor(Color.WHITE) })
        for (c in yo.mano) {
            val v = carta(c.carta.rotulo(), colorDe(c.carta), "En tu mano: " + c.carta.descripcion())
            fuente(v, Origen.DeMano(c), c.carta.nombre)
            mano.addView(v)
        }

        pasar.isEnabled = e.miTurno
        pasar.text = if (e.miTurno) "Pasar turno" else "Turno rival"

        if (e.terminada && !finMostrado) {
            finMostrado = true
            MaterialAlertDialogBuilder(this)
                .setTitle(if (e.gane == true) "¡Ganaste!" else "Perdiste")
                .setMessage(historial.takeLast(3).joinToString("\n"))
                .setPositiveButton("Volver al menú") { _, _ -> finish() }
                .setCancelable(false).show()
        }
    }

    private fun conScroll(v: View) = HorizontalScrollView(this).apply {
        addView(v.apply { layoutParams = ViewGroup.LayoutParams(-2, -2) })
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        isFillViewport = true
    }

    private fun vistaPila(p: Pila, mia: Boolean): TextView {
        val extra = if (p.cartas.size > 1) "\n+${p.cartas.size - 1}" else ""
        val v = carta(p.arriba.carta.rotulo() + extra, colorDe(p.arriba.carta),
            (if (mia) "Tuya: " else "Del rival: ") + p.descripcion())
        if (p.girada) {
            // Girada: la carta acostada ocupa más ancho, se le deja lugar a los costados.
            v.rotation = 90f; v.alpha = 0.8f
            val sobra = (cartaAlto - cartaAncho) / 2
            (v.layoutParams as LinearLayout.LayoutParams).setMargins(sobra, 0, sobra + dp(5), 0)
        }
        if (mia) {
            val enCrianza = estado?.yo?.crianza?.uid == p.uid
            fuente(v, Origen.PilaMia(p, enCrianza), p.arriba.carta.nombre)
            destino(v, Destino.SobrePila(p))
        } else {
            v.setOnClickListener { info(p.descripcion()) }
        }
        return v
    }

    // ---------------- arrastrar y soltar ----------------

    /** Qué se puede hacer con este origen: (texto, acción). Lo usan el toque, TalkBack y el soltar. */
    private fun opciones(o: Origen): List<Pair<String, () -> Unit>> {
        val e = estado ?: return emptyList()
        val lista = mutableListOf<Pair<String, () -> Unit>>()
        if (e.miTurno) {
            val destinos = listOf(Destino.Batalla, Destino.Crianza, Destino.Descarte, Destino.EscudosRival) +
                e.yo.pilas().map { Destino.SobrePila(it) }
            for (d in destinos) if (sePuede(o, d)) lista += etiqueta(o, d) to { soltar(o, d) }
            if (o is Origen.PilaMia && !o.enCrianza) {
                lista += (if (o.pila.girada) "Enderezar" else "Girar") to { Conexion.enviar("girar", "pila" to o.pila.uid) }
            }
        }
        when (o) {
            is Origen.DeMano -> lista += "Ver la carta" to { info(o.inst.carta.descripcion()) }
            is Origen.PilaMia -> lista += "Ver la pila" to { verPila(o.pila) }
            Origen.Huevo -> {}
        }
        return lista
    }

    private fun sePuede(o: Origen, d: Destino): Boolean {
        val e = estado ?: return false
        if (!e.miTurno) return false
        return when (o) {
            is Origen.DeMano -> when (d) {
                Destino.Batalla -> o.inst.carta.tipo != Carta.Tipo.HUEVO
                Destino.Descarte -> true
                is Destino.SobrePila -> o.inst.carta.puedeEvolucionarSobre(d.pila.arriba.carta)
                else -> false
            }
            Origen.Huevo -> d == Destino.Crianza && e.yo.crianza == null && e.yo.huevos > 0
            is Origen.PilaMia -> when (d) {
                Destino.Batalla -> o.enCrianza && o.pila.arriba.carta.nivel >= 3
                Destino.Descarte -> true
                Destino.EscudosRival -> !o.enCrianza && !o.pila.girada
                else -> false
            }
        }
    }

    private fun etiqueta(o: Origen, d: Destino): String = when (d) {
        Destino.Batalla -> if (o is Origen.DeMano) {
            val c = o.inst.carta
            if (c.tipo == Carta.Tipo.OPCION) "Usar, cuesta ${c.coste}" else "Jugar a la zona de batalla, cuesta ${c.coste}"
        } else "Mover a la zona de batalla"
        Destino.Crianza -> "Incubar un huevo"
        Destino.Descarte -> if (o is Origen.DeMano) "Descartar" else "Mandar al descarte"
        Destino.EscudosRival -> "Atacar los escudos del rival"
        is Destino.SobrePila -> {
            val c = (o as Origen.DeMano).inst.carta
            "Evolucionar sobre ${d.pila.arriba.carta.nombre}, cuesta ${c.costeEvolucion}"
        }
    }

    private fun soltar(o: Origen, d: Destino) {
        when (o) {
            is Origen.DeMano -> when (d) {
                Destino.Batalla -> Conexion.enviar("jugar", "uid" to o.inst.uid)
                Destino.Descarte -> Conexion.enviar("descartar", "uid" to o.inst.uid)
                is Destino.SobrePila -> Conexion.enviar("jugar", "uid" to o.inst.uid, "sobre" to d.pila.uid)
                else -> {}
            }
            Origen.Huevo -> Conexion.enviar("incubar")
            is Origen.PilaMia -> when (d) {
                Destino.Batalla -> Conexion.enviar("a_batalla", "pila" to o.pila.uid)
                Destino.Descarte -> Conexion.enviar("descartar", "pila" to o.pila.uid)
                Destino.EscudosRival -> {
                    Conexion.enviar("girar", "pila" to o.pila.uid)
                    Conexion.enviar("romper_escudo")
                }
                else -> {}
            }
        }
    }

    /** Hace que la vista se pueda arrastrar, tocar (menú) y usar con acciones de TalkBack. */
    private fun fuente(v: View, o: Origen, nombre: String) {
        v.setOnLongClickListener {
            if (estado?.miTurno != true) return@setOnLongClickListener false
            v.startDragAndDrop(ClipData.newPlainText("carta", nombre), View.DragShadowBuilder(v), o, 0)
            true
        }
        v.setOnClickListener {
            val ops = opciones(o)
            if (ops.isEmpty()) return@setOnClickListener
            MaterialAlertDialogBuilder(this).setTitle(nombre)
                .setItems(ops.map { it.first }.toTypedArray()) { _, i -> ops[i].second() }
                .setNegativeButton("Cancelar", null).show()
        }
        for ((texto, accion) in opciones(o)) {
            ViewCompat.addAccessibilityAction(v, texto) { _, _ -> accion(); true }
        }
    }

    private fun destino(v: View, d: Destino) {
        val listo = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setStroke(dp(3), Color.parseColor("#FFC107")) }
        val encima = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat(); setStroke(dp(4), Color.parseColor("#FFEB3B")); setColor(Color.parseColor("#55FFEB3B"))
        }
        v.setOnDragListener { _, ev ->
            val o = ev.localState as? Origen ?: return@setOnDragListener false
            when (ev.action) {
                DragEvent.ACTION_DRAG_STARTED -> sePuede(o, d).also { if (it) v.foreground = listo }
                DragEvent.ACTION_DRAG_ENTERED -> { v.foreground = encima; true }
                DragEvent.ACTION_DRAG_EXITED -> { v.foreground = listo; true }
                DragEvent.ACTION_DROP -> { soltar(o, d); true }
                DragEvent.ACTION_DRAG_ENDED -> { v.foreground = null; true }
                else -> true
            }
        }
    }

    // ---------------- textos y menús ----------------

    private fun tomarEventos() {
        if (Conexion.eventosPendientes.isEmpty()) return
        val nuevos = Conexion.eventosPendientes.toList()
        Conexion.eventosPendientes.clear()
        historial += nuevos
        while (historial.size > 40) historial.removeAt(0)
        val e = estado
        val extra = if (e != null && e.miTurno) " Es tu turno. ${e.memoriaTexto()}" else ""
        aviso.text = nuevos.takeLast(3).joinToString(" ") + extra
    }

    private fun info(texto: String) {
        MaterialAlertDialogBuilder(this).setMessage(texto).setPositiveButton("Listo", null).show()
    }

    private fun verPila(p: Pila) = info(p.cartas.reversed().joinToString("\n") { it.carta.descripcion() })

    private fun verDescarte(j: EstadoJugador) = info(
        if (j.descarte.isEmpty()) "El descarte está vacío."
        else j.descarte.reversed().joinToString("\n") { it.carta.nombre })

    private fun menuGeneral() {
        val e = estado
        val ops = listOf(
            "Escuchar lo último que pasó" to {
                info(historial.takeLast(12).joinToString("\n").ifEmpty { "Todavía no pasó nada." })
            },
            "Resumen del campo" to { if (e != null) info(resumen(e)) },
            "Rendirse" to { confirmarRendirse() },
        )
        MaterialAlertDialogBuilder(this)
            .setItems(ops.map { it.first }.toTypedArray()) { _, i -> ops[i].second() }
            .setNegativeButton("Cerrar", null).show()
    }

    private fun resumen(e: EstadoPartida) = buildString {
        appendLine(e.memoriaTexto() + if (e.miTurno) " Es tu turno." else " Turno del rival.")
        appendLine(e.rival.resumen())
        appendLine("Batalla del rival: " + e.rival.batalla.joinToString("; ") { it.arriba.carta.nombre }.ifEmpty { "vacía" } + ".")
        appendLine("Tu batalla: " + e.yo.batalla.joinToString("; ") { it.arriba.carta.nombre }.ifEmpty { "vacía" } + ".")
        appendLine("Tu crianza: " + (e.yo.crianza?.arriba?.carta?.nombre ?: "vacía") + ".")
        append(e.yo.resumen())
    }

    private fun confirmarRendirse() {
        MaterialAlertDialogBuilder(this).setTitle("¿Rendirte?").setMessage("Perdés la partida.")
            .setPositiveButton("Sí, rendirme") { _, _ -> Conexion.enviar("rendirse") }
            .setNegativeButton("Seguir jugando", null).show()
    }
}
