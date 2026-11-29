package com.juegotcg.app

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.button.MaterialButton
import kotlin.math.sin
import kotlin.random.Random

/**
 * La portada del juego: fondo de «mesa mágica», logo dorado, abanico de cartas y botones llamativos.
 * Todo lo decorativo queda oculto para TalkBack; los botones y textos se leen igual que siempre.
 */
object Portada {
    val ORO = Color.parseColor("#FFD54F")
    val ORO_OSCURO = Color.parseColor("#FF8F00")
    val FUEGO = intArrayOf(Color.parseColor("#FF6D00"), Color.parseColor("#D50000"))
    val BOSQUE = intArrayOf(Color.parseColor("#43A047"), Color.parseColor("#1B5E20"))
    val MAR = intArrayOf(Color.parseColor("#29B6F6"), Color.parseColor("#1A237E"))
    val MAGIA = intArrayOf(Color.parseColor("#B388FF"), Color.parseColor("#6200EA"))
    val SOMBRA = intArrayOf(Color.parseColor("#455A64"), Color.parseColor("#263238"))
}

/** Pantalla con el fondo de la portada y desplazamiento vertical. Devuelve la columna donde van las cosas. */
fun Activity.pantallaPortada(): LinearLayout {
    val columna = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(12), dp(20), dp(24))
    }
    val scroll = ScrollView(this).apply {
        addView(columna); isFillViewport = true
        background = FondoMagico()
    }
    ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, ins ->
        val b = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
        v.updatePadding(top = b.top, bottom = b.bottom, left = b.left, right = b.right)
        ins
    }
    setContentView(scroll)
    window.statusBarColor = Color.TRANSPARENT
    return columna
}

/** Fondo: degradé de noche, dos resplandores (violeta y dorado) y puntitos de luz. */
class FondoMagico : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val estrellas = List(70) { Triple(Random.nextFloat(), Random.nextFloat(), Random.nextFloat()) }

    override fun draw(c: Canvas) {
        val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
        p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(Color.parseColor("#1A0B2E"), Color.parseColor("#0D0221"), Color.parseColor("#05010D")), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.5f, h * 0.22f, w * 0.75f, Color.argb(120, 124, 77, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.85f, h * 0.85f, w * 0.7f, Color.argb(70, 255, 171, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        for ((x, y, t) in estrellas) {
            p.color = Color.argb((60 + 150 * t).toInt(), 255, 240, 200)
            c.drawCircle(x * w, y * h, 1.2f + 2.2f * t, p)
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}

/** Logo: nombre del juego en letras doradas con brillo, y una frase debajo. Para TalkBack es un título. */
fun LinearLayout.logo(nombre: String, frase: String) {
    val t = object : TextView(context) {
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
                intArrayOf(Color.parseColor("#FFF8E1"), Portada.ORO, Portada.ORO_OSCURO), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        }
    }.apply {
        text = nombre.uppercase()
        gravity = Gravity.CENTER
        letterSpacing = 0.12f
        typeface = Typeface.create("serif", Typeface.BOLD)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 46f)
        setShadowLayer(24f, 0f, 0f, Color.argb(200, 255, 160, 0))
        contentDescription = nombre
        ViewCompat.setAccessibilityHeading(this, true)
    }
    addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
    addView(TextView(context).apply {
        text = frase
        gravity = Gravity.CENTER
        letterSpacing = 0.2f
        setTextColor(Color.parseColor("#D1C4E9"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
    })
}

private fun View.dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

/**
 * Abanico de cartas que se mece despacio. Usa cartas de verdad del catálogo;
 * si todavía no se cargó, muestra dorsos. Es solo decorativo.
 */
class AbanicoCartas(context: Context) : FrameLayout(context) {
    private val animador = ValueAnimator.ofFloat(0f, (2 * Math.PI).toFloat()).apply {
        duration = 6000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { mecer(it.animatedValue as Float) }
    }
    private val vistas = ArrayList<View>()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        clipChildren = false
        mostrar(emptyList())
    }

    /** Pone hasta 5 cartas en abanico (sin cartas: dorsos). */
    fun mostrar(cartas: List<Carta>) {
        removeAllViews(); vistas.clear()
        val n = if (cartas.isEmpty()) 5 else cartas.size.coerceAtMost(5)
        val ancho = dp(96)
        for (i in 0 until n) {
            val v: View = if (cartas.isEmpty()) DorsoCarta(context) else CartaDibujo(context).apply { carta = cartas[i] }
            v.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            v.elevation = dp(6).toFloat() + i
            addView(v, LayoutParams(ancho, ancho * 88 / 63, Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM))
            vistas += v
        }
        mecer(0f)
    }

    private fun mecer(t: Float) {
        val n = vistas.size
        vistas.forEachIndexed { i, v ->
            val k = i - (n - 1) / 2f
            v.pivotX = v.layoutParams.width / 2f
            v.pivotY = v.layoutParams.height * 1.6f
            v.rotation = k * 13f + sin(t + i * 0.7f) * 1.5f
            v.translationY = -sin(t + i * 0.9f) * dp(4) + kotlin.math.abs(k) * dp(6)
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        super.onMeasure(w, MeasureSpec.makeMeasureSpec(dp(190), MeasureSpec.EXACTLY))
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); animador.start() }
    override fun onDetachedFromWindow() { animador.cancel(); super.onDetachedFromWindow() }

}

/** Dorso de carta: degradé (violeta de fábrica) con borde dorado y un emblema. */
class DorsoCarta(context: Context, private val arriba: Int = Color.parseColor("#4A148C"), private val abajo: Int = Color.parseColor("#12005E")) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val r = w * 0.08f
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, w, h, arriba, abajo, Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(0f, 0f, w, h), r, r, p)
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.04f; p.color = Portada.ORO
        c.drawRoundRect(RectF(w * 0.06f, w * 0.06f, w - w * 0.06f, h - w * 0.06f), r * 0.7f, r * 0.7f, p)
        p.strokeWidth = w * 0.025f
        c.drawCircle(w / 2, h / 2, w * 0.24f, p)
        c.drawCircle(w / 2, h / 2, w * 0.14f, p)
        p.style = Paint.Style.FILL
        c.drawCircle(w / 2, h / 2, w * 0.05f, p)
    }
}

