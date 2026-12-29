package dev.abhay.assistant.tools

import android.Manifest
import android.content.Intent
import android.provider.AlarmClock
import dev.abhay.assistant.R
import dev.abhay.assistant.providers.Capability
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Words that change or cancel something, as a pattern both Java and Python read (tool-check's
 * router uses the same cues): "move", "reschedule", "cancel", Hinglish "hata do", "badal do", "kar do".
 */
internal object ChangeCues {
    private const val EDGE_BEFORE = """(?<![A-Za-z])"""
    private const val EDGE_AFTER = """(?![A-Za-z])"""
    /**
     * Split verbs and idioms (2026-12-04): "turn my 7:30 alarm off" ran set_alarm at 0.64 on the
     * second fresh set, setting a new alarm unasked. Up to four words may come between the verb and
     * its particle ("call the lunch with Rahul off"); no more, so "call mum and say the party's off" isn't one.
     */
    const val SPLIT = """(?:turn|switch|call)(?:\s+\S+){0,4}?\s+off|bring(?:\s+\S+){0,4}?\s+forward|get rid of"""

    /**
     * Other ways to cancel or move (0.3-beta.2): "scrap my 7 am alarm" and "kill the 6:30 alarm"
     * ran set_alarm (0.23, 0.67), setting a new alarm, since they ruled change_alarm out. "Put"
     * only with forward, back or off, so "put the dentist on my calendar" stays adding. "Drop" is
     * one too, but only for the change tools and alarms ([VERBS], set_alarm): "drop mum a call" calls.
     */
    const val MORE = """scrap|kill|ditch|axe|nix|trash|bin|stop|bump|rearrange|put(?:\s+\S+){0,4}?\s+(?:forward|back|off)"""

    /** Verbs that change or remove what's there, not add something new. */
    const val VERBS = """cancel|delete|remove|move|reschedule|postpone|prepone|push|delay|shift|change|call off|turn off|switch off|hata|hatao|badal|badlo|band|drop|$SPLIT|$MORE"""

    /** Requests with none of [verbs] anywhere: tried at the request's start ([Tool.ruledOutBy]). */
    fun without(verbs: String) = """(?![\s\S]*?$EDGE_BEFORE(?:$verbs)$EDGE_AFTER)"""

    /** Requests with one of [verbs] anywhere: changing what's there, not adding ([SetAlarm], [AddEvent]). */
    fun with(verbs: String) = """[\s\S]*?$EDGE_BEFORE(?:$verbs)$EDGE_AFTER"""

    /** Requests that mention an alarm anywhere. */
    const val ALARM = """[\s\S]*?(?<![A-Za-z])alarms?(?![A-Za-z])"""
}

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM, H:mm", Locale.US)
private val CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

/** "7:00 am", as the alarm cards say it. */
internal fun clockText(time: LocalTime): String = time.format(CLOCK).lowercase(Locale.US)

/**
 * Moves or cancels an event already in the calendar, in place (the plan, approved 2026-11-28).
 * Ferb finds it by the request's words and day or time, never by Needle 3's arguments, and always
 * shows it, before and after, first. Only the user's own events that don't repeat are changed;
 * deleting is only for events without guests, as putting one back would lose them.
 */
