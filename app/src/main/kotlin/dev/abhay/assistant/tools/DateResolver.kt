package dev.abhay.assistant.tools

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/**
 * When a request means, worked out by Ferb from its words and the phone's clock (approach A of the
 * date and time work, 2026-10-24): no model, the rules in tool-check/datetime.txt's header. English,
 * and Hindi or Hinglish day and time words (kal, parso, agle shanivaar, subah saat baje, shaam 6
 * baje). [resolve] gives a moment (with a repeat), a day (the agenda), or [Resolved.Ask] when Ferb
 * should ask rather than guess. Needle 3's own reading of a date isn't used: it doesn't know the date.
 */
object DateResolver {
    enum class Kind { Reminder, Alarm, Event, Agenda }

    /** A repeat as said; [repeat], the reminders' own (weekdays only has none: reminders can't do it yet). */
    enum class Rule(val key: String, val repeat: dev.abhay.assistant.reminders.Repeat?) {
        Daily("daily", dev.abhay.assistant.reminders.Repeat.Daily), Weekdays("weekdays", null),
        Weekly("weekly", dev.abhay.assistant.reminders.Repeat.Weekly), Monthly("monthly", dev.abhay.assistant.reminders.Repeat.Monthly),
        Yearly("yearly", dev.abhay.assistant.reminders.Repeat.Yearly),
    }

    sealed interface Resolved {
        data class At(val at: LocalDateTime, val rule: Rule? = null) : Resolved
        data class Day(val day: LocalDate, val rule: Rule? = null) : Resolved
        data class Ask(val why: String) : Resolved
    }

    /** The parts of the day without a time, and what an hour said with them means. */
    private enum class Part(word: String, val pm: Boolean?) {
        Morning("morning", false), Afternoon("afternoon", true), Evening("evening", true), Night("night", null),
        // Meals, as When reads them: dinner at 7 is the evening's; lunch at 1 or at 11 as the clock reads it.
        Breakfast("breakfast", false), Lunch("lunch", null), Dinner("dinner", true);

        /** The time it means when no time is said ([DateWords.PART_TIMES]). */
        val default: LocalTime = DateWords.PART_TIMES.getValue(word)
    }

    private val DEFAULT_TIME: LocalTime = LocalTime.of(9, 0)

