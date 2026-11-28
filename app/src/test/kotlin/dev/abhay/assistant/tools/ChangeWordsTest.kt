package dev.abhay.assistant.tools

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Test

/** The two-time reader: which alarm or event a change request means, and what it becomes. */
class ChangeWordsTest {
    private fun read(request: String) = ChangeWords.read(request).let { listOf(it.what, it.to, it.shiftMinutes, it.cancel) }

    @Test
    fun englishSplitsAtTheLastToThatSaysWhen() {
        assertThat(read("move my 7 am alarm to 7:30")).containsExactly("my 7 am alarm", "7:30", null, false).inOrder()
        assertThat(read("move the dentist to Friday")).containsExactly("the dentist", "friday", null, false).inOrder()
        assertThat(read("reschedule my meeting with Priya to 4 pm")).containsExactly("my meeting with priya", "4 pm", null, false).inOrder()
        assertThat(read("move tomorrow's meeting to 4 pm")).containsExactly("tomorrow's meeting", "4 pm", null, false).inOrder()
        assertThat(read("change the alarm to 6")).containsExactly("the alarm", "6", null, false).inOrder()
        // A "to" in the title isn't the split: the last one that says a day or time is.
        assertThat(read("move the trip to Goa to Friday")).containsExactly("the trip to goa", "friday", null, false).inOrder()
        assertThat(read("move the meeting from 3 to 4 pm")).containsExactly("the meeting from 3", "4 pm", null, false).inOrder()
    }

    @Test
    fun aShiftIsMinutesLaterOrEarlier() {
        assertThat(read("push the team meeting back by an hour")).containsExactly("the team meeting", null, 60, false).inOrder()
        assertThat(read("postpone the standup by 30 minutes")).containsExactly("the standup", null, 30, false).inOrder()
        assertThat(read("bring the review forward by half an hour")).containsExactly("the review", null, -30, false).inOrder()
        assertThat(read("prepone the review by an hour")).containsExactly("the review", null, -60, false).inOrder()
    }

    @Test
    fun cancellingHasNoNewTime() {
        assertThat(read("cancel tomorrow's lunch with Priya")).containsExactly("tomorrow's lunch with priya", null, null, true).inOrder()
        assertThat(read("delete the 6:30 alarm")).containsExactly("the 6:30 alarm", null, null, true).inOrder()
        assertThat(read("turn off tomorrow's 5 am alarm")).containsExactly("tomorrow's 5 am alarm", null, null, true).inOrder()
        assertThat(read("7 baje wala alarm hata do")).containsExactly("7 baje wala alarm", null, null, true).inOrder()
        assertThat(read("meeting cancel kar do")).containsExactly("meeting", null, null, true).inOrder()
        assertThat(read("Priya wala lunch delete karo")).containsExactly("priya wala lunch", null, null, true).inOrder()
    }

    @Test
    fun hinglishSplitsAtSeKoOrTheTimeBeforeKarDo() {
        assertThat(read("alarm 6 baje se 6:30 kar do")).containsExactly("alarm 6 baje", "6:30", null, false).inOrder()
        assertThat(read("dentist ko Friday pe kar do")).containsExactly("dentist", "friday", null, false).inOrder()
        assertThat(read("kal ki meeting 4 baje kar do")).containsExactly("kal ki meeting", "4 baje", null, false).inOrder()
        assertThat(read("standup ko somvar ko shift karo")).containsExactly("standup", "somvar", null, false).inOrder()
    }

    // --- when, before and after ---

    private val now = LocalDateTime.parse("2026-11-28T20:00") // a Saturday evening

    @Test
    fun theOldDayAndTimeComeFromWhatNamesIt() {
        assertThat(ChangeWords.old("tomorrow's meeting", now)).isEqualTo(ChangeWords.When(LocalDate.parse("2026-11-29"), null))
        assertThat(ChangeWords.old("the 3 pm meeting", now)).isEqualTo(ChangeWords.When(null, LocalTime.of(15, 0)))
        assertThat(ChangeWords.old("kal ki meeting", now)).isEqualTo(ChangeWords.When(LocalDate.parse("2026-11-29"), null))
        assertThat(ChangeWords.old("the dentist", now)).isEqualTo(ChangeWords.When(null, null))
        // An alarm's hour without am or pm is its next ring: 7 is 7 am on a Saturday evening.
        assertThat(ChangeWords.alarm("7 baje wala alarm", now)).isEqualTo(LocalTime.of(7, 0))
        assertThat(ChangeWords.alarm("my 7 pm alarm", now)).isEqualTo(LocalTime.of(19, 0))
        assertThat(ChangeWords.alarm("the alarm", now)).isNull()
    }

    @Test
    fun theNewTimeKeepsWhatIsntSaid() {
        val dentist = LocalDateTime.parse("2026-12-03T17:00") // Thursday
        fun moved(request: String, from: LocalDateTime = dentist) = ChangeWords.moved(from, ChangeWords.read(request), now)
        // A day only: the same time that day.
        assertThat(moved("move the dentist to Friday")).isEqualTo(LocalDateTime.parse("2026-12-04T17:00"))
        // A time only: the same day; an hour without am or pm is the one nearer the old time.
        assertThat(moved("move the dentist to 4")).isEqualTo(LocalDateTime.parse("2026-12-03T16:00"))
        assertThat(moved("dentist ko 6 baje kar do")).isEqualTo(LocalDateTime.parse("2026-12-03T18:00"))
        assertThat(moved("move the dentist to 9 am")).isEqualTo(LocalDateTime.parse("2026-12-03T09:00"))
        assertThat(moved("move the dentist to Friday at 10:30 am")).isEqualTo(LocalDateTime.parse("2026-12-04T10:30"))
        assertThat(moved("push the dentist back by an hour")).isEqualTo(LocalDateTime.parse("2026-12-03T18:00"))
        // Nothing said about when: no new time (the card asks).
        assertThat(moved("cancel the dentist")).isNull()
        // An alarm: 7:30 after a 7 am alarm is 7:30 am.
        assertThat(ChangeWords.moved(LocalDateTime.parse("2026-11-29T07:00"), ChangeWords.read("move my 7 am alarm to 7:30"), now))
            .isEqualTo(LocalDateTime.parse("2026-11-29T07:30"))
    }

    @Test
    fun theWordsThatNameTheEvent() {
        assertThat(ChangeWords.names("my meeting with priya")).containsExactly("priya")
        assertThat(ChangeWords.names("tomorrow's lunch with priya")).containsExactly("lunch", "priya").inOrder()
        assertThat(ChangeWords.names("the 3 pm meeting")).isEmpty()
        assertThat(ChangeWords.names("kal ki meeting")).isEmpty()
        assertThat(ChangeWords.names("priya wala lunch")).containsExactly("priya", "lunch").inOrder()
        assertThat(ChangeWords.names("the dentist appointment on thursday")).containsExactly("dentist")
    }
}
