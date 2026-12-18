package nl.jopapp.dagcirkel

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/** Eén rondje op de ring is 12 uur, net als bij de kleine wijzer. */
const val MINUTES_PER_TURN = 12 * 60

/** Hoek in graden voor een minuut van de dag, met 12 uur bovenaan en met de klok mee. */
private fun angleFor(minute: Int): Float =
    (minute % MINUTES_PER_TURN) / MINUTES_PER_TURN.toFloat() * 360f - 90f

/**
 * Een 12-uursring, gelijk met de klokwijzers: elke afspraak is een gekleurde boog, de witte
 * markering laat zien hoe laat het nu is ([nowMinute] is null als de ring een andere dag toont).
 * Alleen de 12 uur vanaf [windowStart] (minuut van de dag) worden getekend, zodat ochtend en
 * avond niet over elkaar heen vallen. Binnenin staan 12, 3, 6 en 9.
 */
@Composable
fun AgendaDial(
    events: List<AgendaEvent>,
    nowMinute: Int?,
    selectedIndex: Int,
    windowStart: Int,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = Color(0xFF9E9E9E), fontSize = 11.sp)

    Canvas(modifier = modifier) {
        val ringWidth = size.minDimension * 0.11f
        val margin = size.minDimension * 0.02f
        val radius = size.minDimension / 2f - ringWidth / 2f - margin
        val arcTopLeft = Offset(center.x - radius, center.y - radius)
        val arcSize = Size(radius * 2, radius * 2)

        // Lege ring als achtergrond.
        drawCircle(
            color = Color(0xFF212121),
            radius = radius,
            style = Stroke(width = ringWidth),
        )

        // Afspraken als bogen. De geselecteerde is fel, de rest wat gedimd.
        events.forEachIndexed { index, event ->
            val start = maxOf(event.startMinute, windowStart)
            val end = minOf(event.endMinute, windowStart + MINUTES_PER_TURN)
            if (end <= start) return@forEachIndexed
            val isSelected = index == selectedIndex
            drawArc(
                color = event.color.copy(alpha = if (isSelected) 1f else 0.5f),
                startAngle = angleFor(start),
                sweepAngle = (end - start) / MINUTES_PER_TURN.toFloat() * 360f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = if (isSelected) ringWidth * 1.15f else ringWidth),
            )
        }

        // Uurstreepjes over de ring heen.
        for (hour in 0 until 12) {
            val major = hour % 3 == 0
            val length = if (major) ringWidth else ringWidth * 0.35f
            val outer = radius + ringWidth / 2f
            drawRadialLine(
                minute = hour * 60,
                from = outer - length,
                to = outer,
                color = Color.Black,
                width = if (major) 3f else 2f,
            )
        }

        // Klokgetallen 12, 3, 6 en 9.
        val labelRadius = radius - ringWidth / 2f - size.minDimension * 0.06f
        listOf(0 to "12", 3 to "3", 6 to "6", 9 to "9").forEach { (hour, label) ->
            val layout = textMeasurer.measure(label, labelStyle)
            val p = pointOnCircle(hour * 60, labelRadius)
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    p.x - layout.size.width / 2f,
                    p.y - layout.size.height / 2f,
                ),
            )
        }

        // Markering op de ring: zo laat is het nu (alleen als de ring vandaag toont).
        if (nowMinute == null) return@Canvas
        val markInner = radius - ringWidth / 2f - size.minDimension * 0.015f
        val markOuter = radius + ringWidth / 2f + margin / 2f
        drawRadialLine(nowMinute, markInner, markOuter, Color.White, ringWidth * 0.18f, StrokeCap.Round)
    }
}

/**
 * Klokwijzers vanuit het midden, zoals op een gewone klok:
 * de kleine (uur)wijzer draait twee keer per dag rond (12 uur),
 * de grote (minuten)wijzer één keer per uur.
 * De ring eromheen gebruikt dezelfde 12-uursverdeling als de kleine wijzer.
 */
@Composable
fun ClockHands(
    hour: Int,
    minute: Int,
    second: Int,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val d = size.minDimension
        val ringWidth = d * 0.11f
        val innerRadius = d / 2f - ringWidth - d * 0.02f

        val halfDayFraction = ((hour % 12) * 3600 + minute * 60 + second) / 43_200f
        val hourAngle = halfDayFraction * 360f - 90f
        val minuteAngle = (minute * 60 + second) / 3600f * 360f - 90f

        drawHand(hourAngle, length = innerRadius * 0.6f, width = d * 0.035f)
        drawHand(minuteAngle, length = innerRadius * 0.92f, width = d * 0.02f)

        // Asje in het midden.
        drawCircle(Color.Black, radius = d * 0.03f)
        drawCircle(Color.White, radius = d * 0.022f)
        drawCircle(Color.Black, radius = d * 0.008f)
    }
}

private fun DrawScope.drawHand(angleDegrees: Float, length: Float, width: Float) {
    val rad = Math.toRadians(angleDegrees.toDouble())
    val dir = Offset(cos(rad).toFloat(), sin(rad).toFloat())
    val start = center - dir * (length * 0.12f) // klein staartje aan de andere kant
    val end = center + dir * length
    // Donkere rand eronder, zodat de wijzer ook over tekst en gekleurde bogen leesbaar blijft.
    drawLine(Color.Black, start, end, strokeWidth = width + 4f, cap = StrokeCap.Round)
    drawLine(Color.White, start, end, strokeWidth = width, cap = StrokeCap.Round)
}

private fun DrawScope.pointOnCircle(minute: Int, r: Float): Offset {
    val rad = Math.toRadians(angleFor(minute).toDouble())
    return Offset(center.x + r * cos(rad).toFloat(), center.y + r * sin(rad).toFloat())
}

private fun DrawScope.drawRadialLine(
    minute: Int,
    from: Float,
    to: Float,
    color: Color,
    width: Float,
    cap: StrokeCap = StrokeCap.Butt,
) {
    drawLine(
        color = color,
        start = pointOnCircle(minute, from),
        end = pointOnCircle(minute, to),
        strokeWidth = width,
        cap = cap,
    )
}
