package nl.jopapp.dagcirkel

/**
 * Een les uit de Somtoday-agenda.
 *
 * Somtoday zet lessen in Google Agenda met als titel "lokaal - klassen - vak",
 * bijvoorbeeld "036 - 5h.in1, 6v.in1 - App", en het lokaal ook als locatie.
 */
data class Lesson(
    val subject: String,
    val room: String?,
    val groups: String?,
) {
    companion object {
        /** Deel van de agendanaam waaraan we de school-agenda herkennen. */
        private const val SCHOOL_CALENDAR = "somtoday"

        fun parse(title: String, location: String?, calendarName: String?): Lesson? {
            val fromSchoolCalendar = calendarName?.contains(SCHOOL_CALENDAR, ignoreCase = true)
            // Kent het horloge de agendanaam wel, dan tellen alleen afspraken uit de school-agenda.
            if (fromSchoolCalendar == false) return null

            val parts = title.split(" - ").map { it.trim() }
            if (parts.size >= 3) {
                val room = location ?: parts[0]
                // Zonder agendanaam: alleen herkennen als het eerste deel echt het lokaal is.
                if (fromSchoolCalendar == null && location != null && location != parts[0]) return null
                return Lesson(
                    subject = parts.drop(2).joinToString(" - "),
                    room = room,
                    groups = parts[1],
                )
            }
            return if (fromSchoolCalendar == true) Lesson(subject = title, room = location, groups = null) else null
        }
    }
}
