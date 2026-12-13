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

private const val MINUTES_PER_DAY = 24 * 60

/** Hoek in graden voor een minuut, met 00:00 bovenaan en met de klok mee. */
private fun angleFor(minute: Int): Float = minute / MINUTES_PER_DAY.toFloat() * 360f - 90f

/**
 * Een 24-uursklok: elke afspraak is een gekleurde boog op de ring,
 * de witte wijzer geeft de huidige tijd aan.
 */
@Composable
fun AgendaDial(
    events: List<AgendaEvent>,
    nowMinute: Int,
    selectedIndex: Int,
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
            val start = event.startMinute.coerceIn(0, MINUTES_PER_DAY)
            val end = event.endMinute.coerceIn(0, MINUTES_PER_DAY)
            if (end <= start) return@forEachIndexed
            val isSelected = index == selectedIndex
            drawArc(
                color = event.color.copy(alpha = if (isSelected) 1f else 0.5f),
                startAngle = angleFor(start),
                sweepAngle = (end - start) / MINUTES_PER_DAY.toFloat() * 360f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = if (isSelected) ringWidth * 1.15f else ringWidth),
            )
        }

        // Uurstreepjes over de ring heen.
        for (hour in 0 until 24) {
            val major = hour % 6 == 0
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

        // Labels 0, 6, 12 en 18 binnen de ring.
        val labelRadius = radius - ringWidth / 2f - size.minDimension * 0.06f
        listOf(0, 6, 12, 18).forEach { hour ->
            val layout = textMeasurer.measure(hour.toString(), labelStyle)
            val p = pointOnCircle(hour * 60, labelRadius)
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    p.x - layout.size.width / 2f,
                    p.y - layout.size.height / 2f,
                ),
            )
        }

        // Wijzer voor de huidige tijd.
        val handInner = radius - ringWidth / 2f - size.minDimension * 0.025f
        val handOuter = radius + ringWidth / 2f + margin / 2f
        drawRadialLine(nowMinute, handInner, handOuter, Color.White, ringWidth * 0.18f, StrokeCap.Round)
        drawCircle(Color.White, radius = ringWidth * 0.16f, center = pointOnCircle(nowMinute, handInner))
    }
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