/** Botón grande con degradé de colores y brillo. */
fun LinearLayout.botonEpico(texto: String, colores: IntArray, alTocar: () -> Unit): MaterialButton =
    MaterialButton(context).apply {
        text = texto
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        setShadowLayer(6f, 0f, 2f, Color.argb(160, 0, 0, 0))
        minHeight = dp(68)
        backgroundTintList = null
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colores).apply {
            cornerRadius = dp(20).toFloat()
            setStroke(dp(2), Color.argb(150, 255, 236, 179))
        }
        rippleColor = ColorStateList.valueOf(Color.argb(80, 255, 255, 255))
        elevation = dp(6).toFloat()
        setOnClickListener { alTocar() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(10) }
        this@botonEpico.addView(this)
    }

/** Botón discreto (contorno dorado), para opciones y cerrar sesión. */
fun LinearLayout.botonSuave(texto: String, alTocar: () -> Unit): MaterialButton =
    MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
        text = texto
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        setTextColor(Portada.ORO)
        strokeColor = ColorStateList.valueOf(Color.argb(160, 255, 213, 79))
        cornerRadius = dp(20)
        minHeight = dp(58)
        setOnClickListener { alTocar() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(8) }
        this@botonSuave.addView(this)
    }

/** Texto claro sobre el fondo oscuro. */
fun LinearLayout.textoClaro(texto: String = "", aviso: Boolean = false, centrado: Boolean = false): TextView = TextView(context).apply {
    text = texto
    setTextColor(Color.parseColor("#EDE7F6"))
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
    setPadding(0, dp(4), 0, dp(4))
    if (centrado) gravity = Gravity.CENTER
    if (aviso) accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    this@textoClaro.addView(this)
}

/** Panel translúcido (como vidrio) para agrupar campos o datos. */
fun LinearLayout.panel(): LinearLayout = LinearLayout(context).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(16), dp(12), dp(16), dp(16))
    background = GradientDrawable().apply {
        cornerRadius = dp(22).toFloat()
        setColor(Color.argb(150, 30, 16, 60))
        setStroke(dp(1), Color.argb(120, 179, 136, 255))
    }
    this@panel.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })
}
