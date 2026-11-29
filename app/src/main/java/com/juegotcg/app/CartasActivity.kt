package com.juegotcg.app

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/** Lista de todas las cartas y de los mazos de prueba. */
class CartasActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = pantalla()
        p.titulo("Las cartas", grande = true)
        if (Catalogo.cartas.isEmpty()) p.texto("No se pudieron cargar las cartas. Revisá la conexión.")
        for (tipo in Carta.Tipo.entries) {
            val de = Catalogo.cartas.values.filter { it.tipo == tipo }.sortedWith(compareBy({ it.color }, { it.nivel }, { it.coste }))
            if (de.isEmpty()) continue
            p.titulo(tipo.nombre)
            de.forEach { p.texto(it.descripcion()) }
        }
        p.titulo("Mazo de ${Catalogo.mazo.size} cartas")
        Catalogo.mazo.groupingBy { it }.eachCount().forEach { (id, n) -> p.texto("$n × ${Catalogo[id].nombre}") }
        p.titulo("Mazo de huevos de ${Catalogo.huevos.size}")
        Catalogo.huevos.groupingBy { it }.eachCount().forEach { (id, n) -> p.texto("$n × ${Catalogo[id].nombre}") }
    }
}