object ChangeEvent : Tool(
    name = "change_event",
    title = "Change events",
    icon = R.drawable.ic_event,
    description = "Move or cancel an event in your calendar. It always shows you the event first.",
    onByDefault = false,
    // Only used if the user stops it asking. On the fresh set (tool-check/changes.txt, 2026-11-28),
    // right calls scored 0.15-0.50 (5 of 9 English requests called; cancelling and Hinglish mostly
    // not) and no wrong call got past the cues: the table's lowest bar, 0.30.
    defaultRunFrom = 0.3,
    confirmByDefault = true,
    examples = listOf("Move the dentist to Friday", "Cancel tomorrow's lunch with Priya"),
) {
    override val needs = setOf(Capability.EventChange)
    override val permissions = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
    override val whyAsk = "Ferb may pick the wrong event or misread the new time. Without asking, it changes at once."

    // A change verb with an event's name: the verbs alone ("move the dentist to Friday") or with
    // calendar words; requests without a change verb ("add a meeting") or about an alarm aren't this tool's.
    override val keywords = listOf(
        "cancel", "delete", "remove", "move", "reschedule", "postpone", "prepone", "push", "delay", "shift", "change", "call off",
        // Only with a change verb (ruledOutBy): "call the lunch off", "bring the standup forward", "get rid of".
        "call", "bring", "get rid of",
        // Other ways to cancel or move (ChangeCues.MORE); not "stop" or "put", which ask for much else.
        "scrap", "kill", "ditch", "axe", "nix", "trash", "bump", "rearrange", "put off",
        "hata", "hatao", "badal", "badlo", "meeting", "event", "appointment", "calendar",
    )
    override val ruledOutBy = ChangeCues.without("${ChangeCues.VERBS}|kar do|karo|kardo") + "|" + ChangeCues.ALARM

    // Recall tuning on requests.txt's change rows (2026-12-04), 30 rows, routed as the app does:
    // "Move, reschedule or cancel an event already in the calendar…" 16/30 (cancel, delete, postpone
    // and prepone got confident no-calls, 0.77-0.83); the verbs in front, "Cancel, delete, move or
    // reschedule…", 18; "Cancel or move an event already in the calendar…" 16; one parameter
    // instead of two, 16; "Cancel, delete, move, postpone or prepone…" 26 with change_alarm's
    // wording below (prepone 0.27, postpone 0.40); postpone named in the example instead, 26 at
    // lower confidence. Naming "call off" and "push back" as well got 28, but on the second fresh set
    // (tool-check/changes-2.txt, unseen) the runs at the bar fell 4/5 -> 2/6 and confidences dropped
    // (0.54 -> 0.35, 0.42 -> 0.23): it fitted these rows. So the shorter list, with "call off" and
    // "push back" left to routing (ChangeCues), the manager's call. System facts as the app sends
    // them changed nothing here.
    override val schema = """
        {"name": "change_event",
         "description": "Cancel, delete, move, reschedule, postpone or prepone an event in the calendar, such as cancel tomorrow's lunch or move the dentist to Friday",
         "parameters": {"type": "object", "properties": {
           "event": {"type": "string", "description": "The event, in the request's words, such as the dentist"},
           "to": {"type": "string", "description": "The new day or time, such as Friday at 4 pm; empty to cancel"}},
           "required": ["event"]}}
    """.trimIndent()

    /** The request's words: Ferb reads which event and when from them ([ChangeWords]). */
    override fun fromRequest(arguments: Map<String, Any?>, request: String) = arguments + (SAID to request)

    internal const val SAID = "_said"
    const val TO_WHEN = "To when? Say the new day or time"
    const val NO_ACCESS = "Ferb needs your calendar to find the event"
    const val NOT_YOURS = "It's someone else's invitation, or in a calendar Ferb can't change: change it in your calendar."
    const val REPEATS = "It repeats: change it in your calendar, for this one or the whole series."
    const val HAS_GUESTS = "It has guests: delete it in your calendar, so they're told."
    const val ALL_DAY = "It's an all-day event: change it in your calendar."

    private const val DAYS_AHEAD = 14L

    override fun prepare(arguments: Map<String, Any?>, env: PrepareEnv): Prepared {
        val said = arguments[SAID] as? String ?: return Prepared.Invalid(TO_WHEN)
        val change = ChangeWords.read(said)
        val now = env.now.toLocalDateTime().withSecond(0).withNano(0)
        if (!change.cancel && change.to == null && change.shiftMinutes == null) return Prepared.Invalid(TO_WHEN)
        val old = ChangeWords.old(change.what, now)
        val names = ChangeWords.names(change.what).ifEmpty { ChangeWords.names(arguments.text("event").orEmpty()).takeIf { old.day == null && old.time == null }.orEmpty() }
        if (names.isEmpty() && old.day == null && old.time == null) return Prepared.Invalid("Which event? Say its name, day or time")
        val zone = env.calendar.zone
        val from = old.day?.atStartOfDay(zone) ?: env.now
        val to = old.day?.plusDays(1)?.atStartOfDay(zone) ?: env.now.plusDays(DAYS_AHEAD)
        val events = env.calendar.window(from.toInstant().toEpochMilli(), to.toInstant().toEpochMilli())
            ?: return Prepared.Invalid(NO_ACCESS, needs = permissions)
        fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()
        val atTime = events.filter { e ->
            val time = old.time ?: return@filter true
            val start = local(e.begin).toLocalTime()
            !e.allDay && (start == time || (!old.sure && start.hour % 12 == time.hour % 12 && start.minute == time.minute))
        }
        val found = if (names.isEmpty()) atTime else {
            val scored = atTime.map { it to score(it, names) }
            val best = scored.maxOfOrNull { it.second } ?: 0
            if (best == 0) emptyList() else scored.filter { it.second == best }.map { it.first }
        }
        val named = names.joinToString(" ").ifEmpty { change.what }
        val where = old.day?.let { "on ${it.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.US))}" } ?: "in the next 2 weeks"
        return when {
            found.isEmpty() -> Prepared.Invalid("No event like “$named” $where")
            found.size > 4 -> Prepared.Invalid("${found.size} events match: say which, with its name or time")
            found.size == 1 -> card(found.single(), change, now, env)
            else -> {
                val choices = found.map { e ->
                    val moved = if (change.cancel) null else ChangeWords.moved(local(e.begin), change, now)
                    Choice(e.title, local(e.begin).format(DAY) + (moved?.let { " \u2192 " + it.format(DAY) } ?: "")) { context ->
                        (card(e, change, now, env) as? Prepared.Ready)?.run?.invoke(context) ?: Outcome.Failed(TO_WHEN)
                    }
                }
                Prepared.Ready("Which event?", opensApp = false, choices = choices) { context -> choices.first().run(context) }
            }
        }
    }

    /** How many of [names] [event]'s title or place has, as said or with one letter wrong. */
    private fun score(event: CalendarEvent, names: List<String>): Int {
        val words = Regex("""[a-z]+""").findAll("${event.title} ${event.location.orEmpty()}".lowercase()).map { it.value }.toList()
        return names.count { name -> words.any { it == name || (name.length >= 4 && it.length >= 4 && close(it, name)) } }
    }

    /** One edit apart: a letter changed, added or left out. */
    private fun close(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0; var j = 0; var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) { i++; j++; continue }
            if (++edits > 1) return false
            when { a.length > b.length -> i++; b.length > a.length -> j++; else -> { i++; j++ } }
        }
        return edits + (a.length - i) + (b.length - j) <= 1
    }

    /** The card for [event]: move it, delete it, or open it in the calendar when Ferb shouldn't change it. */
    private fun card(event: CalendarEvent, change: ChangeWords.Change, now: LocalDateTime, env: PrepareEnv): Prepared {
        val zone = env.calendar.zone
        fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()
        fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
        val before = local(event.begin)
        val inCalendar = event.calendar?.let { " · $it" }.orEmpty()
        val edits = env.calendar.edits
        fun open(why: String) = Prepared.Ready("Open “${event.title}” in your calendar", detail = why, confirm = "Open") { context ->
            Tools.start(context, CalendarBook.viewEvent(event.id, event.begin, event.end), "Opened “${event.title}”")
        }
        val openAction = FollowUp("Open") { Tools.start(it.context, CalendarBook.viewEvent(event.id, event.begin, event.end), "Opened “${event.title}”") }
        if (!event.changeable) return open(NOT_YOURS)
        if (event.repeating) return open(REPEATS)
        if (event.allDay) return open(ALL_DAY)
        if (change.cancel) {
            if ((edits.guests(event.id) ?: 0) > 0) return open(HAS_GUESTS)
            return Prepared.Ready("Delete “${event.title}”", opensApp = false, detail = before.format(DAY) + inCalendar, confirm = "Delete it") { _ ->
                if (!edits.delete(event.id)) return@Ready Outcome.Failed("Couldn't delete it")
                Outcome.Done("Deleted “${event.title}”", actions = listOf(FollowUp("Undo") {
                    if (edits.restore(event) != null) Outcome.Done("Put back “${event.title}”") else Outcome.Failed("Couldn't put it back")
                }))
            }
        }
        val after = ChangeWords.moved(before, change, now) ?: return Prepared.Invalid(TO_WHEN)
        val length = event.end - event.begin
        return Prepared.Ready("Move “${event.title}”", opensApp = false, detail = "${before.format(DAY)} → ${after.format(DAY)}$inCalendar", confirm = "Move it") { _ ->
            if (!edits.move(event.id, ms(after), ms(after) + length)) return@Ready Outcome.Failed("Couldn't move it")
            Outcome.Done("Moved “${event.title}” to ${after.format(DAY)}", actions = listOf(openAction, FollowUp("Undo") {
                if (edits.move(event.id, event.begin, event.end)) Outcome.Done("Moved “${event.title}” back to ${before.format(DAY)}") else Outcome.Failed("Couldn't move it back")
            }))
        }
    }
}

