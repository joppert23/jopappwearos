package nl.jopapp.dagcirkel

import androidx.compose.ui.graphics.Color

/**
 * Eén afspraak op de dag. Tijden zijn in minuten vanaf middernacht (0..1440).
 * [lesson] is ingevuld als de afspraak een les uit de school-agenda is.
 */
data class AgendaEvent(
    val title: String,
    val startMinute: Int,
    val endMinute: Int,
    val color: Color,
    val lesson: Lesson? = null,
) {
    fun contains(minute: Int): Boolean = minute in startMinute until endMinute

    val timeRange: String get() = "${formatMinute(startMinute)}–${formatMinute(endMinute)}"

    /** Het lesuur volgens de lestijden in [Lesrooster], of null als het niet past. */
    val lesuur: Int? get() = if (lesson != null) Lesrooster.lesuurVoor(startMinute) else null
}

fun formatMinute(minute: Int): String {
    val m = minute.coerceIn(0, 24 * 60)
    return "%02d:%02d".format(m / 60, m % 60)
}

private fun t(hour: Int, minute: Int = 0) = hour * 60 + minute

private val purple = Color(0xFFAB47BC)

/**
 * Test-afspraken zolang de echte agenda nog niet gekoppeld is.
 */
val sampleEvents = listOf(
    AgendaEvent("Slapen", t(0), t(7), Color(0xFF5C6BC0)),
    AgendaEvent("Ontbijt", t(7, 15), t(7, 45), Color(0xFFFFB300)),
    AgendaEvent("036 - 5h.in1 - Inf", t(8, 45), t(9, 30), purple, Lesson("Inf", "036", "5h.in1")),
    AgendaEvent("036 - 4v.in1 - Inf", t(9, 30), t(10, 15), purple, Lesson("Inf", "036", "4v.in1")),
    AgendaEvent("Lunch", t(12), t(12, 45), Color(0xFFFF7043)),
    AgendaEvent("036 - 5h.in1, 6v.in1 - App", t(15, 45), t(16, 30), purple, Lesson("App", "036", "5h.in1, 6v.in1")),
    AgendaEvent("Sporten", t(18, 30), t(19, 30), Color(0xFFEC407A)),
    AgendaEvent("Slapen", t(23), t(24), Color(0xFF5C6BC0)),
)
