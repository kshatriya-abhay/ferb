package dev.abhay.assistant.tools

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * The two-time reader for changing an alarm or an event ([ChangeEvent], [ChangeAlarm]): a request
 * says which one ("my 7 am alarm", "tomorrow's lunch with Priya") and what it becomes ("to 7:30",
 * "back by an hour"), or that it goes ("cancel"). Ferb reads both from the request, as it reads
 * every time (DateGate); Needle 3's arguments only pick the tool. English splits at the last "to"
 * that says a day or time; Hinglish at "se" ("6 baje se 6:30 kar do"), at "ko" ("dentist ko Friday
 * pe kar do"), or at the time just before "kar do" ("kal ki meeting 4 baje kar do").
 */
object ChangeWords {
    /** What a request asks: [what] names the alarm or event; [to] the new day or time, or [shiftMinutes] later (or earlier); or [cancel]. */
    data class Change(val what: String, val to: String? = null, val shiftMinutes: Int? = null, val cancel: Boolean = false)

    /** A day and a time said about the old one; [sure]: the time's am or pm was said, not guessed. */
    data class When(val day: LocalDate?, val time: LocalTime?, val sure: Boolean = true)

    private val CANCEL = """cancel|delete|remove|turn off|switch off|call off|hatao|hata|band"""
    private val LEAD_CANCEL = Regex("""^(?:please\s+)?(?:$CANCEL)\s+""")
    private val TAIL_CANCEL = Regex("""\s+(?:$CANCEL)(?:\s+(?:kar do|karo|kardo|kar dena|kar dijiye|do|dena|dijiye))?$""")
    private val LEAD_MOVE = Regex("""^(?:please\s+)?(?:move|reschedule|postpone|prepone|push|shift|change|bring|put|make|delay)\s+""")
    private val SHIFT = Regex("""\s+(?:(back|forward|ahead|later|earlier)\s+)?by\s+(.+)$""")
    private val KAR_DO = Regex("""\s+(?:(?:pe|par|ko)\s+)?(?:(?:shift|move|change)\s+)?(?:kar do|karo|kardo|kar dena|kar dijiye)$""")
    private val SAYS_WHEN = Regex(
        """\d|\b(?:today|tomorrow|tonight|yesterday|mon|tue|tues|wed|thu|thurs|fri|sat|sun|monday|tuesday|wednesday|thursday|friday|saturday|sunday|""" +
            """next week|noon|midnight|morning|afternoon|evening|night|kal|parso|aaj|somvar|mangalvar|budhvar|guruvar|shukravar|shanivar|ravivar)\b"""
    )
    /** Words a Hinglish time is made of, read from the end back to the thing it changes. */
    private val TIME_WORD = Regex(
        """\d{1,2}(?:[:.]\d{2})?|baje|bje|am|pm|subah|shaam|sham|raat|dopahar|kal|parso|aaj|""" +
            """somvar|mangalvar|budhvar|guruvar|shukravar|shanivar|ravivar|monday|tuesday|wednesday|thursday|friday|saturday|sunday"""
    )

    fun read(request: String): Change {
        val t = request.trim().lowercase().replace(Regex("""\s+"""), " ").trimEnd('.', '?', '!').trim()
        // Cancelling: the verb at the start (English) or the end (Hinglish).
        if (Regex("""(?<![a-z])(?:$CANCEL)(?![a-z])""").containsMatchIn(t)) {
            return Change(t.replace(LEAD_CANCEL, "").replace(TAIL_CANCEL, "").trim(), cancel = true)
        }
        val moving = t.replace(LEAD_MOVE, "")
        // Later or earlier "by" a length.
        SHIFT.find(moving)?.let { m ->
            DateGate.length(m.groupValues[2])?.let { seconds ->
                val earlier = m.groupValues[1] in setOf("forward", "ahead", "earlier") || t.startsWith("prepone") || t.startsWith("bring")
                return Change(moving.substring(0, m.range.first).trim(), shiftMinutes = (seconds / 60) * if (earlier) -1 else 1)
            }
        }
        // Hinglish: "… se …", "… ko …", or the time words before "kar do".
        KAR_DO.find(moving)?.let { m ->
            val rest = moving.substring(0, m.range.first).trim()
            for (at in listOf(" se ", " ko ")) {
                val i = rest.lastIndexOf(at)
                if (i > 0) return Change(rest.substring(0, i).trim(), rest.substring(i + at.length).trim())
            }
            val words = rest.split(' ')
            val n = words.asReversed().takeWhile { TIME_WORD.matches(it) }.size
            return if (n in 1 until words.size) Change(words.dropLast(n).joinToString(" "), words.takeLast(n).joinToString(" "))
            else Change(rest)
        }
        // English: the last "to" whose other side says when.
        var i = moving.lastIndexOf(" to ")
        while (i > 0) {
            val after = moving.substring(i + 4).trim()
            if (SAYS_WHEN.containsMatchIn(after)) return Change(moving.substring(0, i).trim(), after)
            i = moving.lastIndexOf(" to ", i - 1)
        }
        return Change(moving)
    }

    private val MERIDIEM = Regex("""\b(?:am|pm|a\.m\.|p\.m\.|morning|afternoon|evening|night|tonight|noon|midnight)\b""")
    private val BARE_HOUR = Regex("""^(?:at\s+)?(\d{1,2})(?:[:.](\d{2}))?(?:\s*(?:o'clock|baje|bje))?$""")
    /** A clock time, taken out before reading a day: "the 3 pm meeting" isn't on the 3rd. */
    private val CLOCK = Regex("""\b\d{1,2}(?:[:.]\d{2})?\s*(?:am|pm|a\.m\.|p\.m\.|o'clock|baje|bje)?(?![\w/])""")

    /** A day and a clock time [text] says; a time only when it has a number (not "lunch"'s own hour). */
    private fun said(text: String, now: LocalDateTime): Triple<LocalDate?, LocalTime?, Boolean> {
        val t = DateResolver.normalise(text)
        val read = dev.abhay.assistant.tools.When.read(t, now)
        val day = dev.abhay.assistant.tools.When.read(t.replace(CLOCK, " "), now).day
        val time = if (Regex("""\d""").containsMatchIn(t)) read.time ?: BARE_HOUR.find(t.trim())?.let {
            LocalTime.of(it.groupValues[1].toInt() % 24, it.groupValues[2].ifEmpty { "0" }.toInt() % 60)
        } else null
        return Triple(day, time, MERIDIEM.containsMatchIn(t))
    }

    /** What [what] says about the old event's day and time ("tomorrow's meeting", "the 3 pm meeting"). */
    fun old(what: String, now: LocalDateTime): When {
        val (day, time, meridiem) = said(what, now)
        return When(day, time, sure = time == null || meridiem)
    }

    /** The alarm [what] names, by its time; an hour without am or pm is its next ring. Null when it says no time. */
    fun alarm(what: String, now: LocalDateTime): LocalTime? {
        if (!Regex("""\d""").containsMatchIn(DateResolver.normalise(what))) return null
        return (DateResolver.resolve(what, DateResolver.Kind.Alarm, now) as? DateResolver.Resolved.At)?.at?.toLocalTime()
    }

    /**
     * When something at [old] moves to, by [change]: a day keeps its time, a time keeps its day, and
     * an hour without am or pm is the one nearer the old time. Null when the request says no new time.
     */
    fun moved(old: LocalDateTime, change: Change, now: LocalDateTime): LocalDateTime? {
        change.shiftMinutes?.let { return old.plusMinutes(it.toLong()) }
        val to = change.to ?: return null
        val (day, read, meridiem) = said(to, now)
        // When guesses am or pm itself; unsaid (and not a 24-hour "18:30"), it's the one nearer the old time.
        val time = read?.let { if (meridiem || Regex("""\b(?:1[3-9]|2[0-3])[:.]\d{2}""").containsMatchIn(to)) it else nearer(it, old.toLocalTime()) }
        if (day == null && time == null) return null
        return LocalDateTime.of(day ?: old.toLocalDate(), time ?: old.toLocalTime())
    }

    /** [time] in the morning or the afternoon, whichever is nearer [to]. */
    private fun nearer(time: LocalTime, to: LocalTime): LocalTime {
        val am = time.withHour(time.hour % 12)
        val pm = am.plusHours(12)
        fun gap(t: LocalTime) = Math.abs(t.toSecondOfDay() - to.toSecondOfDay())
        return if (gap(pm) < gap(am)) pm else am
    }

    private val NOT_A_NAME = setOf(
        "my", "the", "a", "an", "our", "this", "that", "next", "last", "on", "at", "in", "with", "from", "for", "of", "s", "to",
        "today", "tomorrow", "tonight", "yesterday", "morning", "afternoon", "evening", "night", "am", "pm",
        "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
        "meeting", "meetings", "event", "events", "appointment", "appointments", "calendar", "alarm", "alarms",
        "kal", "aaj", "parso", "baje", "bje", "wala", "wali", "wale", "ki", "ka", "ke", "ko", "se", "mera", "meri", "mere",
    )

    /** The words of [what] that name an event ("lunch", "priya"), without days, times and words any event has. */
    fun names(what: String): List<String> =
        Regex("""[a-z]+""").findAll(what.lowercase()).map { it.value }.filter { it !in NOT_A_NAME }.distinct().toList()
}