/**
 * Turns off or moves an alarm in the clock app, through its DISMISS_ALARM by time: only clocks
 * measured to do it ([Capability.AlarmDismiss], Google Clock). It reaches one alarm whose next ring
 * is within about 24 hours: a one-off is deleted, a repeating one skips its next ring; a move is
 * that, then a new alarm. Ferb never knows which alarms there are, so it says what it asked.
 */
object ChangeAlarm : Tool(
    name = "change_alarm",
    title = "Change alarms",
    icon = R.drawable.ic_alarm,
    description = "Turn off or move an alarm in the clock app. It always asks first.",
    onByDefault = true,
    // On the fresh set (2026-11-28): 2 of 5 English requests called, at 0.15 and 0.29, no wrong
    // call: the table's lowest bar, 0.30. On the emulator's phone build, "cancel my 7 am alarm"
    // scored 0.07 and was held back, "cancel the 7 am alarm" called it.
    defaultRunFrom = 0.3,
    confirmByDefault = true,
    examples = listOf("Cancel my 7 am alarm", "Move my 7 am alarm to 7:30"),
) {
    override val needs = setOf(Capability.AlarmDismiss, Capability.AlarmSet)
    override val whyAsk = "Ferb can't see your alarms: it may turn off the wrong one. Without asking, it does it at once."

    override val keywords = listOf("alarm")
    // An alarm with a word that changes or removes it, or Hinglish's "6 baje se 6:30".
    override val ruledOutBy = ChangeCues.without("${ChangeCues.VERBS}|se")

    // One parameter (2026-12-04): with an optional "to" (the new time, "empty to turn it off"),
    // Needle 3 filled it for cancels too ("to": "7 am"), as it fills every optional parameter, and
    // scored low: "cancel my 7 am alarm" 0.29 on the desktop, 0.07 on the phone's ARM build, held
    // back. Ferb reads both times from the request ([ChangeWords]), so the arguments only pick the
    // tool. On the 14 alarm rows: "Turn off, cancel or move an alarm that's already set…" with
    // both parameters 15/30 of all change rows; "Cancel, turn off or move… such as cancel my 7 am
    // alarm or move it to 7:30" with one, 21; "Turn off, cancel or move an alarm, such as cancel my
    // 7 am alarm" with one, 22, the best ("cancel my 7 am alarm" 0.29 → 0.35, with or without facts).
    override val schema = """
        {"name": "change_alarm",
         "description": "Turn off, cancel or move an alarm, such as cancel my 7 am alarm",
         "parameters": {"type": "object", "properties": {
           "alarm": {"type": "string", "description": "The alarm's time, such as 7 am"}},
           "required": ["alarm"]}}
    """.trimIndent()

    override fun fromRequest(arguments: Map<String, Any?>, request: String) = arguments + (ChangeEvent.SAID to request)

    const val WHICH = "Which alarm? Say its time, like “cancel my 7 am alarm”"
    const val TO_WHEN = "To what time? Say the new time"

    override fun prepare(arguments: Map<String, Any?>, env: PrepareEnv): Prepared {
        if (!env.can(Capability.AlarmDismiss)) return Prepared.Invalid("${env.provider?.label ?: "Your clock"} can't ${Capability.AlarmDismiss.doing}")
        val said = arguments[ChangeEvent.SAID] as? String ?: return Prepared.Invalid(WHICH)
        val change = ChangeWords.read(said)
        val now = env.now.toLocalDateTime().withSecond(0).withNano(0)
        val old = ChangeWords.alarm(change.what, now) ?: return Prepared.Invalid(WHICH)
        val oldText = clockText(old)
        val show = Choice("Show alarms") { context -> Tools.start(context, Tools.clock(Intent(AlarmClock.ACTION_SHOW_ALARMS), env), "Opened the alarms") }
        val showAfter = FollowUp("Show alarms") { show.run(it.context) }
        if (change.cancel) {
            return Prepared.Ready("Turn off the $oldText alarm", detail = "In the Clock app. If it repeats, only the next one is skipped.", confirm = "Turn it off") { context ->
                dismiss(context, old, env).let { if (it is Outcome.Done) Outcome.Done("Asked the Clock to turn off the $oldText alarm", actions = listOf(showAfter)) else it }
            }
        }
        val new = ChangeWords.moved(now.toLocalDate().atTime(old), change, now)?.toLocalTime() ?: return Prepared.Invalid(TO_WHEN)
        val newText = clockText(new)
        val move = Choice("Move it") { context ->
            val off = dismiss(context, old, env)
            if (off !is Outcome.Done) return@Choice off
            val on = Tools.start(context, Tools.clock(Intent(AlarmClock.ACTION_SET_ALARM), env)
                .putExtra(AlarmClock.EXTRA_HOUR, new.hour).putExtra(AlarmClock.EXTRA_MINUTES, new.minute)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true), "set", quietly = true)
            if (on is Outcome.Done) Outcome.Done("Asked the Clock to turn off $oldText and set $newText", actions = listOf(showAfter)) else on
        }
        return Prepared.Ready("Move the $oldText alarm to $newText",
            detail = "Turns off $oldText and sets $newText. A repeating alarm is better changed in the Clock.",
            choices = listOf(move), other = show) { context -> move.run(context) }
    }

    /** Asks the chosen clock to dismiss the alarm at [time] (by hour and minute, as measured). */
    private fun dismiss(context: android.content.Context, time: LocalTime, env: PrepareEnv): Outcome =
        Tools.start(context, Tools.clock(Intent(AlarmClock.ACTION_DISMISS_ALARM), env)
            .putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_TIME)
            .putExtra(AlarmClock.EXTRA_HOUR, time.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, time.minute), "asked", quietly = true)
}
