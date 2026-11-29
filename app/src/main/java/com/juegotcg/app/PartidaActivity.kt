package com.juegotcg.app

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.ClipData
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Point
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.DragEvent
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * El campo de juego, con arrastrar y soltar. De arriba hacia abajo:
 *   aviso · zonas del rival (descarte, huevos, mazo, escudos) · crianza y batalla del rival
 *   · medidor de memoria · tu crianza y tu batalla · tus zonas · tu mano · botones.
 *
 * Arrastrar: tocar una carta y deslizarla hacia arriba o abajo (de costado se desplaza la fila),
 * o mantenerla apretada. Mientras se arrastra, solo los lugares donde se puede soltar laten en dorado;
 * el que está debajo se pone verde y arriba se lee qué va a pasar.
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
    private lateinit var pista: TextView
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
    private val handler = Handler(Looper.getMainLooper())

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
    private val cartaAncho by lazy { dp(70) }
    private val cartaAlto by lazy { cartaAncho * 88 / 63 }

    // Brillo que late en los lugares donde se puede soltar (uno solo para todos).
    private val iluminados = mutableSetOf<GradientDrawable>()
    private val latido = ValueAnimator.ofInt(90, 255).apply {
        duration = 550; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE
        addUpdateListener { a -> val v = a.animatedValue as Int; iluminados.forEach { it.alpha = v } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        delegate.localNightMode = AppCompatDelegate.MODE_NIGHT_YES
        super.onCreate(savedInstanceState)
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        val marco = FrameLayout(this).apply { background = FondoMagico(); addView(raiz) }
        ViewCompat.setOnApplyWindowInsetsListener(marco) { v, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(top = b.top + dp(2), bottom = b.bottom + dp(2), left = b.left, right = b.right); ins
        }
        setContentView(marco)

        aviso = TextView(this).apply {
            setTextColor(Color.parseColor("#EDE7F6")); textSize = 14f; maxLines = 3
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        raiz.addView(aviso)
        zonasRival = fila(raiz)
        campoRival = fila(raiz)
        memoria = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        raiz.addView(memoria, LinearLayout.LayoutParams(-1, dp(32)).apply { setMargins(0, dp(6), 0, dp(6)) })
        campoMio = fila(raiz)
        zonasMias = fila(raiz)
        mano = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(4), dp(10), dp(4), dp(4)) }
        raiz.addView(HorizontalScrollView(this).apply { addView(mano); isHorizontalScrollBarEnabled = false },
            LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(2) })
        ViewCompat.setAccessibilityPaneTitle(mano, "Tu mano")

        val botones = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        raiz.addView(botones)
        fun boton(texto: String, peso: Float, colores: IntArray, f: () -> Unit) = MaterialButton(this).apply {
            text = texto; isAllCaps = false; textSize = 15f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE); setOnClickListener { f() }
            backgroundTintList = null
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colores).apply {
                cornerRadius = dp(16).toFloat(); setStroke(dp(1), Color.argb(140, 255, 236, 179))
            }
            botones.addView(this, LinearLayout.LayoutParams(0, dp(54), peso).apply { marginEnd = dp(4) })
        }
        boton("−", 0.6f, Portada.SOMBRA) { Conexion.enviar("memoria", "delta" to -1) }.contentDescription = "Bajar memoria"
        boton("+", 0.6f, Portada.SOMBRA) { Conexion.enviar("memoria", "delta" to 1) }.contentDescription = "Subir memoria"
        pasar = boton("Pasar turno", 1.6f, Portada.FUEGO) { Conexion.enviar("fin_turno") }
        boton("Más", 1f, Portada.MAGIA) { menuGeneral() }

        // Cartel que dice qué va a pasar al soltar (solo para ver; TalkBack usa los menús).
        pista = TextView(this).apply {
            setTextColor(Color.BLACK); textSize = 15f; typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(8), dp(14), dp(8)); gravity = Gravity.CENTER
            background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(Portada.ORO) }
            elevation = dp(10).toFloat(); visibility = View.GONE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        marco.addView(pista, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(60) })
        // Si se suelta en cualquier otro lado, el cartel y el brillo se apagan igual.
        marco.setOnDragListener { _, ev ->
            if (ev.action == DragEvent.ACTION_DRAG_STARTED) return@setOnDragListener ev.localState is Origen
            if (ev.action == DragEvent.ACTION_DRAG_ENDED) terminarArrastre()
            true
        }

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

    override fun onDestroy() {
        latido.cancel(); handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun fila(padre: LinearLayout) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        padre.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
    }

    // ---------------- dibujo ----------------

    private fun vidrio(borde: Int = Color.argb(110, 179, 136, 255)) = GradientDrawable().apply {
        cornerRadius = dp(12).toFloat(); setColor(Color.argb(120, 30, 16, 60)); setStroke(dp(1), borde)
    }

    /** Una carta de verdad (dibujada como en el álbum). Para TalkBack se lee [descripcion]. */
    private fun vistaCarta(c: Carta, descripcion: String, extra: String? = null): FrameLayout = FrameLayout(this).apply {
        contentDescription = descripcion
        isFocusable = true
        clipChildren = false
        addView(CartaDibujo(context).apply {
            carta = c; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(cartaAncho, cartaAlto))
        if (extra != null) addView(insignia(extra), FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END))
        layoutParams = LinearLayout.LayoutParams(cartaAncho, cartaAlto).apply { marginEnd = dp(6) }
        elevation = dp(3).toFloat()
    }

    private fun insignia(texto: String) = TextView(this).apply {
        text = texto; textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.BLACK)
        setPadding(dp(6), dp(1), dp(6), dp(1))
        background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(Portada.ORO); setStroke(dp(1), Color.BLACK) }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Un montón (mazo, huevos, escudos, descarte): dorsos apilados, el número y el nombre. */
    private fun monton(nombre: String, cantidad: Int, arriba: Int, abajo: Int, descripcion: String, tope: Carta? = null): FrameLayout {
        val ancho = dp(52); val alto = ancho * 88 / 63
        return FrameLayout(this).apply {
            contentDescription = descripcion
            isFocusable = true
            clipChildren = false
            val capas = when { cantidad <= 0 -> 0; cantidad < 3 -> cantidad; else -> 3 }
            if (capas == 0) addView(View(context).apply {
                background = GradientDrawable().apply { cornerRadius = dp(6).toFloat(); setStroke(dp(1), Color.argb(120, 255, 255, 255)) }
            }, FrameLayout.LayoutParams(ancho, alto, Gravity.CENTER_HORIZONTAL))
            for (i in 0 until capas) {
                val v: View = if (tope != null && i == capas - 1) CartaDibujo(context).apply { carta = tope }
                              else DorsoCarta(context, arriba, abajo)
                v.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                v.translationX = (i * dp(2)).toFloat(); v.translationY = -(i * dp(2)).toFloat()
                addView(v, FrameLayout.LayoutParams(ancho, alto, Gravity.CENTER_HORIZONTAL))
            }
            addView(insignia("$cantidad"), FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
            addView(TextView(context).apply {
                text = nombre; textSize = 10f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                setShadowLayer(4f, 0f, 1f, Color.BLACK); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, FrameLayout.LayoutParams(ancho, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
            layoutParams = LinearLayout.LayoutParams(ancho + dp(8), alto + dp(6)).apply { marginEnd = dp(4) }
        }
    }

    /** Una zona contenedora (crianza o batalla), con su título. */
    private fun zona(titulo: String, ancho: Int, descripcion: String): Pair<LinearLayout, LinearLayout> {
        val caja = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = vidrio()
            setPadding(dp(6), dp(2), dp(6), dp(6))
            contentDescription = descripcion
            minimumHeight = cartaAlto + dp(24)
        }
        caja.addView(TextView(this).apply {
            text = titulo; textSize = 11f; setTextColor(Portada.ORO); typeface = Typeface.DEFAULT_BOLD
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        val contenido = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false }
        caja.addView(contenido)
        caja.layoutParams = if (ancho > 0) LinearLayout.LayoutParams(ancho, -2).apply { marginEnd = dp(6) }
        else LinearLayout.LayoutParams(0, -2, 1f)
        return caja to contenido
    }

    private fun mostrar(e: EstadoPartida) {
        val yo = e.yo
        val rv = e.rival
        val gris1 = Color.parseColor("#455A64"); val gris2 = Color.parseColor("#1C262B")
        val esc1 = Color.parseColor("#7B1FA2"); val esc2 = Color.parseColor("#311B92")
        val hue1 = Color.parseColor("#A1887F"); val hue2 = Color.parseColor("#4E342E")
        val rojo1 = Color.parseColor("#B71C1C"); val rojo2 = Color.parseColor("#3E0A0A")

        // ---- Rival ----
        zonasRival.removeAllViews()
        zonasRival.addView(monton("Descarte", rv.descarte.size, gris1, gris2, "Descarte del rival: ${rv.descarte.size} cartas.",
            rv.descarte.lastOrNull()?.carta).apply { setOnClickListener { verDescarte(rv) } })
        zonasRival.addView(monton("Huevos", rv.huevos, hue1, hue2, "Huevos del rival: ${rv.huevos}."))
        zonasRival.addView(monton("Mazo", rv.mazo, rojo1, rojo2, "Mazo del rival: ${rv.mazo} cartas."))
        zonasRival.addView(monton("Escudos", rv.escudos, esc1, esc2,
            "Escudos del rival: ${rv.escudos}. Soltá acá una criatura tuya para atacarlos.").also {
            destino(it, Destino.EscudosRival)
        })
        zonasRival.addView(TextView(this).apply {
            text = "${rv.nombre}\n🂠 ${rv.manoCantidad} en la mano"
            setTextColor(Color.WHITE); textSize = 13f; typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(6), dp(10), dp(6)); background = vidrio(Color.argb(150, 229, 57, 53))
            contentDescription = rv.resumen()
        }, LinearLayout.LayoutParams(0, -2, 1f))

        campoRival.removeAllViews()
        val (criR, criRc) = zona("Crianza", cartaAncho + dp(14), "Zona de crianza del rival")
        rv.crianza?.let { criRc.addView(vistaPila(it, mia = false)) }
            ?: criR.apply { contentDescription = "Zona de crianza del rival: vacía." }
        val (batR, batRc) = zona("Batalla del rival", 0, "Zona de batalla del rival")
        batR.background = vidrio(Color.argb(150, 229, 57, 53))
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
                text = if (activo || v == 0 || v % 5 == 0) "${abs(v)}" else ""
                gravity = Gravity.CENTER; textSize = if (activo) 13f else 10f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (activo) Color.BLACK else Color.WHITE)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, when {
                    activo -> intArrayOf(Color.parseColor("#FFF8E1"), Portada.ORO, Portada.ORO_OSCURO)
                    v > 0 -> intArrayOf(Color.parseColor("#3949AB"), Color.parseColor("#1A237E"))
                    v < 0 -> intArrayOf(Color.parseColor("#C62828"), Color.parseColor("#4A0E0E"))
                    else -> intArrayOf(Color.parseColor("#78909C"), Color.parseColor("#37474F"))
                }).apply { cornerRadius = dp(6).toFloat(); setStroke(dp(1), Color.argb(90, 0, 0, 0)) }
                if (activo) { elevation = dp(6).toFloat(); scaleY = 1.25f }
            }, LinearLayout.LayoutParams(0, -1, if (activo) 1.6f else 1f).apply { marginEnd = dp(1) })
        }

        // ---- Yo ----
        campoMio.removeAllViews()
        val (cri, cric) = zona("Crianza", cartaAncho + dp(14), "Tu zona de crianza")
        yo.crianza?.let { cric.addView(vistaPila(it, mia = true)) }
            ?: cri.apply { contentDescription = "Tu zona de crianza: vacía. Soltá acá un huevo." }
        destino(cri, Destino.Crianza)
        val (bat, batc) = zona("Tu batalla", 0, "Tu zona de batalla")
        bat.background = vidrio(Color.argb(150, 102, 187, 106))
        if (yo.batalla.isEmpty()) bat.contentDescription = "Tu zona de batalla: vacía. Soltá acá una carta de la mano."
        yo.batalla.forEach { batc.addView(vistaPila(it, mia = true)) }
        destino(bat, Destino.Batalla)
        campoMio.addView(cri); campoMio.addView(conScroll(bat))

        zonasMias.removeAllViews()
        zonasMias.addView(monton("Escudos", yo.escudos, esc1, esc2, "Tus escudos: ${yo.escudos}."))
        zonasMias.addView(monton("Mazo", yo.mazo, Color.parseColor("#4A148C"), Color.parseColor("#12005E"), "Tu mazo: ${yo.mazo} cartas."))
        zonasMias.addView(monton("Huevos", yo.huevos, hue1, hue2, "Tus huevos: ${yo.huevos}.").also {
            fuente(it, Origen.Huevo, "Huevo")
        })
        zonasMias.addView(monton("Descarte", yo.descarte.size, gris1, gris2, "Tu descarte: ${yo.descarte.size} cartas.",
            yo.descarte.lastOrNull()?.carta).also {
            destino(it, Destino.Descarte)
            it.setOnClickListener { verDescarte(yo) }
        })

        mano.removeAllViews()
        if (yo.mano.isEmpty()) mano.addView(TextView(this).apply { text = "Sin cartas en la mano."; setTextColor(Color.WHITE) })
        for (c in yo.mano) {
            val v = vistaCarta(c.carta, "En tu mano: " + c.carta.descripcion())
            fuente(v, Origen.DeMano(c), c.carta.nombre)
            mano.addView(v)
        }

        pasar.isEnabled = e.miTurno
        pasar.alpha = if (e.miTurno) 1f else 0.55f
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
        isFillViewport = true; isHorizontalScrollBarEnabled = false
    }

    private fun vistaPila(p: Pila, mia: Boolean): View {
        val extra = if (p.cartas.size > 1) "+${p.cartas.size - 1}" else null
        val v = vistaCarta(p.arriba.carta, (if (mia) "Tuya: " else "Del rival: ") + p.descripcion(), extra)
        if (p.girada) {
            // Girada: la carta acostada ocupa más ancho, se le deja lugar a los costados.
            v.rotation = 90f; v.alpha = 0.85f
            val sobra = (cartaAlto - cartaAncho) / 2
            (v.layoutParams as LinearLayout.LayoutParams).setMargins(sobra, 0, sobra + dp(6), 0)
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

    /** Sombra al arrastrar: la carta un poco más grande, agarrada del medio. */
    private class SombraGrande(v: View) : View.DragShadowBuilder(v) {
        private val k = 1.2f
        override fun onProvideShadowMetrics(size: Point, touch: Point) {
            size.set((view.width * k).toInt(), (view.height * k).toInt())
            touch.set(size.x / 2, size.y / 2)
        }
        override fun onDrawShadow(c: Canvas) { c.scale(k, k); view.draw(c) }
    }

    private fun empezarArrastre(v: View, o: Origen, nombre: String): Boolean {
        if (estado?.miTurno != true) { aviso.text = "Esperá tu turno para mover cartas."; return false }
        if (opciones(o).none { it.first != "Ver la carta" && it.first != "Ver la pila" && it.first != "Girar" && it.first != "Enderezar" }) {
            aviso.text = "Esa carta no se puede mover ahora."; return false
        }
        v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        val ok = v.startDragAndDrop(ClipData.newPlainText("carta", nombre), SombraGrande(v), o, 0)
        if (ok) { v.alpha = 0.35f; arrastrada = v }
        return ok
    }

    private var arrastrada: View? = null

    private fun terminarArrastre() {
        arrastrada?.alpha = 1f; arrastrada = null
        pista.visibility = View.GONE
        if (iluminados.isEmpty()) latido.cancel()
    }

    /**
     * Hace que la vista se pueda arrastrar (deslizando hacia arriba o abajo, o manteniéndola apretada),
     * tocar (menú) y usar con acciones de TalkBack.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun fuente(v: View, o: Origen, nombre: String) {
        val umbral = ViewConfiguration.get(this).scaledTouchSlop
        var x0 = 0f; var y0 = 0f; var listo = false
        val mantener = Runnable { if (!listo) listo = empezarArrastre(v, o, nombre) }
        v.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x0 = ev.rawX; y0 = ev.rawY; listo = false
                    v.animate().scaleX(1.06f).scaleY(1.06f).setDuration(80).start()
                    handler.postDelayed(mantener, ViewConfiguration.getLongPressTimeout().toLong())
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = abs(ev.rawX - x0); val dy = abs(ev.rawY - y0)
                    if (!listo && dy > umbral && dy > dx) {
                        handler.removeCallbacks(mantener)
                        listo = empezarArrastre(v, o, nombre)
                    } else if (!listo && dx > umbral) {
                        handler.removeCallbacks(mantener) // de costado: que la fila se desplace
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(mantener)
                    v.animate().scaleX(1f).scaleY(1f).setDuration(80).start()
                    if (!listo && abs(ev.rawX - x0) < umbral && abs(ev.rawY - y0) < umbral) v.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(mantener)
                    v.animate().scaleX(1f).scaleY(1f).setDuration(80).start()
                    true
                }
                else -> false
            }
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
        val radio = dp(12).toFloat()
        val listo = GradientDrawable().apply { cornerRadius = radio; setStroke(dp(3), Portada.ORO); setColor(Color.argb(40, 255, 213, 79)) }
        val encima = GradientDrawable().apply { cornerRadius = radio; setStroke(dp(4), Color.parseColor("#69F0AE")); setColor(Color.argb(90, 105, 240, 174)) }
        v.setOnDragListener { _, ev ->
            val o = ev.localState as? Origen ?: return@setOnDragListener false
            when (ev.action) {
                DragEvent.ACTION_DRAG_STARTED -> sePuede(o, d).also {
                    if (it) { v.foreground = listo; iluminados += listo; if (!latido.isStarted) latido.start() }
                }
                DragEvent.ACTION_DRAG_ENTERED -> {
                    v.foreground = encima
                    pista.text = "Soltá para: " + etiqueta(o, d); pista.visibility = View.VISIBLE
                    true
                }
                DragEvent.ACTION_DRAG_EXITED -> { v.foreground = listo; pista.visibility = View.GONE; true }
                DragEvent.ACTION_DROP -> { soltar(o, d); true }
                DragEvent.ACTION_DRAG_ENDED -> {
                    v.foreground = null; iluminados -= listo
                    terminarArrastre()
                    true
                }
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
