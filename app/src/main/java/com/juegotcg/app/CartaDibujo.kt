package com.juegotcg.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View

/**
 * Dibuja una carta completa (sirve en chico para el álbum y en grande para el visor).
 * Distribución: costo para jugar (círculo arriba a la izquierda), nivel (arriba a la derecha),
 * ilustración, costo de evolución (pestaña a la izquierda), poder (abajo a la derecha de la ilustración),
 * franja con el nombre y el tipo, y recuadro con el efecto.
 */
class CartaDibujo(context: Context) : View(context) {
    var carta: Carta? = null
        set(v) { field = v; contentDescription = v?.descripcion(); invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(anchoSpec: Int, altoSpec: Int) {
        val w = MeasureSpec.getSize(anchoSpec)
        setMeasuredDimension(w, w * 88 / 63)
    }

    companion object {
        fun colorBase(c: Carta) = when (c.color) {
            "rojo" -> Color.parseColor("#C62828")
            "azul" -> Color.parseColor("#1565C0")
            "verde" -> Color.parseColor("#2E7D32")
            "amarillo" -> Color.parseColor("#F9A825")
            else -> Color.parseColor("#546E7A")
        }

        fun aclarar(c: Int, f: Float): Int = Color.rgb(
            (Color.red(c) + (255 - Color.red(c)) * f).toInt(),
            (Color.green(c) + (255 - Color.green(c)) * f).toInt(),
            (Color.blue(c) + (255 - Color.blue(c)) * f).toInt())

        fun oscurecer(c: Int, f: Float): Int = Color.rgb(
            (Color.red(c) * (1 - f)).toInt(), (Color.green(c) * (1 - f)).toInt(), (Color.blue(c) * (1 - f)).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val c = carta ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        val base = colorBase(c)
        val r = w * 0.05f

        // Marco
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, w, h, aclarar(base, 0.15f), oscurecer(base, 0.35f), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(RectF(0f, 0f, w, h), r, r, p)
        p.shader = null

        // Ilustración
        val arte = RectF(w * 0.06f, h * 0.06f, w * 0.94f, h * 0.62f)
        p.shader = LinearGradient(0f, arte.top, 0f, arte.bottom, aclarar(base, 0.55f), oscurecer(base, 0.1f), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(arte, r * 0.6f, r * 0.6f, p)
        p.shader = null
        emblema(canvas, c, arte.centerX(), arte.centerY() + h * 0.02f, w * 0.24f)

        // Costo para jugar
        if (c.tipo != Carta.Tipo.HUEVO) {
            val cx = w * 0.17f; val cy = h * 0.115f; val rad = w * 0.12f
            p.color = Color.WHITE; canvas.drawCircle(cx, cy, rad, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.018f; p.color = oscurecer(base, 0.2f)
            canvas.drawCircle(cx, cy, rad, p); p.style = Paint.Style.FILL
            texto(canvas, "${c.coste}", cx, cy, w * 0.13f, Color.BLACK, negrita = true)
            texto(canvas, "COSTO", cx, cy + rad + w * 0.035f, w * 0.045f, Color.WHITE, negrita = true)
        }

        // Nivel
        if (c.nivel > 0) {
            val caja = RectF(w * 0.68f, h * 0.075f, w * 0.91f, h * 0.15f)
            p.color = Color.parseColor("#DD000000"); canvas.drawRoundRect(caja, r * 0.5f, r * 0.5f, p)
            texto(canvas, "Nv.${c.nivel}", caja.centerX(), caja.centerY(), w * 0.075f, Color.WHITE, negrita = true)
        }

        // Costo de evolución
        if (c.costeEvolucion > 0) {
            val caja = RectF(w * 0.04f, h * 0.44f, w * 0.38f, h * 0.535f)
            p.color = Color.parseColor("#EE1B1F2A"); canvas.drawRoundRect(caja, r * 0.5f, r * 0.5f, p)
            p.color = aclarar(base, 0.2f); canvas.drawCircle(caja.left + w * 0.06f, caja.centerY(), w * 0.035f, p)
            texto(canvas, "Nv.${c.nivel - 1}", caja.left + w * 0.17f, caja.centerY(), w * 0.05f, Color.WHITE)
            texto(canvas, "${c.costeEvolucion}", caja.right - w * 0.05f, caja.centerY(), w * 0.075f, Color.parseColor("#FFC107"), negrita = true)
            texto(canvas, "EVOLUCIÓN", caja.centerX(), caja.top - w * 0.025f, w * 0.04f, Color.WHITE, negrita = true)
        }

        // Poder
        if (c.poder > 0) {
            texto(canvas, "${c.poder}", w * 0.75f, h * 0.555f, w * 0.1f, Color.WHITE, negrita = true, sombra = true)
            texto(canvas, "PODER", w * 0.75f, h * 0.495f, w * 0.042f, Color.WHITE, negrita = true, sombra = true)
        }

        // Franja del nombre
        val franja = RectF(w * 0.04f, h * 0.635f, w * 0.96f, h * 0.715f)
        p.color = Color.parseColor("#E6101318"); canvas.drawRoundRect(franja, r * 0.4f, r * 0.4f, p)
        tp.textSize = w * 0.075f; tp.typeface = Typeface.DEFAULT_BOLD; tp.color = Color.WHITE; tp.textAlign = Paint.Align.LEFT
        val nombre = android.text.TextUtils.ellipsize(c.nombre, tp, w * 0.6f, android.text.TextUtils.TruncateAt.END).toString()
        canvas.drawText(nombre, franja.left + w * 0.04f, franja.centerY() + tp.textSize * 0.35f, tp)
        tp.textSize = w * 0.045f; tp.typeface = Typeface.DEFAULT; tp.textAlign = Paint.Align.RIGHT; tp.color = aclarar(base, 0.6f)
        canvas.drawText(c.tipo.nombre.uppercase(), franja.right - w * 0.03f, franja.centerY() + tp.textSize * 0.35f, tp)

        // Recuadro del efecto
        val caja = RectF(w * 0.06f, h * 0.735f, w * 0.94f, h * 0.955f)
        p.color = Color.parseColor("#F2FAF7F0"); canvas.drawRoundRect(caja, r * 0.5f, r * 0.5f, p)
        val efecto = c.texto.ifEmpty {
            when (c.tipo) {
                Carta.Tipo.HUEVO -> "Se incuba en la zona de crianza. Evoluciona a una criatura de nivel 3 de su color."
                else -> "Sin efecto."
            }
        }
        tp.textSize = w * 0.05f; tp.color = Color.parseColor("#212121"); tp.textAlign = Paint.Align.LEFT; tp.typeface = Typeface.DEFAULT
        val anchoTexto = (caja.width() - w * 0.08f).toInt().coerceAtLeast(1)
        val capa = StaticLayout.Builder.obtain(efecto, 0, efecto.length, tp, anchoTexto)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(5)
            .setEllipsize(android.text.TextUtils.TruncateAt.END).build()
        canvas.save(); canvas.translate(caja.left + w * 0.04f, caja.top + w * 0.03f); capa.draw(canvas); canvas.restore()
    }

    private fun texto(cv: Canvas, s: String, x: Float, y: Float, tam: Float, color: Int, negrita: Boolean = false, sombra: Boolean = false) {
        tp.textSize = tam; tp.color = color; tp.textAlign = Paint.Align.CENTER
        tp.typeface = if (negrita) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        if (sombra) tp.setShadowLayer(tam * 0.15f, 0f, tam * 0.06f, Color.BLACK) else tp.clearShadowLayer()
        cv.drawText(s, x, y + tam * 0.35f, tp)
        tp.clearShadowLayer()
    }

    /** Ilustración provisoria: un símbolo según el color y el tipo. */
    private fun emblema(cv: Canvas, c: Carta, x: Float, y: Float, t: Float) {
        p.style = Paint.Style.FILL
        p.color = Color.parseColor("#CCFFFFFF")
        val path = Path()
        when {
            c.tipo == Carta.Tipo.HUEVO -> {
                cv.drawOval(RectF(x - t * 0.7f, y - t, x + t * 0.7f, y + t * 0.85f), p)
                p.color = oscurecer(colorBase(c), 0.1f)
                cv.drawCircle(x - t * 0.25f, y - t * 0.3f, t * 0.16f, p)
                cv.drawCircle(x + t * 0.3f, y + t * 0.1f, t * 0.2f, p)
                cv.drawCircle(x - t * 0.1f, y + t * 0.45f, t * 0.12f, p)
                return
            }
            c.tipo == Carta.Tipo.OPCION -> {          // estrella
                for (i in 0 until 10) {
                    val ang = Math.toRadians((i * 36 - 90).toDouble())
                    val rr = if (i % 2 == 0) t else t * 0.45f
                    val px = x + (rr * Math.cos(ang)).toFloat(); val py = y + (rr * Math.sin(ang)).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
            }
            c.tipo == Carta.Tipo.APOYO -> {           // figura de persona
                cv.drawCircle(x, y - t * 0.55f, t * 0.32f, p)
                cv.drawRoundRect(RectF(x - t * 0.55f, y - t * 0.15f, x + t * 0.55f, y + t * 0.9f), t * 0.4f, t * 0.4f, p)
                return
            }
            c.color == "azul" -> {                    // gota
                path.moveTo(x, y - t)
                path.cubicTo(x + t * 0.2f, y - t * 0.4f, x + t * 0.75f, y, x + t * 0.75f, y + t * 0.35f)
                path.cubicTo(x + t * 0.75f, y + t * 0.85f, x - t * 0.75f, y + t * 0.85f, x - t * 0.75f, y + t * 0.35f)
                path.cubicTo(x - t * 0.75f, y, x - t * 0.2f, y - t * 0.4f, x, y - t)
            }
            else -> {                                 // llama
                path.moveTo(x, y - t)
                path.cubicTo(x + t * 0.9f, y - t * 0.2f, x + t * 0.8f, y + t * 0.9f, x, y + t * 0.9f)
                path.cubicTo(x - t * 0.8f, y + t * 0.9f, x - t * 0.9f, y + t * 0.1f, x - t * 0.35f, y - t * 0.3f)
                path.cubicTo(x - t * 0.3f, y + t * 0.1f, x - t * 0.05f, y + t * 0.2f, x, y - t)
            }
        }
        path.close()
        cv.drawPath(path, p)
        // el nivel agranda el símbolo con anillos
        if (c.nivel >= 4) {
            p.style = Paint.Style.STROKE; p.strokeWidth = t * 0.06f; p.color = Color.parseColor("#88FFFFFF")
            for (k in 0 until c.nivel - 3) cv.drawCircle(x, y, t * (1.15f + k * 0.17f), p)
            p.style = Paint.Style.FILL
        }
    }
}
