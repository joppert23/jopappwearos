package nl.jopapp.dagcirkel

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.wear.provider.WearableCalendarContract
import java.time.LocalDate
import java.time.ZoneId

/** Eén afspraak zoals hij in de agenda staat, met echte tijdstippen. */
data class CalendarInstance(
    val title: String,
    val location: String?,
    val beginMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    val color: Int?,
    val calendarName: String?,
) {
    val lesson: Lesson? get() = Lesson.parse(title, location, calendarName)
}

/**
 * Leest afspraken uit de agenda op het horloge.
 *
 * Wear OS synchroniseert de agenda van de gekoppelde telefoon naar het horloge
 * (ongeveer de komende 24 uur). Zonder gekoppelde telefoon, zoals in de emulator,
 * is de lijst dus leeg.
 */
object CalendarRepository {

    private const val TAG = "Dagcirkel"
    private const val MINUTES_PER_DAY = 24 * 60

    /** Kleuren voor afspraken zonder eigen agendakleur. */
    private val fallbackColors = listOf(
        Color(0xFF26A69A), Color(0xFFFF7043), Color(0xFF5C6BC0),
        Color(0xFFFFB300), Color(0xFFEC407A), Color(0xFF66BB6A),
    )

    /** Alle afspraken die (deels) tussen [fromMillis] en [toMillis] vallen. */
    fun loadInstances(context: Context, fromMillis: Long, toMillis: Long): List<CalendarInstance> {
        val uri = WearableCalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, fromMillis)
            ContentUris.appendId(it, toMillis)
        }.build()

        val result = mutableListOf<CalendarInstance>()
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val iTitle = c.getColumnIndex(CalendarContract.Instances.TITLE)
                val iLocation = c.getColumnIndex(CalendarContract.Instances.EVENT_LOCATION)
                val iBegin = c.getColumnIndex(CalendarContract.Instances.BEGIN)
                val iEnd = c.getColumnIndex(CalendarContract.Instances.END)
                val iAllDay = c.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                val iColor = c.getColumnIndex(CalendarContract.Instances.DISPLAY_COLOR)
                val iCalendar = c.getColumnIndex(CalendarContract.Instances.CALENDAR_DISPLAY_NAME)
                if (iBegin < 0 || iEnd < 0) return emptyList()

                while (c.moveToNext()) {
                    result += CalendarInstance(
                        title = c.stringOrNull(iTitle)?.takeIf { it.isNotBlank() } ?: "(geen titel)",
                        location = c.stringOrNull(iLocation)?.takeIf { it.isNotBlank() },
                        beginMillis = c.getLong(iBegin),
                        endMillis = c.getLong(iEnd),
                        allDay = iAllDay >= 0 && c.getInt(iAllDay) == 1,
                        color = if (iColor >= 0 && !c.isNull(iColor)) c.getInt(iColor) else null,
                        calendarName = c.stringOrNull(iCalendar),
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Geen toegang tot de agenda", e)
        } catch (e: Exception) {
            Log.w(TAG, "Agenda lezen mislukt", e)
        }
        return result.sortedBy { it.beginMillis }
    }

    /** De afspraken van één dag, klaar om op de 24-uursklok te tekenen. */
    fun loadDay(context: Context, date: LocalDate): List<AgendaEvent> {
        val zone = ZoneId.systemDefault()
        val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        return loadInstances(context, dayStart, dayEnd)
            // Hele-dag-afspraken (verjaardagen e.d.) passen niet als boog op de klok.
            .filterNot { it.allDay }
            .mapIndexedNotNull { index, inst ->
                val start = toMinuteOfDay(inst.beginMillis, dayStart)
                val end = toMinuteOfDay(inst.endMillis, dayStart)
                if (end <= start) return@mapIndexedNotNull null
                AgendaEvent(
                    title = inst.title,
                    startMinute = start,
                    endMinute = end,
                    color = inst.color?.let { Color(it).copy(alpha = 1f) }
                        ?: fallbackColors[index % fallbackColors.size],
                    lesson = inst.lesson,
                )
            }
    }

    /** Minuten vanaf middernacht, afgekapt op deze dag (00:00 tot 24:00). */
    private fun toMinuteOfDay(epochMillis: Long, dayStartMillis: Long): Int =
        ((epochMillis - dayStartMillis) / 60_000L).coerceIn(0L, MINUTES_PER_DAY.toLong()).toInt()

    private fun android.database.Cursor.stringOrNull(index: Int): String? =
        if (index >= 0 && !isNull(index)) getString(index) else null
}
