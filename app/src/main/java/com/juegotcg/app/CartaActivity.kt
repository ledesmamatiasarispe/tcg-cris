package com.juegotcg.app

import android.graphics.Color
import android.os.Bundle
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.abs

/** Visor de una carta: la carta en grande y la explicación de cada parte. */
class CartaActivity : AppCompatActivity() {
    private lateinit var lista: List<Carta>
    private var indice = 0
    private lateinit var p: LinearLayout
    private lateinit var gestos: GestureDetector

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filtro = runCatching { Album.Filtro.valueOf(intent.getStringExtra("filtro") ?: "") }.getOrDefault(Album.Filtro.TODAS)
        lista = Album.ordenadas(filtro).ifEmpty { Album.ordenadas(Album.Filtro.TODAS) }
        indice = lista.indexOfFirst { it.id == intent.getStringExtra("carta") }.coerceAtLeast(0)
        p = pantalla()
        gestos = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (e1 == null || abs(vx) < abs(vy) * 1.5f || abs(e2.x - e1.x) < 120) return false
                ir(if (vx < 0) 1 else -1); return true
            }
        })
        mostrar()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::gestos.isInitialized && gestos.onTouchEvent(ev)) return true
        return super.dispatchTouchEvent(ev)
    }

    private fun ir(d: Int) {
        if (lista.isEmpty()) return
        indice = (indice + d + lista.size) % lista.size
        mostrar()
        (p.parent as? ScrollView)?.scrollTo(0, 0)
    }

    private fun mostrar() {
        p.removeAllViews()
        val c = lista.getOrNull(indice) ?: run { p.texto("No se pudieron cargar las cartas."); return }
        val base = CartaDibujo.colorBase(c)
        (p.parent as View).setBackgroundColor(CartaDibujo.oscurecer(base, 0.75f))

        p.titulo(c.nombre, grande = true).apply {
            setTextColor(Color.WHITE)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        p.texto("Carta ${indice + 1} de ${lista.size}. Deslizá a los costados para ver otra.").setTextColor(Color.LTGRAY)

        val ancho = (resources.displayMetrics.widthPixels * 0.78f).toInt()
        p.addView(CartaDibujo(this).apply { carta = c }, LinearLayout.LayoutParams(ancho, -2).apply {
            gravity = android.view.Gravity.CENTER_HORIZONTAL; topMargin = dp(8); bottomMargin = dp(8)
        })

        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        p.addView(nav)
        val a = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val s = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        nav.addView(a, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        nav.addView(s, LinearLayout.LayoutParams(0, -2, 1f))
        a.boton("Carta anterior", Colores.GRIS) { ir(-1) }
        s.boton("Carta siguiente", Colores.PRINCIPAL) { ir(1) }

        seccion("Qué es")
        parrafo(queEs(c))

        seccion("Las partes de la carta")
        for (t in partes(c)) parrafo(t)

        val desde = Catalogo.cartas.values.filter { c.puedeEvolucionarSobre(it) }.sortedBy { it.nivel }
        val hacia = Catalogo.cartas.values.filter { it.puedeEvolucionarSobre(c) }.sortedBy { it.nombre }
        if (desde.isNotEmpty() || hacia.isNotEmpty()) {
            seccion("Línea evolutiva")
            if (desde.isNotEmpty()) {
                parrafo("Evoluciona desde:")
                desde.forEach { o -> p.boton("${o.nombre}, nivel ${o.nivel}", CartaDibujo.colorBase(o)) { abrir(o) } }
            }
            if (hacia.isNotEmpty()) {
                parrafo("Puede evolucionar a:")
                hacia.forEach { o -> p.boton("${o.nombre}, nivel ${o.nivel}, paga ${o.costeEvolucion}", CartaDibujo.colorBase(o)) { abrir(o) } }
            }
        }

        seccion("En tu colección")
        val n = Album.copias(c)
        parrafo(if (n > 0) "Tenés $n ${if (n == 1) "copia" else "copias"} en tu mazo." else "Todavía no la tenés en tu mazo.")
    }

    private fun abrir(o: Carta) {
        val i = lista.indexOfFirst { it.id == o.id }
        if (i < 0) { lista = Album.ordenadas(Album.Filtro.TODAS); indice = lista.indexOfFirst { it.id == o.id }.coerceAtLeast(0) }
        else indice = i
        mostrar()
        (p.parent as? ScrollView)?.scrollTo(0, 0)
    }

    private fun seccion(t: String) = p.titulo(t).setTextColor(Color.parseColor("#FFE082"))
    private fun parrafo(t: String) = p.texto(t).setTextColor(Color.WHITE)

    private fun queEs(c: Carta): String {
        val color = Album.nombreColor(c)
        return when (c.tipo) {
            Carta.Tipo.HUEVO -> "Un huevo $color. Va en el mazo de huevos, separado del mazo principal. " +
                "En tu turno podés incubarlo en la zona de crianza, sin pagar memoria. Ahí lo hacés crecer evolucionándolo; " +
                "cuando llega al nivel 3 o más, lo podés pasar a la zona de batalla."
            Carta.Tipo.CRIATURA -> "Una criatura $color de nivel ${c.nivel}. Se juega a la zona de batalla pagando su costo, " +
                "o se pone encima de otra criatura para evolucionarla, que suele salir más barato."
            Carta.Tipo.OPCION -> "Una opción $color. Se paga, se aplica su efecto una vez y va al descarte."
            Carta.Tipo.APOYO -> "Un apoyo $color. Queda en la zona de batalla y su efecto sigue mientras esté ahí. No ataca."
        }
    }

    private fun partes(c: Carta): List<String> = buildList {
        if (c.tipo != Carta.Tipo.HUEVO) add("Costo, el círculo de arriba a la izquierda: ${c.coste}. Es la memoria que gastás " +
            "para jugarla desde la mano. Si con eso la memoria pasa al lado del rival, se termina tu turno.")
        if (c.nivel > 0) add("Nivel, arriba a la derecha: ${c.nivel}. Las criaturas crecen de un nivel al siguiente, " +
            "del 2, que son los huevos, hasta el 6.")
        if (c.costeEvolucion > 0) add("Evolución, la pestaña de la izquierda: ${c.costeEvolucion}. " +
            "Podés ponerla encima de una carta ${Album.nombreColor(c)} de nivel ${c.nivel - 1} pagando ${c.costeEvolucion} " +
            "en vez de ${c.coste}. Al evolucionar robás una carta, y la pila conserva todo lo que tiene debajo.")
        if (c.poder > 0) add("Poder, sobre la ilustración a la derecha: ${c.poder}. En un combate gana la criatura con más poder. " +
            "Por ahora el combate se resuelve a mano.")
        add("Color: ${c.color}. Solo se evoluciona sobre cartas del mismo color.")
        add("Nombre y tipo, en la franja oscura: ${c.nombre}, ${c.tipo.nombre.lowercase()}.")
        add("Efecto, el recuadro de abajo: " + c.texto.ifEmpty {
            if (c.tipo == Carta.Tipo.HUEVO) "no tiene; sirve como base para evolucionar." else "no tiene efecto especial."
        })
    }
}
