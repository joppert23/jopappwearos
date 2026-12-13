package nl.jopapp.dagcirkel

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.tooling.preview.devices.WearDevices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.atan2

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DagcirkelApp() }
    }
}

private val dutch: Locale = Locale.forLanguageTag("nl-NL")
private val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", dutch)

/** Hoe vaak de agenda opnieuw wordt gelezen terwijl de app open is. */
private const val CALENDAR_REFRESH_MS = 5 * 60_000L

@Composable
fun DagcirkelApp() {
    val context = LocalContext.current
    val now by rememberNow()

    // Toestemming om de agenda te lezen.
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    // Pas na de agenda-vraag om locatie vragen, zodat er niet twee vragen tegelijk komen.
    var calendarAsked by rememberSaveable { mutableStateOf(hasPermission) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
        calendarAsked = true
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.READ_CALENDAR)
    }

    // Lesherinneringen (trillen voor het einde van de les) klaarzetten zodra we de agenda mogen lezen.
    LaunchedEffect(hasPermission) {
        if (hasPermission) LessonReminders.start(context)
    }

    // Locatie: om de app automatisch te openen als je op school aankomt.
    SchoolLocationPermissions(ready = calendarAsked)

    // Agenda opnieuw lezen bij openen van de app en elke paar minuten.
    var refreshKey by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refreshKey++
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(CALENDAR_REFRESH_MS)
            refreshKey++
        }
    }

    val today = now.toLocalDate()
    val calendarEvents by produceState<List<AgendaEvent>?>(null, hasPermission, refreshKey, today) {
        value = if (hasPermission) {
            withContext(Dispatchers.IO) { CalendarRepository.loadDay(context, today) }
        } else {
            null
        }
    }

    // Zonder toestemming tonen we de voorbeeld-afspraken.
    val isSample = !hasPermission
    val events = if (isSample) sampleEvents else calendarEvents.orEmpty()

    DagcirkelScreen(
        events = events,
        now = now,
        isSample = isSample,
        onRequestPermission = { permissionLauncher.launch(Manifest.permission.READ_CALENDAR) },
        onLongPress = { LessonReminders.vibrate(context) },
    )
}

/**
 * Vraagt (eenmalig per keer dat de app opent) om locatie op de achtergrond en meldingen,
 * en zet daarna de geofence rond school klaar.
 * Android vraagt "altijd toestaan" voor achtergrondlocatie in een aparte, tweede stap.
 */
@Composable
private fun SchoolLocationPermissions(ready: Boolean) {
    if (!SchoolLocation.isConfigured) return
    val context = LocalContext.current
    var asked by rememberSaveable { mutableStateOf(false) }

    val backgroundLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { SchoolLocation.register(context) }

    val foregroundLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }

    LaunchedEffect(ready) {
        if (!ready || asked) return@LaunchedEffect
        asked = true
        if (SchoolLocation.hasLocationPermissions(context)) {
            SchoolLocation.register(context)
        } else {
            val wanted = buildList {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            foregroundLauncher.launch(wanted.toTypedArray())
        }
    }
}

