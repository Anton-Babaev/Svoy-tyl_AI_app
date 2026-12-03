package ru.svoytil.agent.util

import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale

/** Форматирует ISO-дату события в читаемый вид: «2 декабря, 21:45». */
fun formatEventDateTime(iso: String): String {
    return try {
        val dt = LocalDateTime.parse(iso.take(19)) // YYYY-MM-DDTHH:MM:SS
        val month = dt.month.getDisplayName(TextStyle.FULL, Locale("ru"))
        "${dt.dayOfMonth} $month, ${dt.hour}:${dt.minute.toString().padStart(2, '0')}"
    } catch (e: Exception) {
        iso
    }
}
