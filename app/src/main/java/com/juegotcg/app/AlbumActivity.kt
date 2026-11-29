package com.juegotcg.app

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Orden del álbum y filtros, compartidos con el visor de cartas. */
object Album {
    enum class Filtro(val nombre: String, val pasa: (Carta) -> Boolean) {
        TODAS("Todas", { true }),
        ROJO("Rojas", { it.color == "rojo" }),
        AZUL("Azules", { it.color == "azul" }),
        HUEVOS("Huevos", { it.tipo == Carta.Tipo.HUEVO }),
        CRIATURAS("Criaturas", { it.tipo == Carta.Tipo.CRIATURA }),
        OTRAS("Opciones y apoyo", { it.tipo == Carta.Tipo.OPCION || it.tipo == Carta.Tipo.APOYO }),
    }

    fun ordenadas(f: Filtro): List<Carta> = Catalogo.cartas.values.filter(f.pasa)
        .sortedWith(compareBy({ it.color }, { it.tipo.ordinal }, { it.nivel }, { it.coste }, { it.nombre }))

    fun copias(c: Carta): Int = Catalogo.mazo.count { it == c.id } + Catalogo.huevos.count { it == c.id }

    fun nombreColor(c: Carta) = when (c.color) { "rojo" -> "roja"; "azul" -> "azul"; else -> c.color }
}

/** Álbum de cartas: páginas de 9 (como una carpeta de colección), con filtros. */
class AlbumActivity : AppCompatActivity() {
    private val porPagina = 9
    private var filtro = Album.Filtro.TODAS
    private var pagina = 0
    private lateinit var grilla: LinearLayout
    private lateinit var paginaTexto: TextView
    private lateinit var anterior: View
    private lateinit var siguiente: View
    private lateinit var gestos: GestureDetector

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = pantalla()
        (p.parent as View).setBackgroundColor(Color.parseColor("#2B2118"))
        p.titulo("Álbum de cartas", grande = true).setTextColor(Color.parseColor("#FFE0B2"))
        val resumen = p.texto().apply { setTextColor(Color.parseColor("#FFE0B2")) }

        val chips = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        for (f in Album.Filtro.entries) {
            chips.addView(Chip(this).apply {
                text = f.nombre; isCheckable = true; isChecked = f == filtro; id = View.generateViewId()
                setOnCheckedChangeListener { _, marcado -> if (marcado) { filtro = f; pagina = 0; dibujar(anunciar = true) } }
            })
        }
        p.addView(chips)

        paginaTexto = p.texto(aviso = true).apply { setTextColor(Color.WHITE); gravity = Gravity.CENTER }
        grilla = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 24f; setColor(Color.parseColor("#3E2F22")); setStroke(4, Color.parseColor("#6D4C41"))
            }
            setPadding(12, 12, 12, 12)
        }
        p.addView(grilla)

        val botones = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        p.addView(botones)
        val ant = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val sig = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        botones.addView(ant, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 8 })
        botones.addView(sig, LinearLayout.LayoutParams(0, -2, 1f))
        anterior = ant.boton("Página anterior", Colores.GRIS) { cambiar(-1) }
        siguiente = sig.boton("Página siguiente", Colores.PRINCIPAL) { cambiar(1) }

        gestos = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (e1 == null || abs(vx) < abs(vy) * 1.5f || abs(e2.x - e1.x) < 120) return false
                cambiar(if (vx < 0) 1 else -1); return true
            }
        })

        lifecycleScope.launch {
            if (Catalogo.cartas.isEmpty()) runCatching { Api.cargarCatalogo(Sesion(this@AlbumActivity)) }
            resumen.text = "${Catalogo.cartas.size} cartas distintas. Tu mazo tiene ${Catalogo.mazo.size} cartas " +
                "y ${Catalogo.huevos.size} huevos. Tocá una carta para verla en grande con su explicación. " +
                "Deslizá a los costados para pasar de página."
            dibujar(anunciar = false)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::gestos.isInitialized && gestos.onTouchEvent(ev)) return true
        return super.dispatchTouchEvent(ev)
    }

    private fun paginas(): Int = maxOf(1, (Album.ordenadas(filtro).size + porPagina - 1) / porPagina)

    private fun cambiar(d: Int) {
        val n = (pagina + d).coerceIn(0, paginas() - 1)
        if (n != pagina) { pagina = n; dibujar(anunciar = true) }
    }

    private fun dibujar(anunciar: Boolean) {
        val lista = Album.ordenadas(filtro)
        val total = paginas()
        val estas = lista.drop(pagina * porPagina).take(porPagina)
        paginaTexto.text = "${filtro.nombre}: página ${pagina + 1} de $total" +
            if (anunciar) ". " + estas.joinToString(", ") { it.nombre } + "." else ""
        anterior.isEnabled = pagina > 0
        siguiente.isEnabled = pagina < total - 1

        grilla.removeAllViews()
        for (fila in 0 until 3) {
            val f = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            grilla.addView(f)
            for (col in 0 until 3) {
                val c = estas.getOrNull(fila * 3 + col)
                f.addView(funda(c), LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(6, 6, 6, 6) })
            }
        }
    }

    /** Una "funda" del álbum: la carta y cuántas copias tenés. */
    private fun funda(c: Carta?): View {
        val caja = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(6, 6, 6, 6)
            background = GradientDrawable().apply { cornerRadius = 14f; setColor(Color.parseColor("#4E3B2C")) }
        }
        if (c == null) {
            caja.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            caja.addView(View(this), LinearLayout.LayoutParams(-1, 1))
            return caja
        }
        caja.addView(CartaDibujo(this).apply { carta = c; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO })
        val n = Album.copias(c)
        caja.addView(TextView(this).apply {
            text = if (n > 0) "× $n" else "No la tenés"
            setTextColor(Color.parseColor("#FFE0B2")); textSize = 12f; gravity = Gravity.CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        caja.contentDescription = c.descripcion() + if (n > 0) " Tenés $n." else " No la tenés."
        caja.isClickable = true; caja.isFocusable = true
        caja.setOnClickListener {
            startActivity(Intent(this, CartaActivity::class.java)
                .putExtra("carta", c.id).putExtra("filtro", filtro.name))
        }
        return caja
    }
}
