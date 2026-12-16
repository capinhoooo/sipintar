package com.example.sipintar.ui.components

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val indonesian: Locale = Locale.forLanguageTag("id-ID")
private val dayMonth = DateTimeFormatter.ofPattern("d MMM", indonesian)
private val fullDate = DateTimeFormatter.ofPattern("EEEE, d MMMM", indonesian)

fun relativeTime(iso: String): String {
    val instant = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
    val d = Duration.between(instant, Instant.now())
    return when {
        d.toMinutes() < 1 -> "baru saja"
        d.toMinutes() < 60 -> "${d.toMinutes()} menit lalu"
        d.toHours() < 24 -> "${d.toHours()} jam lalu"
        d.toDays() < 7 -> "${d.toDays()} hari lalu"
        else -> dayMonth.format(instant.atZone(ZoneId.systemDefault()))
    }
}

fun todayLong(): String = fullDate.format(LocalDate.now()).replaceFirstChar { it.uppercase() }

/** Single-letter weekday label (S, S, R, K, J, S, M) for the streak strip. */
fun weekdayInitial(date: String): String = runCatching {
    LocalDate.parse(date).dayOfWeek.getDisplayName(TextStyle.SHORT, indonesian).take(3)
}.getOrDefault("")

fun isToday(date: String): Boolean = runCatching { LocalDate.parse(date) == LocalDate.now() }.getOrDefault(false)

fun greeting(): String = when (java.time.LocalTime.now().hour) {
    in 4..10 -> "Selamat pagi"
    in 11..14 -> "Selamat siang"
    in 15..17 -> "Selamat sore"
    else -> "Selamat malam"
}
