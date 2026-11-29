package com.juegotcg.app

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/** Lista de todas las cartas y del mazo inicial. */
class CartasActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = pantalla()
        p.titulo("Las cartas", grande = true)
        if (Catalogo.cartas.isEmpty()) p.texto("No se pudieron cargar las cartas. Revisá la conexión.")
        p.titulo("Criaturas")
        Catalogo.cartas.values.filter { it.tipo == Carta.Tipo.CRIATURA }.sortedBy { it.coste }
            .forEach { p.texto(it.descripcion()) }
        p.titulo("Hechizos")
        Catalogo.cartas.values.filter { it.tipo == Carta.Tipo.HECHIZO }.sortedBy { it.coste }
            .forEach { p.texto(it.descripcion()) }
        p.titulo("Tu mazo de ${Catalogo.mazo.size} cartas")
        Catalogo.mazo.groupingBy { it }.eachCount().forEach { (id, n) -> p.texto("$n × ${Catalogo[id].nombre}") }
    }
}
