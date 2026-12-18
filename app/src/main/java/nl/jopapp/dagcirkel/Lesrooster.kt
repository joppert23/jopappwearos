package nl.jopapp.dagcirkel

import java.time.DayOfWeek
import java.time.LocalDateTime

/**
 * De lestijden van school: om bij een les het lesuur te tonen, en om ook zonder
 * afspraak te laten zien welk lesuur (of welke pauze) het nu is.
 *
 * Volgens de Schoolgids Calandlyceum 2026-2027 (blz. 29).
 * Verandert het rooster, pas dan alleen deze lijst aan.
 */
object Lesrooster {

    private class Uur(val nummer: Int, val begin: Int, val eind: Int)

    private fun t(text: String): Int = text.split(":").let { (h, m) -> h.toInt() * 60 + m.toInt() }

    private val uren = listOf(
        Uur(1, t("08:45"), t("09:30")),
        Uur(2, t("09:30"), t("10:15")),
        Uur(3, t("10:30"), t("11:15")),
        Uur(4, t("11:15"), t("12:00")),
        Uur(5, t("12:30"), t("13:15")),
        Uur(6, t("13:15"), t("14:00")),
        Uur(7, t("14:15"), t("15:00")),
        Uur(8, t("15:00"), t("15:45")),
        Uur(9, t("15:45"), t("16:30")),
    )

    /** Hoeveel minuten een les van de begintijd mag afwijken en toch bij dat uur hoort. */
    private const val SPELING_MINUTEN = 5

    /** Het lesuur waarin een les met deze begintijd valt, of null als het niet past. */
    fun lesuurVoor(startMinute: Int): Int? =
        uren.firstOrNull { kotlin.math.abs(it.begin - startMinute) <= SPELING_MINUTEN }?.nummer

    /** Wat er volgens het rooster op een moment is. */
    sealed interface Moment {
        data class Les(val nummer: Int, val eind: Int) : Moment
        data class Pauze(val tot: Int) : Moment
    }

    /** Het lesuur of de pauze op dit moment, of null buiten schooltijd en in het weekend. */
    fun momentOp(now: LocalDateTime): Moment? {
        if (now.dayOfWeek == DayOfWeek.SATURDAY || now.dayOfWeek == DayOfWeek.SUNDAY) return null
        val minute = now.hour * 60 + now.minute
        if (minute < uren.first().begin || minute >= uren.last().eind) return null
        uren.firstOrNull { minute >= it.begin && minute < it.eind }?.let { return Moment.Les(it.nummer, it.eind) }
        return Moment.Pauze(uren.first { it.begin > minute }.begin)
    }

    /** Alle begin- en eindtijden van het rooster, in minuten vanaf middernacht. */
    val grenzen: List<Int> get() = uren.flatMap { listOf(it.begin, it.eind) }.distinct().sorted()

    /**
     * Wat er volgens het rooster nu is, bijvoorbeeld "3e uur · tot 11:15" of "pauze · tot 10:30".
     * Null buiten schooltijd en in het weekend.
     */
    fun statusOp(now: LocalDateTime): String? = when (val m = momentOp(now)) {
        is Moment.Les -> "${m.nummer}e uur · tot ${formatMinute(m.eind)}"
        is Moment.Pauze -> "pauze · tot ${formatMinute(m.tot)}"
        null -> null
    }
}
