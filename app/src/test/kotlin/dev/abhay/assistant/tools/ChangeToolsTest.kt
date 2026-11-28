package dev.abhay.assistant.tools

import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.providers.Capability
import dev.abhay.assistant.providers.ClockApp
import dev.abhay.assistant.providers.Clocks
import dev.abhay.assistant.testing.unusedContext
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** Changing and cancelling events and alarms: which one, the card before, and what runs. */
class ChangeToolsTest {
    private val india = ZoneId.of("Asia/Kolkata")
    /** Saturday 28 November 2026, 20:00 in India. */
    private val now = ZonedDateTime.of(2026, 11, 28, 20, 0, 0, 0, india)
    private fun at(day: Int, hour: Int, minute: Int = 0, month: Int = 12) =
        LocalDateTime.of(2026, month, day, hour, minute).atZone(india).toInstant().toEpochMilli()

    private fun event(id: Long, title: String, begin: Long, end: Long, mine: Boolean = true, repeating: Boolean = false) =
        CalendarEvent(id, title, begin, end, calendarId = 7, calendar = "Personal", changeable = mine, repeating = repeating)

    private val dentist = event(1, "Dentist", at(3, 17), at(3, 18))
    private val lunch = event(2, "Lunch with Priya", at(29, 13, month = 11), at(29, 14, month = 11))
    private val standup = event(3, "Team meeting", at(29, 15, month = 11), at(29, 15, 30, month = 11))
    private val review = event(4, "Design review", at(29, 17, month = 11), at(29, 18, month = 11))

    /** A calendar in memory, with what was moved, deleted and put back. */
    private class Edits(val guests: Map<Long, Int> = emptyMap()) : CalendarEdits {
        val moved = mutableListOf<Triple<Long, Long, Long>>()
        val deleted = mutableListOf<Long>()
        val restored = mutableListOf<CalendarEvent>()
        override fun guests(event: Long) = guests[event] ?: 0
        override fun move(event: Long, begin: Long, end: Long): Boolean { moved += Triple(event, begin, end); return true }
        override fun delete(event: Long): Boolean { deleted += event; return true }
        override fun restore(event: CalendarEvent): Long { restored += event; return 99 }
    }

    private fun book(events: List<CalendarEvent>, edits: Edits = Edits()) =
        CalendarBook({ emptyList() }, { from, to -> events.filter { it.begin < to && it.end > from } }, india, edits)

    private fun change(request: String, events: List<CalendarEvent>, edits: Edits = Edits()) =
        ChangeEvent.prepareSaid(request, PrepareEnv(calendar = book(events, edits), now = now), "event" to "x")

    private fun Prepared.ready() = this as Prepared.Ready
    private fun Prepared.why() = (this as Prepared.Invalid).reason
    private fun undo(outcome: Outcome) = runBlocking {
        (outcome as Outcome.Done).actions.first { it.label == "Undo" }.run(FollowUpEnv(unusedContext()) { true })
    }

    @Test
    fun oneEventMovesInPlaceAndUndoPutsItBack() {
        val edits = Edits()
        val card = change("move the dentist to Friday", listOf(dentist, lunch), edits).ready()
        assertThat(card.summary).isEqualTo("Move “Dentist”")
        assertThat(card.detail).isEqualTo("Thu 3 Dec, 17:00 → Fri 4 Dec, 17:00 · Personal")
        assertThat(card.confirm).isEqualTo("Move it")
        val done = card.run(unusedContext()) as Outcome.Done
        assertThat(done.message).isEqualTo("Moved “Dentist” to Fri 4 Dec, 17:00")
        assertThat(edits.moved.single()).isEqualTo(Triple(1L, at(4, 17), at(4, 18)))
        undo(done)
        assertThat(edits.moved.last()).isEqualTo(Triple(1L, at(3, 17), at(3, 18)))
    }

    @Test
    fun hinglishMovesTomorrowsMeetingToFourOnTheSameDay() {
        val edits = Edits()
        val card = change("kal ki meeting 4 baje kar do", listOf(standup), edits).ready()
        assertThat(card.detail).isEqualTo("Sun 29 Nov, 15:00 → Sun 29 Nov, 16:00 · Personal")
        card.run(unusedContext())
        assertThat(edits.moved.single()).isEqualTo(Triple(3L, at(29, 16, month = 11), at(29, 16, 30, month = 11)))
    }

    @Test
    fun aTimeSaidPicksTheEventAtThatTime() {
        val card = change("cancel the 3 pm meeting", listOf(lunch, standup, review), Edits()).ready()
        assertThat(card.summary).isEqualTo("Delete “Team meeting”")
    }

    @Test
    fun severalMatchesAreChoicesEachWithItsBeforeAndAfter() {
        val edits = Edits()
        val card = change("move tomorrow's meeting to 6 pm", listOf(lunch, standup, review), edits).ready()
        assertThat(card.choices.map { it.label }).containsExactly("Lunch with Priya", "Team meeting", "Design review").inOrder()
        assertThat(card.choices[1].detail).isEqualTo("Sun 29 Nov, 15:00 → Sun 29 Nov, 18:00")
        card.choices[2].run(unusedContext())
        assertThat(edits.moved.single().first).isEqualTo(4L)
    }

