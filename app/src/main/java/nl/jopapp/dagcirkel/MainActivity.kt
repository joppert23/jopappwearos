package nl.jopapp.dagcirkel

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.tooling.preview.devices.WearDevices
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.coroutines.delay
import java.time.LocalTime
import kotlin.math.atan2

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DagcirkelApp() }
    }
}

@Composable
fun DagcirkelApp(events: List<AgendaEvent> = sampleEvents) {
    MaterialTheme {
        val now by rememberMinuteOfDay()
        var selected by remember { mutableIntStateOf(defaultSelection(events, now)) }
        var rotaryAccumulator by remember { mutableFloatStateOf(0f) }
        val focusRequester = remember { FocusRequester() }

        Box(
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
                .pointerInput(events) {
                    detectTapGestures { pos ->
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
            AgendaDial(
                events = events,
                nowMinute = now,
                selectedIndex = selected,
                modifier = Modifier.fillMaxSize(),
            )
            CenterInfo(events.getOrNull(selected), now)
        }

        LaunchedEffect(Unit) { focusRequester.requestFocus() }
    }
}

@Composable
private fun CenterInfo(event: AgendaEvent?, now: Int) {
    Column(
        modifier = Modifier
            .fillMaxWidth(0.5f)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = formatMinute(now),
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
        )
        if (event != null) {
            Text(
                text = event.title,
                color = event.color,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Text(
                text = event.timeRange,
                color = Color(0xFFBDBDBD),
                fontSize = 11.sp,
            )
        } else {
            Text(text = "Geen afspraken", color = Color(0xFFBDBDBD), fontSize = 12.sp)
        }
    }
}

/** Huidige minuut van de dag, ververst elke 30 seconden. */
@Composable
private fun rememberMinuteOfDay(): State<Int> = produceState(currentMinuteOfDay()) {
    while (true) {
        value = currentMinuteOfDay()
        delay(30_000)
    }
}

private fun currentMinuteOfDay(): Int = LocalTime.now().let { it.hour * 60 + it.minute }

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
    DagcirkelApp()
}