@Composable
fun DagcirkelScreen(
    events: List<AgendaEvent>,
    now: LocalDateTime,
    isSample: Boolean,
    onRequestPermission: () -> Unit = {},
    onLongPress: () -> Unit = {},
) {
    MaterialTheme {
        val nowMinute = now.hour * 60 + now.minute
        var selected by remember(events) { mutableIntStateOf(defaultSelection(events, nowMinute)) }
        var rotaryAccumulator by remember { mutableFloatStateOf(0f) }
        val focusRequester = remember { FocusRequester() }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                // Draaiknop (of draaiende rand): door de afspraken bladeren.
                .onRotaryScrollEvent { event ->
                    if (events.isEmpty()) return@onRotaryScrollEvent false
                    rotaryAccumulator += event.verticalScrollPixels
                    val step = 60f
                    while (rotaryAccumulator > step) {
                        selected = (selected + 1) % events.size
                        rotaryAccumulator -= step
                    }
                    while (rotaryAccumulator < -step) {
                        selected = (selected - 1 + events.size) % events.size
                        rotaryAccumulator += step
                    }
                    true
                }
                .focusRequester(focusRequester)
                .focusable()
                // Tikken op een afspraak selecteert die; tikken ergens anders gaat naar de volgende.
                .pointerInput(events, isSample) {
                    detectTapGestures(
                        // Lang indrukken: test de trilling van de lesherinnering.
                        onLongPress = { onLongPress() },
                    ) { pos ->
                        if (isSample) onRequestPermission()
                        if (events.isEmpty()) return@detectTapGestures
                        val dx = pos.x - size.width / 2f
                        val dy = pos.y - size.height / 2f
                        val degrees = (Math.toDegrees(atan2(dy, dx).toDouble()) + 90.0 + 360.0) % 360.0
                        val minute = (degrees / 360.0 * 24 * 60).toInt()
                        val hit = events.indexOfFirst { it.contains(minute) }
                        selected = if (hit >= 0) hit else (selected + 1) % events.size
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val dialSize = if (maxWidth < maxHeight) maxWidth else maxHeight

            AgendaDial(
                events = events,
                nowMinute = nowMinute,
                selectedIndex = selected,
                modifier = Modifier.fillMaxSize(),
            )

            // Datum in de bovenste helft, met daaronder het lesuur volgens het rooster.
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = dialSize * 0.27f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = now.format(dateFormat).replace(".", ""),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Lesrooster.statusOp(now)?.let { status ->
                    Text(text = status, color = Color(0xFFFFD54F), fontSize = 10.sp)
                }
            }

            // Geselecteerde afspraak in de onderste helft.
            EventInfo(
                event = events.getOrNull(selected),
                isSample = isSample,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = dialSize * 0.25f)
                    .fillMaxWidth(0.55f),
            )

            ClockHands(
                hour = now.hour,
                minute = now.minute,
                second = now.second,
                modifier = Modifier.fillMaxSize(),
            )
        }

        LaunchedEffect(Unit) { focusRequester.requestFocus() }
    }
}

@Composable
private fun EventInfo(event: AgendaEvent?, isSample: Boolean, modifier: Modifier = Modifier) {
    val grey = Color(0xFFBDBDBD)
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        val lesson = event?.lesson
        when {
            event == null -> Text(
                text = "Geen afspraken",
                color = grey,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )

            lesson != null -> {
                // Les: vak groot, daaronder lokaal en klassen, dan lesuur en tijd.
                Text(
                    text = lesson.subject,
                    color = event.color,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val roomAndGroups = listOfNotNull(lesson.room?.let { "lokaal $it" }, lesson.groups)
                    .joinToString(" · ")
                if (roomAndGroups.isNotEmpty()) {
                    Text(
                        text = roomAndGroups,
                        color = Color.White,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                val time = listOfNotNull(event.lesuur?.let { "${it}e uur" }, event.timeRange)
                    .joinToString(" · ")
                Text(text = time, color = grey, fontSize = 10.sp)
            }

            else -> {
                Text(
                    text = event.title,
                    color = event.color,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Text(text = event.timeRange, color = grey, fontSize = 11.sp)
            }
        }
        if (isSample) {
            Text(
                text = "voorbeeld · tik voor agenda",
                color = Color(0xFF757575),
                fontSize = 9.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** Huidige tijd, ververst elke 5 seconden zodat de minutenwijzer soepel meeloopt. */
@Composable
private fun rememberNow() = produceState(LocalDateTime.now()) {
    while (true) {
        value = LocalDateTime.now()
        delay(5_000)
    }
}

/** Kies de afspraak die nu bezig is, anders de eerstvolgende, anders de eerste. */
private fun defaultSelection(events: List<AgendaEvent>, now: Int): Int {
    val current = events.indexOfFirst { it.contains(now) }
    if (current >= 0) return current
    val next = events.indexOfFirst { it.startMinute > now }
    return if (next >= 0) next else 0
}

@Preview(device = WearDevices.LARGE_ROUND, showSystemUi = true)
@Composable
private fun DagcirkelPreview() {
    DagcirkelScreen(
        events = sampleEvents,
        now = LocalDateTime.of(2026, 12, 13, 10, 10, 0),
        isSample = true,
    )
}