    fun resolve(text: String, kind: Kind, now: LocalDateTime): Resolved {
        val whole = normalise(text)
        // A time inside the words to send or write isn't the request's (0.3-beta.2; the date-blind
        // misses trp02, trp04, trp05): the request's own words, before what it says, when they say
        // when; a message with none has no time of its own.
        val own = if (kind == Kind.Agenda) null else own(whole)
        if (own != null && !saysWhen(own, now.toLocalDate()) && MESSAGE.containsMatchIn(whole)) return Resolved.Ask("When? The time is in the message")
        val t = own?.takeIf { saysWhen(it, now.toLocalDate()) } ?: whole
        val today = now.toLocalDate()
        val rule = rule(t)

        // "in 20 minutes", "in 2 hours", "in half an hour": exactly from now. "in 3 days" (narso): that day,
        // read as any day said is, so a bare hour takes the day's rules.
        val inDays = inLength(t)?.let { (seconds, days) ->
            if (days == null) return Resolved.At(now.plusSeconds(seconds.toLong()).withSecond(0).withNano(0), rule)
            days
        }

        // A weekend, or two weekdays ("Monday and Wednesday"): which day isn't one Ferb can pick.
        if (kind != Kind.Agenda) {
            if (Regex("""\bweekends?\b""").containsMatchIn(t)) return Resolved.Ask("Saturday or Sunday?")
            if (WEEKDAY.findAll(t).map { it.groupValues[1] }.toSet().size > 1) return Resolved.Ask("Which day?")
        }

        val day = inDays?.let { SaidDay(today.plusDays(it.toLong())) } ?: day(t, today)
        // A date said that doesn't exist (2026-02-30, 31/11): ask, never another day.
        if (day?.noSuchDate == true) return Resolved.Ask("That date doesn't exist")
        // Waking words make a bare hour the morning's ("wake me up at 8"; v2 of the set, 2026-10-24).
        val said = time(t)?.let { s -> if (s.bare && s.at != null && WAKE.containsMatchIn(t)) SaidTime(LocalTime.of(s.at.hour % 12, s.at.minute), false, s.part, s.midnight, s.thisPart) else s }

        if (kind == Kind.Agenda) {
            return Resolved.Day(day?.date ?: today)
        }

        // A repeat: its first time after now.
        if (rule != null) {
            val at = said?.let { clock(it, day != null && day.date != today) } ?: DEFAULT_TIME
            var first = (day?.date ?: today).atTime(at)
            fun fits(d: LocalDate) = when (rule) {
                Rule.Weekdays -> d.dayOfWeek != DayOfWeek.SATURDAY && d.dayOfWeek != DayOfWeek.SUNDAY
                Rule.Weekly -> day?.weekday == null || d.dayOfWeek == day.weekday
                else -> true
            }
            // Monthly on a day of the month: that day next month when it's passed ("every month on the 1st").
            if (rule == Rule.Monthly && day != null && day.weekday == null) {
                while (!first.isAfter(now)) first = first.plusMonths(1)
                return Resolved.At(first, rule)
            }
            // Yearly on a date: that date next year when it's passed ("every year on 5 March"). An
            // event with no time said is all day on it, as one that doesn't repeat.
            if (rule == Rule.Yearly && day != null && kind == Kind.Event && said == null) {
                var date = day.date
                while (date.isBefore(today)) date = date.plusYears(1)
                return Resolved.Day(date, rule)
            }
            if (rule == Rule.Yearly && day != null) {
                while (!first.isAfter(now)) first = first.plusYears(1)
                return Resolved.At(first, rule)
            }
            while (!first.isAfter(now) || !fits(first.toLocalDate())) first = first.plusDays(1)
            return Resolved.At(first, rule)
        }

        if (said == null && day == null) return Resolved.Ask(if (kind == Kind.Alarm) "When should the alarm ring?" else "When? Say a day or a time")
        // An alarm needs a clock time: "morning" alone isn't one ("my alarm didn't go off this morning").
        if (kind == Kind.Alarm && said?.at == null) return Resolved.Ask("What time should the alarm ring?")

        // A weekday said on that weekday: today while its time is ahead, else a week on ("this" and
        // bare ones; "next" is a week on already).
        if (day != null) {
            // A night hour from 12 to 4 after a day ("kal raat 1", "tomorrow night at 2"): the early hours
            // of that day or of the next? The user's decision (2026-11-16): ask, don't guess.
            if (!day.tonight && NIGHT_WORD.containsMatchIn(t) && said?.at != null && said.at.hour in 0..4) {
                val hour = if (said.at.hour == 0) 12 else said.at.hour
                return Resolved.Ask("$hour at night: the early hours of ${day.date.format(SHORT_DAY)}, or of ${day.date.plusDays(1).format(SHORT_DAY)}?")
            }
            // A bare hour today: the nearest half of the clock still ahead today, outside 00:00-04:59 ([nearest]).
            if (said != null && said.bare && said.at != null && day.date == today && day.later == null) {
                val ahead = nearest(said.at, now)?.takeIf { it.toLocalDate() == today }
                return ahead?.let { Resolved.At(it) } ?: Resolved.Ask("That time today has passed")
            }
            val otherDay = day.date != today || day.later != null
            val time = said?.let { if (kind == Kind.Alarm && otherDay) alarmClock(it) else clock(it, otherDay) } ?: day.tonight.takeIf { it }?.let { Part.Night.default }
            if (time == null) {
                // An event with a day and no time is all day, today included (the user's decision, 2026-11-17, review P2-77).
                if (kind == Kind.Event) return if (day.date.isBefore(today)) Resolved.Ask("That date has passed") else Resolved.Day(day.date)
                // No time: a later day at 09:00; today, ask.
                if (day.date == today && day.later == null) return Resolved.Ask("What time today?")
                val at = day.date.atTime(DEFAULT_TIME).let { if (day.later != null && !it.isAfter(now)) day.later.atTime(DEFAULT_TIME) else it }
                // A day already gone (a date with a past year): ask, never set it in the past.
                return if (at.isAfter(now)) Resolved.At(at) else Resolved.Ask("That date has passed")
            }
            var at = day.date.atTime(time)
            if (day.later != null && !at.isAfter(now)) at = day.later.atTime(time)
            // "midnight" on a day is the start of the next one.
            if (said?.midnight == true) at = day.date.plusDays(1).atStartOfDay()
            if (!at.isAfter(now)) return Resolved.Ask(if (day.tonight) "It's past tonight's time" else "That time today has passed")
            return Resolved.At(at)
        }

        // A time without a day: the next time it comes ("at 6" at 8 pm is 6 tomorrow morning).
        val s = said!!
        if (s.midnight) return Resolved.At(today.plusDays(1).atStartOfDay())
        if (s.thisPart && s.at != null) {
            val at = today.atTime(clock(s, false))
            return if (at.isAfter(now)) Resolved.At(at) else Resolved.Ask("That time today has passed")
        }
        if (s.bare && s.at != null) return nearest(s.at, now)?.let { Resolved.At(it) } ?: Resolved.Ask("When?")
        val candidates = candidates(s).map { today.atTime(it) }.flatMap { listOf(it, it.plusDays(1)) }.filter { it.isAfter(now) }
        return candidates.minOrNull()?.let { Resolved.At(it) } ?: Resolved.Ask("When?")
    }

    // --- the request's own words ---

