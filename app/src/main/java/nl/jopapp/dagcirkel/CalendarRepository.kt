package nl.jopapp.dagcirkel

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.wear.provider.WearableCalendarContract
import java.time.LocalDate
import java.time.ZoneId

/**
 * Leest de afspraken van één dag uit de agenda op het horloge.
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

    fun loadDay(context: Context, date: LocalDate): List<AgendaEvent> {
        val zone = ZoneId.systemDefault()
        val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val uri = WearableCalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, dayStart)
            ContentUris.appendId(it, dayEnd)
        }.build()

        val events = mutableListOf<AgendaEvent>()
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val iTitle = c.getColumnIndex(CalendarContract.Instances.TITLE)
                val iBegin = c.getColumnIndex(CalendarContract.Instances.BEGIN)
                val iEnd = c.getColumnIndex(CalendarContract.Instances.END)
                val iAllDay = c.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                val iColor = c.getColumnIndex(CalendarContract.Instances.DISPLAY_COLOR)
                if (iBegin < 0 || iEnd < 0) return emptyList()

                while (c.moveToNext()) {
                    // Hele-dag-afspraken (verjaardagen e.d.) passen niet als boog op de klok.
                    if (iAllDay >= 0 && c.getInt(iAllDay) == 1) continue

                    val start = toMinuteOfDay(c.getLong(iBegin), dayStart)
                    val end = toMinuteOfDay(c.getLong(iEnd), dayStart)
                    if (end <= start) continue

                    val title = if (iTitle >= 0) c.getString(iTitle) else null
                    val color = if (iColor >= 0 && !c.isNull(iColor)) {
                        Color(c.getInt(iColor)).copy(alpha = 1f)
                    } else {
                        fallbackColors[events.size % fallbackColors.size]
                    }
                    events += AgendaEvent(
                        title = title?.takeIf { it.isNotBlank() } ?: "(geen titel)",
                        startMinute = start,
                        endMinute = end,
                        color = color,
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Geen toegang tot de agenda", e)
        } catch (e: Exception) {
            Log.w(TAG, "Agenda lezen mislukt", e)
        }
        return events.sortedBy { it.startMinute }
    }

    /** Minuten vanaf middernacht, afgekapt op deze dag (00:00 tot 24:00). */
    private fun toMinuteOfDay(epochMillis: Long, dayStartMillis: Long): Int =
        ((epochMillis - dayStartMillis) / 60_000L).coerceIn(0L, MINUTES_PER_DAY.toLong()).toInt()
}