    @Test
    fun tooManyOrNoneSayWhy() {
        val many = (10L..15L).map { event(it, "Meeting $it", at(29, it.toInt(), month = 11), at(29, it.toInt(), 30, month = 11)) }
        assertThat(change("move tomorrow's meeting to 6 pm", many).why()).isEqualTo("6 events match: say which, with its name or time")
        assertThat(change("move the dentist to Friday", listOf(lunch)).why()).isEqualTo("No event like “dentist” in the next 2 weeks")
        assertThat(change("move the dentist on Monday to Friday", listOf(dentist)).why()).isEqualTo("No event like “dentist” on Mon 30 Nov")
        assertThat(change("move the dentist", listOf(dentist)).why()).isEqualTo(ChangeEvent.TO_WHEN)
    }

    @Test
    fun deletingIsForEventsWithoutGuestsAndUndoPutsItBack() {
        val edits = Edits()
        val card = change("cancel tomorrow's lunch with Priya", listOf(lunch, standup), edits).ready()
        assertThat(card.summary).isEqualTo("Delete “Lunch with Priya”")
        assertThat(card.detail).isEqualTo("Sun 29 Nov, 13:00 · Personal")
        assertThat(card.confirm).isEqualTo("Delete it")
        val done = card.run(unusedContext())
        assertThat(edits.deleted).containsExactly(2L)
        undo(done)
        assertThat(edits.restored.single().title).isEqualTo("Lunch with Priya")
        // With guests: deleting would lose them and their replies, so the calendar app does it.
        val guests = Edits(guests = mapOf(2L to 3))
        val open = change("cancel tomorrow's lunch with Priya", listOf(lunch), guests).ready()
        assertThat(open.summary).isEqualTo("Open “Lunch with Priya” in your calendar")
        assertThat(open.detail).isEqualTo(ChangeEvent.HAS_GUESTS)
    }

    @Test
    fun someoneElsesOrARepeatingEventOpensInTheCalendar() {
        val theirs = event(5, "Dentist", at(3, 17), at(3, 18), mine = false)
        assertThat(change("move the dentist to Friday", listOf(theirs)).ready().detail).isEqualTo(ChangeEvent.NOT_YOURS)
        val weekly = event(6, "Dentist", at(3, 17), at(3, 18), repeating = true)
        assertThat(change("move the dentist to Friday", listOf(weekly)).ready().detail).isEqualTo(ChangeEvent.REPEATS)
    }

    // --- alarms ---

    private val google = ClockApp(Clocks.GOOGLE, "Clock", Clocks.known.getValue(Clocks.GOOGLE).can)
    private fun alarm(request: String, clock: ClockApp = google) =
        ChangeAlarm.prepareSaid(request, PrepareEnv(now = now, provider = clock), "alarm" to "x")

    @Test
    fun cancellingAnAlarmSaysWhatTheClockWillDo() {
        val card = alarm("cancel my 7 am alarm").ready()
        assertThat(card.summary).isEqualTo("Turn off the 7:00 am alarm")
        assertThat(card.detail).isEqualTo("In the Clock app. If it repeats, only the next one is skipped.")
        assertThat(card.confirm).isEqualTo("Turn it off")
        assertThat(alarm("7 baje wala alarm hata do").ready().summary).isEqualTo("Turn off the 7:00 am alarm")
    }

    @Test
    fun movingAnAlarmTurnsOneOffAndSetsAnother() {
        val card = alarm("move my 7 am alarm to 7:30").ready()
        assertThat(card.summary).isEqualTo("Move the 7:00 am alarm to 7:30 am")
        assertThat(card.detail).isEqualTo("Turns off 7:00 am and sets 7:30 am. A repeating alarm is better changed in the Clock.")
        assertThat(card.choices.map { it.label }).containsExactly("Move it")
        assertThat(card.other?.label).isEqualTo("Show alarms")
        assertThat(alarm("alarm 6 baje se 6:30 kar do").ready().summary).isEqualTo("Move the 6:00 am alarm to 6:30 am")
    }

    @Test
    fun anAlarmWithoutItsTimeOrAClockThatCantAsksOrSaysWhy() {
        assertThat(alarm("change the alarm to 6").why()).isEqualTo(ChangeAlarm.WHICH)
        assertThat(alarm("move my 7 am alarm").why()).isEqualTo(ChangeAlarm.TO_WHEN)
        val fossify = ClockApp("org.fossify.clock", "Fossify Clock", Clocks.known.getValue("org.fossify.clock").can)
        assertThat(alarm("cancel my 7 am alarm", fossify).why()).isEqualTo("Fossify Clock can't turn off alarms")
    }

    @Test
    fun theNewToolsNeedWhatOnlySomeProvidersCanDo() {
        assertThat(ChangeEvent.needs).containsExactly(Capability.EventChange)
        assertThat(ChangeAlarm.needs).containsExactly(Capability.AlarmDismiss, Capability.AlarmSet)
        assertThat(ChangeEvent.confirmByDefault).isTrue()
        assertThat(ChangeAlarm.confirmByDefault).isTrue()
    }
}
