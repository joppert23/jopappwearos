package nl.jopapp.dagcirkel

/**
 * De lestijden van school, om bij een les het lesuur te kunnen tonen.
 *
 * Vul hier de begintijd van elk lesuur in, op volgorde: het eerste item is het 1e uur.
 * Staat de lijst leeg, of past een les nergens bij, dan toont de app geen lesuur.
 */
object Lesrooster {

    /** Begintijden als "uu:mm". TODO: invullen met de echte lestijden. */
    private val begintijden: List<String> = listOf()

    /** Hoeveel minuten een les van de begintijd mag afwijken en toch bij dat uur hoort. */
    private const val SPELING_MINUTEN = 5

    private val beginMinuten: List<Int> = begintijden.map {
        val (h, m) = it.split(":").map(String::toInt)
        h * 60 + m
    }

    fun lesuurVoor(startMinute: Int): Int? {
        val index = beginMinuten.indexOfFirst { kotlin.math.abs(it - startMinute) <= SPELING_MINUTEN }
        return if (index >= 0) index + 1 else null
    }
}
