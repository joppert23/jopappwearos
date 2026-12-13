package nl.jopapp.dagcirkel

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

/**
 * Opent Dagcirkel automatisch als je bij school aankomt.
 *
 * Het horloge bewaakt een cirkel (geofence) rond de school. Loop je die binnen, dan
 * start [SchoolGeofenceReceiver] de app via een melding op volledig scherm.
 */
object SchoolLocation {

    /**
     * Coördinaten van het Calandlyceum, Pieter Calandlaan 182, Amsterdam.
     * TODO: invullen (Google Maps: lang op de school drukken, dan staan ze bovenin).
     * Zolang deze null zijn, staat automatisch openen uit.
     */
    val LATITUDE: Double? = null
    val LONGITUDE: Double? = null

    /** Straal van de cirkel rond de school, in meters. */
    private const val RADIUS_METERS = 150f

    /** Niet vaker dan eens per zoveel uur automatisch openen (bijv. als je even naar buiten loopt). */
    private const val COOLDOWN_MS = 3 * 60 * 60_000L

    private const val TAG = "Dagcirkel"
    private const val GEOFENCE_ID = "calandlyceum"
    private const val CHANNEL_ID = "aankomst_school"
    private const val NOTIFICATION_ID = 1
    private const val PREFS = "school_location"
    private const val KEY_LAST_OPEN = "last_auto_open"

    val isConfigured: Boolean get() = LATITUDE != null && LONGITUDE != null

    fun hasLocationPermissions(context: Context): Boolean {
        fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
        return granted(Manifest.permission.ACCESS_FINE_LOCATION) &&
            granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    }

    /**
     * Zet de geofence rond school (opnieuw) klaar. Veilig om vaak aan te roepen:
     * er wordt niet direct iets geopend als je al op school bent.
     */
    @SuppressLint("MissingPermission")
    fun register(context: Context) {
        val lat = LATITUDE ?: return
        val lng = LONGITUDE ?: return
        if (!hasLocationPermissions(context)) return

        val geofence = Geofence.Builder()
            .setRequestId(GEOFENCE_ID)
            .setCircularRegion(lat, lng, RADIUS_METERS)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
            .build()
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(0) // alleen bij binnenkomen, niet als je er al bent
            .addGeofence(geofence)
            .build()
        try {
            LocationServices.getGeofencingClient(context)
                .addGeofences(request, geofencePendingIntent(context))
                .addOnFailureListener { Log.w(TAG, "Geofence school instellen mislukt", it) }
        } catch (e: SecurityException) {
            Log.w(TAG, "Geen toestemming voor locatie", e)
        }
    }

    private fun geofencePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, SchoolGeofenceReceiver::class.java)
        // MUTABLE is nodig: Google Play-services vult de intent met de geofence-gegevens.
        return PendingIntent.getBroadcast(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    /** Aangekomen op school: open de app (hooguit eens per [COOLDOWN_MS]). */
    fun onArrived(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(KEY_LAST_OPEN, 0L) < COOLDOWN_MS) return
        prefs.edit { putLong(KEY_LAST_OPEN, now) }

        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Aankomst op school", NotificationManager.IMPORTANCE_HIGH),
        )

        val openApp = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Op school")
            .setContentText("Tik om Dagcirkel te openen")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp)
            // Opent de app direct, als het horloge "meldingen op volledig scherm" toestaat.
            .setFullScreenIntent(openApp, true)
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60_000L)
            .build()

        val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (canNotify) nm.notify(NOTIFICATION_ID, notification)
        Log.i(TAG, "Aangekomen op school")
    }
}

/** Wordt door Google Play-services gestart als je de cirkel rond school binnenloopt. */
class SchoolGeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) {
            Log.w("Dagcirkel", "Geofence-fout ${event.errorCode}")
            return
        }
        if (event.geofenceTransition == Geofence.GEOFENCE_TRANSITION_ENTER) {
            SchoolLocation.onArrived(context)
        }
    }
}
