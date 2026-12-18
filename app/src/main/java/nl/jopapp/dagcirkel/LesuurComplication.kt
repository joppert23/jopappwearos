package nl.jopapp.dagcirkel

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingTimelineComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.TimeInterval
import androidx.wear.watchface.complications.datasource.TimelineEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Complicatie "Lesuur": een vakje op je wijzerplaat met het lesuur en het lokaal,
 * bijvoorbeeld "3e" boven "036", of "pauze" tot "10:30".
 *
 * Het horloge krijgt in één keer een tijdlijn met alle wissels van de komende 24 uur
 * (begin en einde van lessen en pauzes), zodat het vakje precies op tijd omspringt.
 */
class LesuurComplicationService : SuspendingTimelineComplicationDataSourceService() {

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline? {
        val type = request.complicationType
        if (type != ComplicationType.SHORT_TEXT && type != ComplicationType.LONG_TEXT) return null

        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val until = now.plusSeconds(24 * 3600)
        val lessons = withContext(Dispatchers.IO) {
            CalendarRepository.loadInstances(this@LesuurComplicationService, now.toEpochMilli(), until.toEpochMilli())
        }.filter { !it.allDay && it.lesson != null }

        // Alle momenten waarop de inhoud kan veranderen.
        val changes = sortedSetOf<Instant>()
        lessons.forEach {
            changes += Instant.ofEpochMilli(it.beginMillis)
            changes += Instant.ofEpochMilli(it.endMillis)
        }
        val today = LocalDate.now(zone)
        for (day in listOf(today, today.plusDays(1))) {
            Lesrooster.grenzen.forEach { minute ->
                changes += day.atStartOfDay(zone).plusMinutes(minute.toLong()).toInstant()
            }
            changes += day.plusDays(1).atStartOfDay(zone).toInstant() // middernacht: "morgen" wordt "vandaag"
        }
        val points = listOf(now) + changes.filter { it.isAfter(now) && it.isBefore(until) }

        val entries = points.zipWithNext().map { (start, end) ->
            TimelineEntry(TimeInterval(start, end), build(type, LesuurInhoud.op(start, lessons, zone)))
        }
        val default = build(type, LesuurInhoud.op(now, lessons, zone))
        return ComplicationDataTimeline(default, entries)
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? = when (type) {
        ComplicationType.SHORT_TEXT, ComplicationType.LONG_TEXT ->
            build(type, LesuurInhoud("036", "3e", "3e uur · 036 · App · tot 11:15"))
        else -> null
    }

    private fun build(type: ComplicationType, inhoud: LesuurInhoud): ComplicationData {
        val tap = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val icon = MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_notification)).build()
        return if (type == ComplicationType.LONG_TEXT) {
            LongTextComplicationData.Builder(text(inhoud.lang), text(inhoud.lang))
                .setMonochromaticImage(icon)
                .setTapAction(tap)
                .build()
        } else {
            ShortTextComplicationData.Builder(text(inhoud.kort), text("${inhoud.titel} ${inhoud.kort}"))
                .setTitle(text(inhoud.titel))
                .setTapAction(tap)
                .build()
        }
    }

    private fun text(s: String): ComplicationText = PlainComplicationText.Builder(s).build()

    companion object {
        /** Vraag alle wijzerplaten met dit vakje om de inhoud opnieuw op te halen. */
        fun requestUpdate(context: Context) {
            ComplicationDataSourceUpdateRequester
                .create(context, ComponentName(context, LesuurComplicationService::class.java))
                .requestUpdateAll()
        }
    }
}

/**
 * Wat er in het vakje staat: [kort] is de grote tekst (max. ~7 tekens), [titel] de kleine
 * tekst erboven, [lang] de tekst voor een breed vakje.
 */
data class LesuurInhoud(val kort: String, val titel: String, val lang: String) {
    companion object {
        fun op(instant: Instant, lessons: List<CalendarInstance>, zone: ZoneId): LesuurInhoud {
            val t = instant.toEpochMilli()
            val time = LocalDateTime.ofInstant(instant, zone)

            // 1. Nu een les: lesuur en lokaal.
            lessons.firstOrNull { t >= it.beginMillis && t < it.endMillis }?.let { inst ->
                val lesson = inst.lesson!!
                val start = LocalDateTime.ofInstant(Instant.ofEpochMilli(inst.beginMillis), zone)
                val uur = Lesrooster.lesuurVoor(start.hour * 60 + start.minute)
                val eind = LocalDateTime.ofInstant(Instant.ofEpochMilli(inst.endMillis), zone)
                val room = lesson.room ?: lesson.subject
                return LesuurInhoud(
                    kort = room,
                    titel = uur?.let { "${it}e" } ?: lesson.subject,
                    lang = listOfNotNull(uur?.let { "${it}e uur" }, room, lesson.subject).joinToString(" · ") +
                        " · tot ${formatMinute(eind.hour * 60 + eind.minute)}",
                )
            }

            // De eerstvolgende les, om bij een tussenuur of pauze te laten zien waar je heen moet.
            val next = lessons.filter { it.beginMillis > t }.minByOrNull { it.beginMillis }
            val nextStart = next?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it.beginMillis), zone) }
            val nextToday = nextStart?.toLocalDate() == time.toLocalDate()
            val nextRoom = next?.lesson?.room
            val volgende = if (next != null && nextStart != null) {
                val uur = Lesrooster.lesuurVoor(nextStart.hour * 60 + nextStart.minute)
                val wanneer = if (nextToday) "" else "morgen "
                "volgende: $wanneer${uur?.let { "${it}e uur" } ?: formatMinute(nextStart.hour * 60 + nextStart.minute)}" +
                    (nextRoom?.let { " · $it" } ?: "")
            } else {
                null
            }

            return when (val m = Lesrooster.momentOp(time)) {
                // 2. Lesuur zonder les van jou: vrij.
                is Lesrooster.Moment.Les -> LesuurInhoud(
                    kort = "vrij",
                    titel = "${m.nummer}e",
                    lang = listOfNotNull("${m.nummer}e uur vrij", volgende).joinToString(" · "),
                )
                // 3. Pauze, met waar je daarna heen moet.
                is Lesrooster.Moment.Pauze -> LesuurInhoud(
                    kort = if (nextToday && nextRoom != null) nextRoom else "pauze",
                    titel = if (nextToday && nextRoom != null) "→${formatMinute(m.tot)}" else formatMinute(m.tot),
                    lang = listOfNotNull("pauze tot ${formatMinute(m.tot)}", volgende).joinToString(" · "),
                )
                // 4. Buiten schooltijd.
                null -> LesuurInhoud(
                    kort = if (nextToday && nextRoom != null) nextRoom else "—",
                    titel = if (nextToday && nextStart != null) formatMinute(nextStart.hour * 60 + nextStart.minute) else "les",
                    lang = volgende ?: "geen les",
                )
            }
        }
    }
}
