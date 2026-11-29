package com.juegotcg.app

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.text.InputType
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/** Pequeñas ayudas para armar pantallas desde código, grandes y fáciles de usar con TalkBack. */

fun Activity.dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

/** Pantalla con desplazamiento vertical; respeta las barras del sistema. */
fun Activity.pantalla(): LinearLayout {
    val columna = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
    }
    val scroll = ScrollView(this).apply { addView(columna); isFillViewport = true }
    ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, ins ->
        val b = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
        v.updatePadding(top = b.top, bottom = b.bottom, left = b.left, right = b.right)
        ins
    }
    setContentView(scroll)
    return columna
}

fun LinearLayout.titulo(texto: String, grande: Boolean = false): TextView = TextView(context).apply {
    text = texto
    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (grande) 26f else 20f)
    setTypeface(typeface, android.graphics.Typeface.BOLD)
    setPadding(0, (context.resources.displayMetrics.density * 16).toInt(), 0, (context.resources.displayMetrics.density * 6).toInt())
    ViewCompat.setAccessibilityHeading(this, true)
    this@titulo.addView(this)
}

fun LinearLayout.texto(texto: String = "", aviso: Boolean = false): TextView = TextView(context).apply {
    text = texto
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
    setPadding(0, 4, 0, 4)
    // Región "viva": TalkBack lee solo cada cambio de texto.
    if (aviso) accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    this@texto.addView(this)
}

fun LinearLayout.boton(texto: String, color: Int? = null, alTocar: () -> Unit): MaterialButton =
    MaterialButton(context).apply {
        text = texto
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        minHeight = (context.resources.displayMetrics.density * 64).toInt()
        if (color != null) {
            backgroundTintList = ColorStateList.valueOf(color)
            setTextColor(Color.WHITE)
        }
        setOnClickListener { alTocar() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = (context.resources.displayMetrics.density * 6).toInt() }
        this@boton.addView(this)
    }

fun LinearLayout.campoTexto(etiqueta: String, contrasena: Boolean = false): TextInputEditText {
    val capa = TextInputLayout(context).apply {
        hint = etiqueta
        if (contrasena) endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
    }
    val campo = TextInputEditText(capa.context).apply {
        inputType = if (contrasena) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
    }
    capa.addView(campo)
    addView(capa)
    return campo
}

object Colores {
    val CRIATURA = Color.parseColor("#2E7D32")
    val HECHIZO = Color.parseColor("#1565C0")
    val RIVAL = Color.parseColor("#B71C1C")
    val PRINCIPAL = Color.parseColor("#7B3FE4")
    val GRIS = Color.parseColor("#616161")
}
