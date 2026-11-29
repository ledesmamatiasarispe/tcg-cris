package com.juegotcg.app

import org.json.JSONArray
import org.json.JSONObject

/** Una carta como objeto: lo que está impreso. Viene del catálogo del servidor. */
data class Carta(
    val id: String,
    val nombre: String,
    val tipo: Tipo,
    val color: String,
    val nivel: Int,
    val coste: Int,
    val costeEvolucion: Int,
    val poder: Int,
    val texto: String,
) {
    enum class Tipo(val nombre: String) { HUEVO("Huevo"), CRIATURA("Criatura"), OPCION("Opción"), APOYO("Apoyo") }

    fun puedeEvolucionarSobre(otra: Carta) =
        tipo == Tipo.CRIATURA && costeEvolucion > 0 &&
            (otra.tipo == Tipo.CRIATURA || otra.tipo == Tipo.HUEVO) &&
            otra.nivel == nivel - 1 && otra.color == color

    /** Descripción completa, pensada para que TalkBack la lea de corrido. */
    fun descripcion(): String = buildString {
        append("$nombre. ${tipo.nombre} ${color}")
        if (nivel > 0) append(", nivel $nivel")
        append(".")
        if (poder > 0) append(" Poder $poder.")
        if (tipo != Tipo.HUEVO) append(" Cuesta $coste.")
        if (costeEvolucion > 0) append(" Evoluciona por $costeEvolucion.")
        if (texto.isNotEmpty()) append(" $texto")
    }

    /** Texto corto para dibujar en la carta. */
    fun rotulo(): String = buildString {
        if (nivel > 0) append("Nv $nivel\n")
        append(nombre)
        if (poder > 0) append("\n$poder")
        if (tipo == Tipo.OPCION || tipo == Tipo.APOYO) append("\n${tipo.nombre}")
    }

    companion object {
        fun desde(o: JSONObject) = Carta(
            o.getString("id"), o.getString("nombre"),
            when (o.getString("tipo")) {
                "huevo" -> Tipo.HUEVO; "criatura" -> Tipo.CRIATURA; "opcion" -> Tipo.OPCION; else -> Tipo.APOYO
            },
            o.optString("color"), o.optInt("nivel"), o.optInt("coste"), o.optInt("coste_evolucion"),
            o.optInt("poder"), o.optString("texto"),
        )
    }
}

/** El catálogo de cartas que manda el servidor. */
object Catalogo {
    var cartas: Map<String, Carta> = emptyMap()
        private set
    var mazo: List<String> = emptyList()
        private set
    var huevos: List<String> = emptyList()
        private set

    fun cargar(o: JSONObject) {
        cartas = o.getJSONArray("cartas").objetos().map(Carta::desde).associateBy { it.id }
        mazo = o.getJSONArray("mazo").textos()
        huevos = o.optJSONArray("huevos")?.textos() ?: emptyList()
    }

    operator fun get(id: String): Carta =
        cartas[id] ?: Carta(id, id, Carta.Tipo.OPCION, "", 0, 0, 0, 0, "")
}

/** Una copia concreta de una carta en la partida. */
data class Instancia(val uid: Int, val carta: Carta) {
    companion object {
        fun desde(o: JSONObject) = Instancia(o.getInt("uid"), Catalogo[o.getString("carta")])
    }
}

/** Una criatura en juego con sus evoluciones debajo (la última es la de arriba). */
data class Pila(val uid: Int, val girada: Boolean, val cartas: List<Instancia>) {
    val arriba get() = cartas.last()

    fun descripcion(): String {
        val c = arriba.carta
        val debajo = if (cartas.size > 1) " Tiene ${cartas.size - 1} debajo." else ""
        val estado = if (girada) " Girada." else ""
        return c.descripcion() + debajo + estado
    }

    companion object {
        fun desde(o: JSONObject) = Pila(
            o.getInt("uid"), o.getBoolean("girada"), o.getJSONArray("cartas").objetos().map(Instancia::desde),
        )
    }
}

data class EstadoJugador(
    val nombre: String,
    val mazo: Int,
    val huevos: Int,
    val escudos: Int,
    val manoCantidad: Int,
    val crianza: Pila?,
    val batalla: List<Pila>,
    val descarte: List<Instancia>,
    val mano: List<Instancia>,
) {
    fun pilas() = listOfNotNull(crianza) + batalla

    fun resumen(): String =
        "$nombre: $escudos escudos, $manoCantidad cartas en la mano, $mazo en el mazo, $huevos huevos, ${descarte.size} en el descarte."

    companion object {
        fun desde(o: JSONObject) = EstadoJugador(
            o.getString("nombre"), o.getInt("mazo"), o.getInt("huevos"), o.getInt("escudos"),
            o.getInt("mano_cantidad"),
            o.optJSONObject("crianza")?.let(Pila::desde),
            o.getJSONArray("batalla").objetos().map(Pila::desde),
            o.getJSONArray("descarte").objetos().map(Instancia::desde),
            o.optJSONArray("mano")?.objetos()?.map(Instancia::desde) ?: emptyList(),
        )
    }
}

/** El campo completo, como lo ve este jugador. */
data class EstadoPartida(
    val yo: EstadoJugador,
    val rival: EstadoJugador,
    val miTurno: Boolean,
    /** Memoria vista por mí: positiva = a mi favor. */
    val memoria: Int,
    val numeroTurno: Int,
    val terminada: Boolean,
    val gane: Boolean?,
) {
    fun memoriaTexto(): String = when {
        memoria > 0 -> "Memoria: $memoria a tu favor."
        memoria < 0 -> "Memoria: ${-memoria} a favor del rival."
        else -> "Memoria en cero."
    }

    companion object {
        fun desde(o: JSONObject) = EstadoPartida(
            EstadoJugador.desde(o.getJSONObject("yo")), EstadoJugador.desde(o.getJSONObject("rival")),
            o.getBoolean("mi_turno"), o.getInt("memoria"), o.getInt("numero_turno"),
            o.getBoolean("terminada"), if (o.isNull("gane")) null else o.getBoolean("gane"),
        )
    }
}

fun JSONArray.objetos(): List<JSONObject> = List(length()) { getJSONObject(it) }
fun JSONArray.textos(): List<String> = List(length()) { getString(it) }
