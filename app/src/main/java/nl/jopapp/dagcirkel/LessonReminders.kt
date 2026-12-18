package nl.jopapp.dagcirkel

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Trilt [MINUTES_BEFORE_END] minuten voor het einde van elke les uit de school-agenda,
 * ook als de app niet open staat.
 *
 * Hoe het werkt:
 * - [LessonReminders.schedule] leest de lessen van de komende 24 uur en zet voor elke les
 *   een wekker (AlarmManager) op het juiste tijdstip.
 * - [ReminderRefreshWorker] doet dat elk half uur opnieuw, zodat roosterwijzigingen
 *   worden meegenomen.
 * - [LessonAlarmReceiver] wordt door de wekker gestart en laat het horloge trillen.
 * - [BootReceiver] zet alles weer klaar na het herstarten van het horloge.
 */
object LessonReminders {

    const val MINUTES_BEFORE_END = 10

    private const val TAG = "Dagcirkel"
    private const val PREFS = "lesson_reminders"
    private const val KEY_CODES = "scheduled_codes"
    private const val WORK_PERIODIC = "lesson_reminders_periodic"
    private const val WORK_NOW = "lesson_reminders_now"
    private const val LOOKAHEAD_MS = 24 * 60 * 60_000L

    /** Start de periodieke achtergrondtaak en plan direct de wekkers. */
    fun start(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork(
            WORK_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReminderRefreshWorker>(30, TimeUnit.MINUTES).build(),
        )
        wm.enqueueUniqueWork(
            WORK_NOW,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderRefreshWorker>().build(),
        )
    }

    /** Leest de lessen en zet voor elke les een wekker; oude wekkers worden opgeruimd. */
    fun schedule(context: Context) {
        val now = System.currentTimeMillis()
        val lessons = CalendarRepository.loadInstances(context, now, now + LOOKAHEAD_MS)
            .filter { !it.allDay && it.lesson != null }

        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        // Eerst alle eerder gezette wekkers weghalen (de les kan verplaatst of vervallen zijn).
        prefs.getStringSet(KEY_CODES, emptySet()).orEmpty().forEach { code ->
            alarmManager.cancel(pendingIntent(context, code.toInt(), null))
        }

        val newCodes = mutableSetOf<String>()
        for (inst in lessons) {
            val triggerAt = inst.endMillis - MINUTES_BEFORE_END * 60_000L
            // Les al bijna voorbij, of korter dan 10 minuten: overslaan.
            if (triggerAt <= now || triggerAt <= inst.beginMillis) continue

            val code = (triggerAt / 60_000L).toInt() // één wekker per minuut is genoeg
            if (!newCodes.add(code.toString())) continue

            val pi = pendingIntent(context, code, inst.lesson?.subject)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                // Geen toestemming voor exacte wekkers: dan binnen een minuut speling.
                alarmManager.setWindow(AlarmManager.RTC_WAKEUP, triggerAt, 60_000L, pi)
            }
        }
        prefs.edit { putStringSet(KEY_CODES, newCodes) }
        Log.i(TAG, "${newCodes.size} lesherinnering(en) ingepland")
    }

    private fun pendingIntent(context: Context, code: Int, subject: String?): PendingIntent {
        val intent = Intent(context, LessonAlarmReceiver::class.java).apply {
            action = "nl.jopapp.dagcirkel.LESSON_ENDING"
            if (subject != null) putExtra("subject", subject)
        }
        return PendingIntent.getBroadcast(
            context,
            code,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Korte, duidelijke trilling: twee tikjes. */
    fun vibrate(context: Context) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 250, 150, 250), -1)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(
                effect,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
            )
        }
    }
}

/** Wordt door de wekker gestart: laat het horloge trillen. */
class LessonAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.i("Dagcirkel", "Nog ${LessonReminders.MINUTES_BEFORE_END} minuten: ${intent.getStringExtra("subject")}")
        LessonReminders.vibrate(context)
    }
}

/** Zet na het opstarten van het horloge de lesherinneringen weer klaar. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) LessonReminders.start(context)
    }
}

/** Achtergrondtaak die de wekkers bijwerkt met het actuele rooster. */
class ReminderRefreshWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        LessonReminders.schedule(applicationContext)
        // Geofences verdwijnen o.a. na een herstart of update; daarom ook hier opnieuw klaarzetten.
        SchoolLocation.register(applicationContext)
        // Roosterwijzigingen ook doorgeven aan de complicatie op de wijzerplaat.
        LesuurComplicationService.requestUpdate(applicationContext)
        return Result.success()
    }
}
