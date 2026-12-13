package nl.jopapp.dagcirkel

/**
 * De lestijden van school, om bij een les het lesuur te kunnen tonen.
 *
 * Vul hier de begintijd van elk lesuur in, op volgorde: het eerste item is het 1e uur.
 * Staat de lijst leeg, of past een les nergens bij, dan toont de app geen lesuur.
 */
object Lesrooster {

    /** Begintijden als "uu:mm", volgens de Schoolgids Calandlyceum 2026-2027 (blz. 29). */
    private val begintijden: List<String> = listOf(
        "08:45", // 1e uur  08:45–09:30
        "09:30", // 2e uur  09:30–10:15  (pauze 10:15–10:30)
        "10:30", // 3e uur  10:30–11:15
        "11:15", // 4e uur  11:15–12:00  (pauze 12:00–12:30)
        "12:30", // 5e uur  12:30–13:15
        "13:15", // 6e uur  13:15–14:00  (pauze 14:00–14:15)
        "14:15", // 7e uur  14:15–15:00
        "15:00", // 8e uur  15:00–15:45
        "15:45", // 9e uur  15:45–16:30
    )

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
