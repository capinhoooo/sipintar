package com.example.sipintar.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sipintar.data.model.Progress
import com.example.sipintar.ui.theme.BeVietnamPro
import com.example.sipintar.ui.theme.Palette
import com.example.sipintar.ui.theme.SiTheme
import java.time.DayOfWeek
import java.time.LocalDate

enum class DayState { Active, Freeze, Missed, Future }

data class WeekDay(val date: LocalDate, val state: DayState, val today: Boolean)

private val initials = listOf("S", "S", "R", "K", "J", "S", "M")
private val dayNames = listOf("Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu")

/**
 * Monday..Sunday of the current week. Zero-XP days that sit between active days of the
 * current streak were covered by a freeze; progress has no per-day freeze flag.
 */
fun weekDays(p: Progress, today: LocalDate = LocalDate.now()): List<WeekDay> {
    val xp = p.week.mapNotNull { d -> runCatching { LocalDate.parse(d.date) to d.xp }.getOrNull() }.toMap()
    val frozen = mutableSetOf<LocalDate>()
    val pending = mutableListOf<LocalDate>()
    var remaining = p.streakCurrent
    var d = if (p.streakExtendedToday) today else today.minusDays(1)
    while (remaining > 0 && xp.containsKey(d)) {
        if ((xp[d] ?: 0) > 0) {
            remaining -= 1
            frozen += pending
            pending.clear()
        } else {
            pending += d
        }
        d = d.minusDays(1)
    }
    val monday = today.with(DayOfWeek.MONDAY)
    return (0..6).map { i ->
        val date = monday.plusDays(i.toLong())
        val state = when {
            (xp[date] ?: 0) > 0 -> DayState.Active
            date >= today -> DayState.Future
            date in frozen -> DayState.Freeze
            else -> DayState.Missed
        }
        WeekDay(date, state, date == today)
    }
}

/** Seven day dots, S S R K J S M. [checkMarks] swaps the flame for a check (streak screen). */
@Composable
fun WeekStreakStrip(
    days: List<WeekDay>,
    modifier: Modifier = Modifier,
    dot: Dp = 36.dp,
    checkMarks: Boolean = false,
    popDelayMs: Int = 300,
) {
    val c = SiTheme.colors
    val description = days.filter { it.state == DayState.Active }.joinToString { dayNames[it.date.dayOfWeek.value - 1] }
        .let { if (it.isEmpty()) "Minggu ini belum ada hari belajar" else "Minggu ini belajar: $it" } +
        days.filter { it.state == DayState.Freeze }.joinToString { dayNames[it.date.dayOfWeek.value - 1] }
            .let { if (it.isEmpty()) "" else ". Dilindungi pelindung streak: $it" }
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = description },
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        days.forEachIndexed { i, day ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    initials[i],
                    fontFamily = BeVietnamPro,
                    fontSize = 12.sp,
                    fontWeight = if (day.today) FontWeight.ExtraBold else FontWeight.SemiBold,
                    color = if (day.today) c.text else c.textMuted,
                )
                DayDot(day, dot, checkMarks, Modifier.popIn(popDelayMs + i * 60, from = 0.5f))
            }
        }
    }
}

@Composable
private fun DayDot(day: WeekDay, size: Dp, checkMarks: Boolean, modifier: Modifier) {
    val c = SiTheme.colors
    val iconSize = if (size >= 36.dp) 16.dp else 15.dp
    when (day.state) {
        DayState.Active -> {
            val halo by rememberLoop(1800, delayMs = 1200)
            val flicker by rememberWave(1400)
            Box(
                modifier
                    .size(size)
                    .drawBehind {
                        if (day.today) {
                            val spread = 10.dp.toPx() * halo
                            drawCircle(c.streak.copy(alpha = 0.45f * (1f - halo)), radius = this.size.minDimension / 2 + spread)
                        }
                    }
                    .background(c.streak, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (checkMarks) {
                    Icon(SiIcons.Check, null, tint = Palette.White, modifier = Modifier.size(iconSize))
                } else {
                    val s = if (day.today) 1f + 0.15f * flicker else 1f
                    Icon(SiIcons.Flame, null, tint = Palette.Cream, modifier = Modifier.size(iconSize).graphicsLayer { scaleX = s; scaleY = s })
                }
            }
        }
        DayState.Freeze -> Box(modifier.size(size).background(c.freezeTint, CircleShape), contentAlignment = Alignment.Center) {
            Icon(SiIcons.Snowflake, null, tint = c.freeze, modifier = Modifier.size(iconSize))
        }
        DayState.Missed -> Box(modifier.size(size).background(c.track, CircleShape))
        DayState.Future -> Box(
            modifier.size(size).drawBehind {
                val w = 2.dp.toPx()
                drawCircle(
                    if (day.today) c.textFaint else c.dashed,
                    radius = this.size.minDimension / 2 - w / 2,
                    style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.5.dp.toPx()))),
                )
            },
        )
    }
}
