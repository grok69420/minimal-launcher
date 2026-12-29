package com.abhi.politico.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.abhi.politico.data.Step
import com.abhi.politico.data.niceDate
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Where each dot sits, from 0 to 1, in proportion to the days between the dates. Null if a date is missing. */
fun scaled(steps: List<Step>): List<Float>? {
    val days = steps.map { s -> runCatching { LocalDate.parse(s.date) }.getOrNull() ?: return null }
    if (days.size < 2) return null
    val span = ChronoUnit.DAYS.between(days.first(), days.last())
    if (span <= 0 || days.zipWithNext().any { (a, b) -> b < a }) return null
    return days.map { ChronoUnit.DAYS.between(days.first(), it).toFloat() / span }
}

/**
 * A bill's dates drawn to scale. Names sit above and below in turn. Where they would touch, as with big text or
 * two steps on one day, the same dates become a plain list instead.
 */
@Composable
fun Timeline(steps: List<Step>, text: Color, small: Color, current: Color, rule: Color, modifier: Modifier = Modifier) {
    if (steps.isEmpty()) return
    val spoken = steps.joinToString(", ") { "${it.name} ${niceDate(it.date) ?: "date not known"}" }
    BoxWithConstraints(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }) {
        val measure = rememberTextMeasurer(); val d = LocalDensity.current
        val name = Type.body.copy(fontWeight = FontWeight.Bold); val under = Type.small
        val width = constraints.maxWidth.toFloat()
        val spots = remember(steps, d, width) {
            val at = scaled(steps) ?: return@remember null
            val dot = with(d) { 16.dp.toPx() }; val gap = with(d) { 8.dp.toPx() }
            val xs = at.map { it * (width - dot) }
            if (xs.zipWithNext().any { (a, b) -> b - a < dot + gap / 2 }) return@remember null
            val labels = steps.map { measure.measure(it.name, name) to measure.measure(niceDate(it.date).orEmpty(), under) }
            val w = labels.map { (a, b) -> maxOf(a.size.width, b.size.width).toFloat() }
            val left = xs.mapIndexed { i, x -> if (i == steps.lastIndex) width - w[i] else x }
            val touching = left.indices.any { i -> left[i] < 0 || left[i] + w[i] > width || (i + 2 < steps.size && left[i] + w[i] + gap > left[i + 2]) }
            if (touching) null else Triple(xs, left, labels)
        }
        if (spots != null) {
            val (xs, left, labels) = spots
            val tall = labels.maxOf { (a, b) -> a.size.height + b.size.height }
            val h = with(d) { (tall * 2).toDp() + 16.dp + 20.dp }
            Box(Modifier.fillMaxWidth().height(h).drawBehind {
                val dot = 16.dp.toPx(); val mid = tall + 10.dp.toPx() + dot / 2
                drawRect(rule, Offset(dot / 2, mid - 3.dp.toPx()), Size(size.width - dot, 6.dp.toPx()))
                steps.forEachIndexed { i, _ ->
                    val last = i == steps.lastIndex; val c = if (last) current else text
                    drawCircle(c, dot / 2, Offset(xs[i] + dot / 2, mid))
                    val (a, b) = labels[i]; val top = if (i % 2 == 0) 0f else mid + dot / 2 + 10.dp.toPx()
                    val right = if (last) size.width else null
                    drawText(a, c, Offset(right?.minus(a.size.width) ?: left[i], top))
                    drawText(b, small, Offset(right?.minus(b.size.width) ?: left[i], top + a.size.height))
                }
            })
        } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            steps.forEachIndexed { i, s ->
                val c = if (i == steps.lastIndex) current else text
                Row(verticalAlignment = Alignment.Top) {
                    Dot(c, Modifier.padding(top = 4.dp))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(s.name, style = name, color = c)
                        Text(niceDate(s.date) ?: "Date not known", style = under, color = small)
                    }
                }
            }
        }
    }
}
