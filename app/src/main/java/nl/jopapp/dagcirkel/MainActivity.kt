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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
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

/** Hoeveel dagen vooruit je met de draaiknop door je afspraken kunt bladeren. */
private const val DAYS_AHEAD = 14

/** Na hoeveel milliseconden zonder draaien of tikken de app terugspringt naar nu. */
private const val RETURN_TO_NOW_MS = 2_000L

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
    // Bij openen springt de selectie ook terug naar "nu".
    var refreshKey by remember { mutableIntStateOf(0) }
    var resumeCount by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refreshKey++
        resumeCount++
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
            withContext(Dispatchers.IO) { CalendarRepository.loadDays(context, today, DAYS_AHEAD) }
        } else {
            null
        }
    }

    // Zonder toestemming tonen we de voorbeeld-afspraken.
    val isSample = !hasPermission
    val events = if (isSample) sampleEvents(today) else calendarEvents.orEmpty()

    DagcirkelScreen(
        events = events,
        now = now,
        isSample = isSample,
        resetKey = resumeCount,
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
    resetKey: Int = 0,
    onRequestPermission: () -> Unit = {},
    onLongPress: () -> Unit = {},
) {
    MaterialTheme {
        val today = now.toLocalDate()
        val nowMinute = now.hour * 60 + now.minute

        // De gekozen afspraak, onthouden als sleutel zodat hij blijft staan als de agenda
        // opnieuw wordt gelezen. Null = de afspraak van "nu".
        var selectedKey by remember(resetKey) { mutableStateOf<String?>(null) }
        val selected = events.indexOfFirst { it.key == selectedKey }
            .takeIf { it >= 0 } ?: defaultSelection(events, today, nowMinute)
        fun select(index: Int) {
            selectedKey = events.getOrNull(index.coerceIn(0, events.lastIndex))?.key
        }
        // Na even niets doen springt hij vanzelf terug naar nu. Elke keer draaien of tikken
        // start de wachttijd opnieuw, dus tijdens het bladeren gebeurt het niet.
        LaunchedEffect(selectedKey) {
            if (selectedKey != null) {
                delay(RETURN_TO_NOW_MS)
                selectedKey = null
            }
        }

        // De ring toont de dag van de gekozen afspraak.
        val selectedEvent = events.getOrNull(selected)
        val shownDay = selectedEvent?.date ?: today
        val isToday = shownDay == today
        val dayEvents = events.filter { it.date == shownDay }
        val windowStart = ringWindowStart(dayEvents, selectedEvent, if (isToday) nowMinute else null)

        var rotaryAccumulator by remember { mutableFloatStateOf(0f) }
        val focusRequester = remember { FocusRequester() }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                // Draaiknop (of draaiende rand): naar de vorige/volgende afspraak, ook op andere dagen.
                .onRotaryScrollEvent { event ->
                    if (events.isEmpty()) return@onRotaryScrollEvent false
                    rotaryAccumulator += event.verticalScrollPixels
                    val step = 60f
                    var index = selected
                    while (rotaryAccumulator > step) {
                        index++
                        rotaryAccumulator -= step
                    }
                    while (rotaryAccumulator < -step) {
                        index--
                        rotaryAccumulator += step
                    }
                    if (index != selected) select(index)
                    true
                }
                .focusRequester(focusRequester)
                .focusable()
                .pointerInput(events, isSample, shownDay, windowStart) {
                    detectTapGestures(
                        // Lang indrukken: test de trilling van de lesherinnering.
                        onLongPress = { onLongPress() },
                    ) { pos ->
                        if (isSample) onRequestPermission()
                        val dx = pos.x - size.width / 2f
                        val dy = pos.y - size.height / 2f
                        // Tik in het midden: terug naar nu.
                        val distance = kotlin.math.sqrt(dx * dx + dy * dy)
                        if (distance < size.width * 0.3f) {
                            selectedKey = null
                            return@detectTapGestures
                        }
                        // Tik op de ring: die afspraak van de getoonde dag kiezen.
                        val degrees = (Math.toDegrees(atan2(dy, dx).toDouble()) + 90.0 + 360.0) % 360.0
                        val clockMinute = (degrees / 360.0 * MINUTES_PER_TURN).toInt()
                        // De ring is 12 uur: neem het tijdstip dat in het getoonde venster valt.
                        val minute = windowStart + (clockMinute - windowStart).mod(MINUTES_PER_TURN)
                        val hit = dayEvents.firstOrNull { it.contains(minute) }
                        if (hit != null) selectedKey = hit.key
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val dialSize = if (maxWidth < maxHeight) maxWidth else maxHeight

            AgendaDial(
                events = dayEvents,
                nowMinute = if (isToday) nowMinute else null,
                selectedIndex = dayEvents.indexOf(selectedEvent),
                windowStart = windowStart,
                modifier = Modifier.fillMaxSize(),
            )

            // Bovenin: dag, datum en week van de getoonde dag, met daaronder het lesuur
            // (vandaag) of hoe ver die dag weg is (andere dag).
            val dayColor = if (isToday) Color.White else Color(0xFF4FC3F7)
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = dialSize * 0.27f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "${shownDay.format(dateFormat).replace(".", "")} · wk ${shownDay.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}",
                    color = dayColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                val subline = if (isToday) Lesrooster.statusOp(now) else relativeDay(today, shownDay)
                subline?.let {
                    Text(
                        text = it,
                        color = if (isToday) Color(0xFFFFD54F) else dayColor,
                        fontSize = 10.sp,
                    )
                }
            }

            // Geselecteerde afspraak in de onderste helft.
            EventInfo(
                event = selectedEvent,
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

/** "morgen", "over 3 dagen", "gisteren" … voor een andere dag dan vandaag. */
private fun relativeDay(today: LocalDate, day: LocalDate): String {
    val diff = ChronoUnit.DAYS.between(today, day)
    return when {
        diff == 1L -> "morgen"
        diff == -1L -> "gisteren"
        diff > 1L -> "over $diff dagen"
        else -> "${-diff} dagen geleden"
    }
}

/**
 * Kies de afspraak die nu bezig is, anders de eerstvolgende (ook op een latere dag),
 * anders de laatste.
 */
private fun defaultSelection(events: List<AgendaEvent>, today: LocalDate, nowMinute: Int): Int {
    if (events.isEmpty()) return -1
    val current = events.indexOfFirst { it.date == today && it.contains(nowMinute) }
    if (current >= 0) return current
    val next = events.indexOfFirst {
        it.date > today || (it.date == today && it.startMinute > nowMinute)
    }
    return if (next >= 0) next else events.lastIndex
}

/** Hoeveel minuten van een lopende afspraak nog op de ring blijven staan. */
private const val MAX_LOOK_BACK = 2 * 60

/**
 * Vanaf welke minuut van de dag de ring 12 uur laat zien: vandaag vanaf nu ([nowMinute]), op een
 * andere dag (null) vanaf de eerste afspraak. Het venster schuift op als de gekozen afspraak er
 * anders niet in past, zodat die altijd zichtbaar is.
 */
private fun ringWindowStart(dayEvents: List<AgendaEvent>, selected: AgendaEvent?, nowMinute: Int?): Int {
    val base = nowMinute ?: dayEvents.minOfOrNull { it.startMinute } ?: 0
    return when {
        selected == null -> base
        // Bezig: laat ook het begin zien, maar bij een lange afspraak niet te ver terug.
        nowMinute != null && selected.contains(nowMinute) ->
            maxOf(selected.startMinute, nowMinute - MAX_LOOK_BACK)
        selected.startMinute < base -> selected.startMinute
        selected.endMinute > base + MINUTES_PER_TURN ->
            minOf(selected.startMinute, selected.endMinute - MINUTES_PER_TURN)
        else -> base
    }
}

@Preview(device = WearDevices.LARGE_ROUND, showSystemUi = true)
@Composable
private fun DagcirkelPreview() {
    val now = LocalDateTime.of(2026, 12, 16, 10, 10, 0)
    DagcirkelScreen(
        events = sampleEvents(now.toLocalDate()),
        now = now,
        isSample = true,
    )
}
