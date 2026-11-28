package dev.abhay.assistant.chat

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The chat's day separators: "Today", "Yesterday", then the date in the phone's locale, above each new day's first message. */
object ChatDays {
    sealed interface Row<out T> {
        data class Day(val label: String) : Row<Nothing>
        data class Message<T>(val item: T) : Row<T>
    }

    /** [items], oldest first, with a [Row.Day] before each one whose day in [zone] differs from the one before it. */
    fun <T> rows(items: List<T>, at: (T) -> Long, zone: ZoneId, today: LocalDate, locale: Locale): List<Row<T>> {
        var day: LocalDate? = null
        return items.flatMap { item ->
            val d = Instant.ofEpochMilli(at(item)).atZone(zone).toLocalDate()
            if (d == day) listOf(Row.Message(item))
            else { day = d; listOf(Row.Day(label(d, today, locale)), Row.Message(item)) }
        }
    }

    fun label(day: LocalDate, today: LocalDate, locale: Locale): String = when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))
    }
}