    /** Where the words to send or write begin: "that", "saying", "to say", or a colon (not a clock's). */
    private val LEAD_IN = Regex("""\s(?:that|saying|to say)(?:\s|$)|(?<!\d):(?!\d)""")
    /** A message: "text Ravi …" (its words begin after the name), "Neha ko message karo …". */
    private val MESSAGE = Regex("""^(?:please )?(?:text|message|msg|sms|whatsapp)\s+\S+\s+|\b(?:message|msg|sms|text)\s+(?:karo|kar do|kardo|bhejo|bhej do)\s+""")

    /** [t] up to the words it sends or writes, or null when there are none to leave out. */
    private fun own(t: String): String? {
        val cut = LEAD_IN.find(t)?.range?.first ?: MESSAGE.find(t)?.range?.last?.plus(1) ?: return null
        return t.substring(0, cut).trim()
    }

    /** Whether [t] says when: a day, a time, a repeat or a length. */
    private fun saysWhen(t: String, today: LocalDate) = time(t) != null || day(t, today) != null || rule(t) != null || inLength(t) != null

    // --- words ---

    private val HINDI = listOf(
        Regex("""\bagl[eia]\s+""") to "next ",
        Regex("""\bis\s+(?=(mon|tues|wednes|thurs|fri|satur|sun)day)""") to "this ",
        // Weekdays as people spell them in Latin letters (2026-10-29): v or w, a or aa, sh or s.
        Regex("""\bsoma?\s?[vw]aa?r\b""") to "monday", Regex("""\bmangala?\s?[vw]aa?r\b""") to "tuesday", Regex("""\bbudha?\s?[vw]aa?r\b""") to "wednesday",
        Regex("""\b(guru|brihaspati)\s?[vw]aa?r\b""") to "thursday", Regex("""\b(sh|s)ukra?\s?[vw]aa?r\b""") to "friday",
        Regex("""\b(sh|s)ani\s?[vw]aa?r\b""") to "saturday", Regex("""\b(ravi|it|ith|et)\s?[vw]aa?r\b""") to "sunday",
        Regex("""\bnarso[n]?\b""") to "in 3 days", Regex("""\bparso[n]?\b""") to "day after tomorrow", Regex("""\bkal\b""") to "tomorrow", Regex("""\baaj\b""") to "today",
        Regex("""\bsubah|\bsubha\b""") to "morning", Regex("""\bdopahar\b""") to "afternoon", Regex("""\bshaam|\bsham\b""") to "evening",
        Regex("""\braat\b""") to "night",
        Regex("""\bhar (?=(mon|tues|wednes|thurs|fri|satur|sun)day)""") to "every ",
        // "har weekday", "har mahine", "har din": every.
        Regex("""\bhar saal\b|\bsalana\b""") to "every year",
        Regex("""\bmahine\b""") to "month", Regex("""\bhar (?=(weekdays?|week|month|din|day)\b)""") to "every ", Regex("""\bevery din\b""") to "every day",
    )
    private val HINDI_NUMBERS = NumberWords.HINDI_HOURS
    /** Minutes said in words after an hour ("seven thirty"). */
    private val MINUTE_WORDS = mapOf(
        "oh five" to 5, "o five" to 5, "ten" to 10, "fifteen" to 15, "twenty" to 20, "twenty five" to 25, "twenty-five" to 25,
        "thirty" to 30, "thirty five" to 35, "thirty-five" to 35, "forty" to 40, "forty five" to 45, "forty-five" to 45,
        "fifty" to 50, "fifty five" to 55, "fifty-five" to 55,
    )
    private val ENGLISH_NUMBERS = NumberWords.ENGLISH_HOURS
    /** Ordinal days in words, up to the 19th; "twenty first" and "thirty first" add their tens. */
    private val ORDINALS = listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth", "eleventh",
        "twelfth", "thirteenth", "fourteenth", "fifteenth", "sixteenth", "seventeenth", "eighteenth", "nineteenth").mapIndexed { i, w -> w to i + 1 }.toMap() +
        mapOf("twentieth" to 20, "thirtieth" to 30)

    /**
     * Hindi in Devanagari as the same words in Latin letters (A1, 2026-10-24, before the blind set
     * was read), so the rules below read both: कल is kal, साढ़े पाँच बजे saade paanch baje.
     */
    private val DEVANAGARI = listOf(
        "नरसों" to "narso", "नरसो" to "narso", "परसों" to "parso", "परसो" to "parso", "कल" to "kal", "आज" to "aaj",
        "अगले" to "agle", "अगला" to "agle", "अगली" to "agle", "सुबह" to "subah", "सवेरे" to "subah", "दोपहर" to "dopahar",
        "शाम" to "shaam", "रात" to "raat", "आधी रात" to "midnight", "बजे" to "baje", "बज" to "baje", "साढ़े" to "saade", "साढे" to "saade",
        "सवा" to "sava", "पौने" to "paune", "डेढ़" to "dedh", "डेढ" to "dedh", "ढाई" to "dhai", "आधे" to "aadhe", "आधा" to "aadhe",
        "मिनट" to "minute", "घंटे" to "ghante", "घंटा" to "ghante", "घण्टे" to "ghante", "दिन" to "din", "सेकंड" to "second",
        "में" to "mein", "मे" to "mein", "बाद" to "baad", "हर" to "har", "रोज़" to "roz", "रोज" to "roz", "हफ्ते" to "week", "हफ़्ते" to "week",
        "याद" to "yaad", "दिलाना" to "dilana", "दिला" to "dila", "दिलाओ" to "dilao", "उठाना" to "uthana", "उठा" to "utha", "जगाना" to "jagana", "जगा" to "jaga",
        "अलार्म" to "alarm", "टाइमर" to "timer", "को" to "ko", "का" to "ka", "की" to "ki", "के" to "ke",
        "सोमवार" to "somvaar", "मंगलवार" to "mangalvaar", "बुधवार" to "budhvaar", "गुरुवार" to "guruvaar", "बृहस्पतिवार" to "guruvaar",
        "शुक्रवार" to "shukravaar", "शनिवार" to "shanivaar", "रविवार" to "ravivaar", "इतवार" to "ravivaar",
        "एक" to "ek", "दो" to "do", "तीन" to "teen", "चार" to "chaar", "पाँच" to "paanch", "पांच" to "paanch", "छह" to "chhe", "छः" to "chhe",
        // छ and छे: six as Shruti writes it (2026-12-11), numbers always in words.
        "छ" to "chhe", "छे" to "chhe",
        "सात" to "saat", "आठ" to "aath", "नौ" to "nau", "दस" to "das", "ग्यारह" to "gyarah", "बारह" to "barah",
        "पंद्रह" to "15", "बीस" to "20", "पच्चीस" to "25", "तीस" to "30", "चालीस" to "40", "पैंतालीस" to "45", "पचास" to "50",
        "बजकर" to "bajkar", "तारीख" to "tareekh", "तारीख़" to "tareekh", "साल" to "saal", "सालाना" to "salana",
    ).sortedByDescending { it.first.length }

    /** Devanagari words and digits in Latin letters, whole words only. */
    internal fun latin(text: String): String {
        if (text.none { it in '\u0900'..'\u097F' }) return text
        var t = text.map { c -> if (c in '०'..'९') '0' + (c - '०') else c }.joinToString("")
        for ((hi, en) in DEVANAGARI) t = t.replace(Regex("""(?<![\u0900-\u097F])${Regex.escape(hi)}(?![\u0900-\u097F])"""), en)
        return t
    }

    /** [text] in Latin letters, a Hindi span ("6 se 8 baje tak") as "from 6 to 8": what [When] reads a span in. */
    internal fun spans(text: String): String =
        // Whole words only: "से" is also the start of "सेकंड" (2026-12-11, "चालीस सेकंड" read as "40 seकंड").
        latin(text.replace(Regex("""(?<![\u0900-\u097F])से(?![\u0900-\u097F])"""), "se").replace(Regex("""(?<![\u0900-\u097F])तक(?![\u0900-\u097F])"""), "tak"))
            .replace(Regex("""(?i)(\d{1,2}(?:[:.]\d{2})?)\s+se\s+(\d{1,2}(?:[:.]\d{2})?)(\s+baje)?(\s+tak)?"""), "from $1 to $2")

    /** Lower case, Hindi day and time words in English, "saade paanch baje" as "5:30". */
    internal fun normalise(text: String): String {
        var t = " " + Meridiem.normalise(spans(text)).lowercase().replace(Regex("""[,!?।]"""), " ").replace(Regex("""\s+"""), " ") + " "
        // An event's span is its start, as When reads the span (its length comes from the same reading,
        // [DateGate.span]): "6 to 8 pm" is 6 pm, "from 2 to 4" 2 pm, "11 to 1 pm" 11 am.
        When.spanStart(t)?.let { (range, start) ->
            val h = start.hour % 12
            t = t.replaceRange(range, "${if (h == 0) 12 else h}:${"%02d".format(start.minute)} ${if (start.hour < 12) "am" else "pm"}")
        }
        // dedh and dhai (A1): with baje a clock time, with a length 1.5 and 2.5 of it.
        t = t.replace(Regex("""\bdedh\s+baje\b"""), "1:30").replace(Regex("""\bdhai\s+baje\b"""), "2:30")
            .replace(Regex("""\bdedh\s+(ghanta|ghante)\b"""), "90 minute").replace(Regex("""\bdhai\s+(ghanta|ghante)\b"""), "150 minute")
            .replace(Regex("""\bdedh\s+minute\b"""), "90 second").replace(Regex("""\bdhai\s+minute\b"""), "150 second")
        // Hindi amounts with an hour: saade (+30), sava (+15), paune (-15).
        val hours = (HINDI_NUMBERS.keys + ENGLISH_NUMBERS.keys).joinToString("|") + """|\d{1,2}"""
        fun hour(w: String) = w.toIntOrNull() ?: HINDI_NUMBERS[w] ?: ENGLISH_NUMBERS.getValue(w)
        // Every Roman spelling the voice bench and Gemini Nano gave (2026-10-29): saadhe, sadhe, saarhe; sawa; pone.
        t = t.replace(Regex("""\b(?:saa?de|saa?dhe|saa?rhe)\s+($hours)\b""")) { "${hour(it.groupValues[1])}:30" }
            .replace(Regex("""\bsa[vw]a\s+($hours)\b""")) { "${hour(it.groupValues[1])}:15" }
            .replace(Regex("""\bp(?:au|o)ne\s+($hours)\b""")) { val h = hour(it.groupValues[1]) - 1; "${if (h == 0) 12 else h}:45" }
        // Spelled-out minutes after an hour (2026-11-15): "seven thirty" 7:30, "ten fifteen", "eight forty five",
        // "six oh five"; not a length ("five ten minutes").
        val minutes = MINUTE_WORDS.keys.sortedByDescending { it.length }.joinToString("|")
        t = t.replace(Regex("""\b(${ENGLISH_NUMBERS.keys.joinToString("|")}|\d{1,2}) ($minutes)\b(?! (?:minute|min|hour|hr|second|sec|day|week)s?\b)""")) {
            "${hour(it.groupValues[1])}:${"%02d".format(MINUTE_WORDS.getValue(it.groupValues[2]))}"
        }
        // "saat bajkar tees minute" (सात बजकर तीस मिनट): the hour, then its minutes, 7:30.
        t = t.replace(Regex("""\b($hours)\s+bajkar\s+(\d{1,2}|${NumberWords.HINDI.keys.joinToString("|")})\s+(?:minute|minat)\b""")) {
            val m = it.groupValues[2].let { w -> w.toIntOrNull() ?: NumberWords.HINDI.getValue(w) }
            if (m in 0..59) "${hour(it.groupValues[1])}:${"%02d".format(m)}" else it.value
        }
        // "saat baje": the number words with baje.
        t = t.replace(Regex("""\b(${HINDI_NUMBERS.keys.joinToString("|")})\s+baje\b""")) { "${HINDI_NUMBERS.getValue(it.groupValues[1])} baje" }
        // Lengths: "10 minute mein", "do ghante mein", "3 din mein" as "in 10 minutes".
        t = t.replace(Regex("""\b(\d+|${HINDI_NUMBERS.keys.joinToString("|")}|aadhe) (minute|minat|ghante|ghanta|din|second) (?:mein|me|main|baad)\b""")) {
            val n = it.groupValues[1].let { w -> if (w == "aadhe") "half an" else (w.toIntOrNull() ?: HINDI_NUMBERS.getValue(w)).toString() }
            val unit = when (it.groupValues[2]) { "din" -> "days"; "ghante", "ghanta" -> "hours"; "second" -> "seconds"; else -> "minutes" }
            "in $n ${if (n == "half an") unit.dropLast(1) else unit}"
        }
        // Ordinal days in words (0.3-beta.2): "the fifth of December", "December twenty first", "on the third".
        val ordinal = ORDINALS.keys.sortedByDescending { it.length }.joinToString("|")
        t = t.replace(Regex("""\b(?:(twenty|thirty)[ -])?($ordinal)\b(?= of $MONTH\b)|(?<=\bthe )(?:(twenty|thirty)[ -])?($ordinal)\b|(?<=\b$MONTH )(?:(twenty|thirty)[ -])?($ordinal)\b""")) { m ->
            val g = m.groupValues
            val tens = listOf(g[1], g[4], g[7]).firstOrNull { it.isNotEmpty() }?.let { if (it == "twenty") 20 else 30 } ?: 0
            val unit = ORDINALS.getValue(listOf(g[2], g[5], g[8]).first { it.isNotEmpty() })
            if (tens > 0 && unit > 9) m.value else "${tens + unit}th"
        }
        // "15 tareekh", "15 तारीख": the 15th.
        t = t.replace(Regex("""\b(\d{1,2}) (?:tareekh|tarikh|taarikh|tareek|tarik)\b"""), "the $1th")
        // Tomorrow as people type it (2026-10-29): tmrw, tmr, tomorow, tommorrow…
        t = t.replace(Regex("""\b(tmrw|tmr|tmw|tmrow|2moro|2mrw|tom+or+o?w+)\b"""), "tomorrow")
        for ((pattern, english) in HINDI) t = t.replace(pattern, english)
        return t.replace(Regex("""\s+"""), " ").trim()
    }

    // --- repeats ---

    private fun rule(t: String): Rule? = when {
        Regex("""\b(every weekday|weekdays|every working day)\b""").containsMatchIn(t) -> Rule.Weekdays
        Regex("""\b(every day|each day|daily|everyday|har roz|roz|every (morning|afternoon|evening|night))\b""").containsMatchIn(t) -> Rule.Daily
        Regex("""\b((every|each) (monday|tuesday|wednesday|thursday|friday|saturday|sunday)|(every|each) week|weekly)\b""").containsMatchIn(t) -> Rule.Weekly
        Regex("""\b((every|each) month|monthly)\b""").containsMatchIn(t) -> Rule.Monthly
        Regex("""\b((every|each) year|yearly|annually)\b""").containsMatchIn(t) -> Rule.Yearly
        else -> null
    }

    // --- lengths ---

    /** "in N minutes/hours" (seconds, null) or "in N days/weeks" (0, days). */
    private fun inLength(t: String): Pair<Int, Int?>? {
        Regex("""\bin (\d+|a|an|one|two|three|four|five|six|seven) (day|week)s?\b""").find(t)?.let { m ->
            val n = m.groupValues[1].let { it.toIntOrNull() ?: ENGLISH_NUMBERS[it] ?: 1 }
            return 0 to n * if (m.groupValues[2] == "week") 7 else 1
        }
        val m = Regex("""\bin ((?:a quarter of an|half an|an|a|\d+(?:\.\d+)?|[a-z]+)(?: and a half)? (?:hour|minute|min|second)s?(?: and a half)?(?:,? (?:and )?\d+ (?:minute|min)s?)?)""").find(t) ?: return null
        val phrase = m.groupValues[1].replace("a quarter of an hour", "15 minutes")
        val seconds = Durations.parse(phrase) ?: return null
        return seconds to null
    }

    // --- days ---

    /**
     * A day said: [date], and [later], the day it means instead when it's today and its time has
     * passed ("Saturday" on a Saturday afternoon is next week's; "the 30th" on the 30th, next month's).
     */
    private class SaidDay(val date: LocalDate, val weekday: DayOfWeek? = null, val later: LocalDate? = null, val tonight: Boolean = false, val noSuchDate: Boolean = false)

    private val NIGHT_WORD = Regex("""\b(night|tonight)\b""")
    private val SHORT_DAY = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.US)
    private val WAKE = Regex("""\b(wake|waking|get up|getting up|utha|uthana|utha dena|jaga|jagana|jaga dena)\b""")
    /** A weekday, also plural ("on Fridays"): group 1 is its name. */
    private val WEEKDAY = Regex("""\b${DateWords.WEEKDAY_NAME}s?\b""")
    private const val MONTH = DateWords.MONTH

    private fun day(t: String, today: LocalDate): SaidDay? {
        if (Regex("""\bday after tomorrow\b""").containsMatchIn(t)) return SaidDay(today.plusDays(2))
        if (Regex("""\btomorrow\b""").containsMatchIn(t)) return SaidDay(today.plusDays(1))
        if (Regex("""\btonight\b""").containsMatchIn(t)) return SaidDay(today, tonight = true)
        if (Regex("""\btoday\b""").containsMatchIn(t)) return SaidDay(today)
        // A date said wins over a weekday with it ("on Saturday 31 October", as a rewrite with the
        // calendar says it): "Nov 5", "5 November", "5/11" (day/month), "2026-10-31".
        Regex("""\b(\d{4})-(\d{2})-(\d{2})\b""").find(t)?.let { m ->
            // A date that doesn't exist (2026-02-30) is no day, as for the other forms.
            return runCatching { LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull()
                ?.let { SaidDay(it) } ?: SaidDay(today, noSuchDate = true)
        }
        fun ahead(month: Int, dayOfMonth: Int): LocalDate? {
            val thisYear = runCatching { LocalDate.of(today.year, month, dayOfMonth) }.getOrNull() ?: return null
            return if (thisYear.isBefore(today)) thisYear.plusYears(1) else thisYear
        }
        // With a year said, that date exactly: a past one then asks ("10 march 2025").
        fun dated(month: Int, dayOfMonth: Int, year: String): LocalDate? =
            if (year.isEmpty()) ahead(month, dayOfMonth) else runCatching { LocalDate.of(year.toInt(), month, dayOfMonth) }.getOrNull()
        Regex("""\b$MONTH (\d{1,2})(?:st|nd|rd|th)?(?:,?\s+(\d{4}))?\b""").find(t)?.let { m ->
            return dated(DateWords.month(m.groupValues[1]), m.groupValues[2].toInt(), m.groupValues[3])?.let { SaidDay(it) } ?: SaidDay(today, noSuchDate = true)
        }
        Regex("""\b(\d{1,2})(?:st|nd|rd|th)?(?: of)? $MONTH(?:,?\s+(\d{4}))?\b""").find(t)?.let { m ->
            return dated(DateWords.month(m.groupValues[2]), m.groupValues[1].toInt(), m.groupValues[3])?.let { SaidDay(it) } ?: SaidDay(today, noSuchDate = true)
        }
        Regex("""\b(\d{1,2})/(\d{1,2})(?:/(\d{2,4}))?\b""").find(t)?.let { m ->
            val d = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt()
            val y = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it }
            val date = if (y != null) runCatching { LocalDate.of(y, mo, d) }.getOrNull() else ahead(mo, d)
            return date?.let { SaidDay(it) } ?: SaidDay(today, noSuchDate = true)
        }
        Regex("""\b(?:(this|next|coming) )?${DateWords.WEEKDAY_NAME}s?\b""").find(t)?.let { m ->
            if (Regex("""\bevery ${m.groupValues[2]}""").containsMatchIn(t)) return SaidDay(today.with(TemporalAdjusters.nextOrSame(DateWords.weekday(m.groupValues[2]))), DateWords.weekday(m.groupValues[2]))
            val weekday = DateWords.weekday(m.groupValues[2])
            return if (m.groupValues[1] == "next") SaidDay(today.with(TemporalAdjusters.next(weekday)), weekday)
            else {
                val coming = today.with(TemporalAdjusters.nextOrSame(weekday))
                SaidDay(coming, weekday, later = coming.plusWeeks(1).takeIf { coming == today })
            }
        }
        // "the 15th", "on the 15th", and "15th" alone ("15th ko").
        Regex("""\b(?:the )?(\d{1,2})(?:st|nd|rd|th)\b""").find(t)?.let { m ->
            val d = m.groupValues[1].toInt()
            var date = runCatching { today.withDayOfMonth(d) }.getOrNull()
            if (date == null || date.isBefore(today)) date = runCatching { today.plusMonths(1).withDayOfMonth(d) }.getOrNull()
            date?.let { return SaidDay(it, later = runCatching { it.plusMonths(1).withDayOfMonth(d) }.getOrNull().takeIf { _ -> it == today }) }
        }
        return null
    }

    // --- times ---

    /**
     * A time said: [at] the clock time as said (hour 0–23 when am, pm or 24 hours says it; else
     * 1–12 with [bare]), or only a [part] of the day; [midnight] and noon are kept apart.
     */
    private class SaidTime(val at: LocalTime?, val bare: Boolean, val part: Part?, val midnight: Boolean = false, val thisPart: Boolean = false)

    private fun time(t: String): SaidTime? {
        val part = when {
            Regex("""\b(morning)\b""").containsMatchIn(t) -> Part.Morning
            Regex("""\b(afternoon)\b""").containsMatchIn(t) -> Part.Afternoon
            Regex("""\b(evening)\b""").containsMatchIn(t) -> Part.Evening
            Regex("""\b(night|tonight)\b""").containsMatchIn(t) -> Part.Night
            Regex("""\bdinner\b""").containsMatchIn(t) -> Part.Dinner
            Regex("""\blunch\b""").containsMatchIn(t) -> Part.Lunch
            Regex("""\bbreakfast\b""").containsMatchIn(t) -> Part.Breakfast
            else -> null
        }
        val thisPart = Regex("""\bthis (morning|afternoon|evening)\b""").containsMatchIn(t)
        if (Regex("""\bmidnight\b""").containsMatchIn(t)) return SaidTime(LocalTime.MIDNIGHT, false, null, midnight = true)
        if (Regex("""\bnoon\b""").containsMatchIn(t)) return SaidTime(LocalTime.NOON, false, null)
        fun num(w: String) = w.toIntOrNull() ?: ENGLISH_NUMBERS[w]
        val hourWord = """(\d{1,2}|${ENGLISH_NUMBERS.keys.joinToString("|")})"""
        Regex("""\bhalf past $hourWord\b""").find(t)?.let { m -> num(m.groupValues[1])?.let { return withPart(it, 30, null, part, thisPart) } }
        Regex("""\bquarter past $hourWord\b""").find(t)?.let { m -> num(m.groupValues[1])?.let { return withPart(it, 15, null, part, thisPart) } }
        Regex("""\bquarter to $hourWord\b""").find(t)?.let { m -> num(m.groupValues[1])?.let { return withPart(if (it == 1) 12 else it - 1, 45, null, part, thisPart) } }
        // "7:30 pm", "19:30", "6.45 am", "7 am", "7pm".
        Regex("""\b(\d{1,2})(?:[:.](\d{2}))?\s*(am|a\.m\.|pm|p\.m\.)(?![a-z])""").find(t)?.let { m ->
            return withPart(m.groupValues[1].toInt(), m.groupValues[2].ifEmpty { "0" }.toInt(), m.groupValues[3].startsWith("p"), part, thisPart)
        }
        Regex("""\b(\d{1,2})[:.](\d{2})\b""").find(t)?.let { m ->
            val h = m.groupValues[1].toInt()
            // 24-hour forms say which half: 14:00 pm, and 02:30 with its leading zero am.
            val pm = if (h > 12) true else if (m.groupValues[1].length == 2 && m.groupValues[1].startsWith("0")) false else null
            return withPart(h, m.groupValues[2].toInt(), pm, part, thisPart)
        }
        // "at 7", "7 o'clock", "7 baje", "for 8" (an alarm), "at seven".
        // Not a date's day: "for 12 March at 11" is 11 (content-blind, 2026-11-06).
        Regex("""\b(?:at|for|by) $hourWord\b(?! (?:minute|min|hour|second|day|week|people|person)s?\b)(?![/:.]\d)(?!(?:st|nd|rd|th)?(?: of)? $MONTH\b)""").find(t)?.let { m -> num(m.groupValues[1])?.let { return withPart(it, 0, null, part, thisPart) } }
        Regex("""\b$hourWord (?:o'clock|oclock|baje)\b""").find(t)?.let { m -> num(m.groupValues[1])?.let { return withPart(it, 0, null, part, thisPart) } }
        // "tomorrow at 7" said as "7 tomorrow", "alarm at 6": a lone hour next to a day or a part.
        Regex("""\b$hourWord (?:tomorrow|today|in the (?:morning|evening))\b""").find(t)?.let { m -> num(m.groupValues[1])?.let { return withPart(it, 0, null, part, thisPart) } }
        return part?.let { SaidTime(null, false, it, thisPart = thisPart) }
    }

    private fun withPart(hour: Int, minute: Int, pm: Boolean?, part: Part?, thisPart: Boolean): SaidTime? {
        if (hour !in 0..23 || minute !in 0..59) return null
        // raat 12, 12 at night: midnight, the start of the next day (A1).
        if (pm == null && part == Part.Night && hour == 12 && minute == 0) return SaidTime(LocalTime.MIDNIGHT, false, null, midnight = true)
        val isPm = pm ?: part?.let { p -> if (p == Part.Night) !(hour == 12 || hour in 1..4) else p.pm }
        if (isPm == null || hour > 12 || hour == 0) return SaidTime(LocalTime.of(hour % 24, minute), bare = isPm == null && hour in 1..12, part = part, thisPart = thisPart)
        val h = when {
            isPm && hour != 12 -> hour + 12
            !isPm && hour == 12 -> 0
            else -> hour
        }
        return SaidTime(LocalTime.of(h, minute), bare = false, part = part, thisPart = thisPart)
    }

    /** The clock time of [s]: as said; a bare hour on another day 7–11 am, 12 noon, 1–6 pm; a part alone its default. */
    private fun clock(s: SaidTime, otherDay: Boolean): LocalTime {
        val at = s.at ?: return s.part!!.default
        if (!s.bare) return at
        return if (otherDay) (if (at.hour in 1..6) at.plusHours(12) else at) else at
    }

    /**
     * The user's alarm rules (2026-10-25), for a bare hour only (no am or pm, part of the day or
     * waking word). With a day given (tomorrow, a weekday, a date): 5–11 am, 12 noon, 1–4 pm
     * ("alarm 6:30 tomorrow" is 06:30). For today, or no day, [nearest].
     */
    private fun alarmClock(s: SaidTime): LocalTime {
        val at = s.at ?: return s.part!!.default
        if (!s.bare) return at
        return if (at.hour in 1..4) at.plusHours(12) else at
    }

    /**
     * A bare hour with no day given, or for today (the user's rule, 2026-10-25, for alarms,
     * reminders and events alike): the nearest of its am and pm that's still ahead, today or
     * tomorrow, never in 00:00-04:59 (that needs saying: "2 am", "raat 2 baje", "02:30").
     * "alarm for 5:45" at 03:00 is 05:45; "alarm at 7" at 08:00 is 19:00, at 20:00 tomorrow 07:00;
     * "at 2" at 15:00 is tomorrow 14:00; "remind me at 12" at 13:00 is tomorrow noon.
     */
    private fun nearest(at: LocalTime, now: LocalDateTime): LocalDateTime? {
        val am = LocalTime.of(at.hour % 12, at.minute)
        return listOf(0L, 1L).flatMap { d -> listOf(am, am.plusHours(12)).map { now.toLocalDate().plusDays(d).atTime(it) } }
            .filter { it.isAfter(now) && it.hour !in 0..4 }.minOrNull()
    }

    /** A bare hour without a day: either half of the clock; anything else as said. */
    private fun candidates(s: SaidTime): List<LocalTime> {
        val at = s.at ?: return listOf(s.part!!.default)
        return if (s.bare) listOf(at, at.plusHours(12)) else listOf(at)
    }

    /** The resolved time as the eval set writes it ("2026-10-31T09:00", "2026-10-26T07:00 weekdays", "2026-10-25", "ask"). */
    fun format(r: Resolved): String = when (r) {
        is Resolved.At -> r.at.toString().take(16) + (r.rule?.let { " ${it.key}" } ?: "")
        is Resolved.Day -> r.day.toString()
        is Resolved.Ask -> "ask"
    }
}
