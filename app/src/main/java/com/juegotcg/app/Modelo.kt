package com.juegotcg.app

import org.json.JSONArray
import org.json.JSONObject

/** Una carta como objeto: lo que está impreso. Viene del catálogo del servidor. */
data class Carta(
    val id: String,
    val nombre: String,
    val tipo: Tipo,
    val coste: Int,
    val ataque: Int,
    val vida: Int,
    val efecto: String,
    val valor: Int,
    val texto: String,
) {
    enum class Tipo { CRIATURA, HECHIZO }

    val necesitaObjetivo get() = efecto == "dano_criatura"

    /** Descripción completa, pensada para que TalkBack la lea de corrido. */
    fun descripcion(): String = when (tipo) {
        Tipo.CRIATURA -> "$nombre. Criatura. Cuesta $coste. Ataque $ataque, vida $vida."
        Tipo.HECHIZO -> "$nombre. Hechizo. Cuesta $coste. $texto"
    }

    companion object {
        fun desde(o: JSONObject) = Carta(
            o.getString("id"), o.getString("nombre"),
            if (o.getString("tipo") == "criatura") Tipo.CRIATURA else Tipo.HECHIZO,
            o.getInt("coste"), o.optInt("ataque"), o.optInt("vida"),
            o.optString("efecto"), o.optInt("valor"), o.optString("texto"),
        )
    }
}

/** El catálogo de cartas que manda el servidor. */
object Catalogo {
    var cartas: Map<String, Carta> = emptyMap()
        private set
    var mazo: List<String> = emptyList()
        private set

    fun cargar(o: JSONObject) {
        cartas = o.getJSONArray("cartas").objetos().map(Carta::desde).associateBy { it.id }
        mazo = o.getJSONArray("mazo").let { a -> List(a.length()) { a.getString(it) } }
    }

    operator fun get(id: String): Carta = cartas[id] ?: Carta(id, id, Carta.Tipo.HECHIZO, 0, 0, 0, "", 0, "")
}

/** Una copia concreta de una carta en la partida (en la mano o en el campo). */
data class Instancia(val uid: Int, val carta: Carta, val vida: Int, val puedeAtacar: Boolean) {
    fun descripcionEnCampo(): String {
        val c = carta
        val herida = if (vida < c.vida) ", herida" else ""
        val lista = if (puedeAtacar) " Puede atacar." else ""
        return "${c.nombre}. Ataque ${c.ataque}, vida $vida de ${c.vida}$herida.$lista"
    }

    companion object {
        fun desde(o: JSONObject) = Instancia(
            o.getInt("uid"), Catalogo[o.getString("carta")], o.getInt("vida"), o.getBoolean("puede_atacar"),
        )
    }
}

data class EstadoJugador(
    val nombre: String,
    val vida: Int,
    val mana: Int,
    val manaMax: Int,
    val mazo: Int,
    val manoCantidad: Int,
    /** 5 lugares; null = lugar vacío. */
    val campo: List<Instancia?>,
    val mano: List<Instancia>,
    val cementerio: Int,
) {
    val criaturas get() = campo.filterNotNull()

    fun resumen(): String =
        "$nombre: $vida de vida, $mana de $manaMax de maná, $manoCantidad cartas en la mano, $mazo en el mazo."

    companion object {
        fun desde(o: JSONObject) = EstadoJugador(
            o.getString("nombre"), o.getInt("vida"), o.getInt("mana"), o.getInt("mana_max"),
            o.getInt("mazo"), o.getInt("mano_cantidad"),
            o.getJSONArray("campo").let { a -> List(a.length()) { i -> a.optJSONObject(i)?.let(Instancia::desde) } },
            o.optJSONArray("mano")?.objetos()?.map(Instancia::desde) ?: emptyList(),
            o.getJSONArray("cementerio").length(),
        )
    }
}

/** El campo completo, como lo ve este jugador. */
data class EstadoPartida(
    val yo: EstadoJugador,
    val rival: EstadoJugador,
    val miTurno: Boolean,
    val numeroTurno: Int,
    val terminada: Boolean,
    val gane: Boolean?,
) {
    companion object {
        fun desde(o: JSONObject) = EstadoPartida(
            EstadoJugador.desde(o.getJSONObject("yo")), EstadoJugador.desde(o.getJSONObject("rival")),
            o.getBoolean("mi_turno"), o.getInt("numero_turno"), o.getBoolean("terminada"),
            if (o.isNull("gane")) null else o.getBoolean("gane"),
        )
    }
}

fun JSONArray.objetos(): List<JSONObject> = List(length()) { getJSONObject(it) }
fun JSONArray.textos(): List<String> = List(length()) { getString(it) }
