package dev.abhay.assistant.tools

import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.tools.DateResolver.Kind
import dev.abhay.assistant.tools.DateResolver.Resolved
import dev.abhay.assistant.tools.DateResolver.Rule
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Test

/** The rules in tool-check/datetime.txt's header, on a clock and wording that aren't in that set. */
class DateResolverTest {
    /** Wednesday 4 November 2026, 10:00. */
    private val now = LocalDateTime.of(2026, 11, 4, 10, 0)

    private fun at(text: String, kind: Kind = Kind.Reminder, clock: LocalDateTime = now) = DateResolver.resolve(text, kind, clock)
    private fun on(month: Int, day: Int, hour: Int, minute: Int = 0, year: Int = 2026) = Resolved.At(LocalDateTime.of(year, month, day, hour, minute))

    @Test
    fun aNightHourFromTwelveToFourAfterADayAsks() {
        // The user's decision on review P2-40 (2026-11-16): kal is the calendar day, and "kal raat 1"
        // could be the early hours of tomorrow or of the day after, so Ferb asks rather than guess.
        for (h in listOf(12, 1, 2, 4)) assertThat(at("kal raat $h baje yaad dilana")).isInstanceOf(Resolved.Ask::class.java)
        assertThat(at("remind me tomorrow night at 2 to check the oven")).isInstanceOf(Resolved.Ask::class.java)
        // Other hours, and no night word, read as before.
        assertThat(at("kal raat 11 baje yaad dilana")).isEqualTo(on(11, 5, 23))
        assertThat(at("remind me tomorrow at 1 am to call the US office")).isEqualTo(on(11, 5, 1))
        // "tonight at 1 am" said late already asks.
        assertThat(at("remind me tonight at 1 am to check the oven", clock = LocalDateTime.of(2026, 11, 4, 22, 0))).isInstanceOf(Resolved.Ask::class.java)
    }

    @Test
    fun amIsAWordNotThePrefixOfOne() {
        // Review P2-35: "2 amul" was 2 am.
        assertThat(at("remind me to buy 2 amul packets tomorrow at 7")).isEqualTo(on(11, 5, 7))
        assertThat(at("remind me at 7 am tomorrow")).isEqualTo(on(11, 5, 7))
    }

    @Test
    fun peopleAndMealsAreReadAsWhenIsReadsThem() {
        // Review P2-36: "for 4 people" was 16:00, and dinner at 7 was the morning.
        assertThat(at("remind me tomorrow to book a table for 4 people")).isEqualTo(on(11, 5, 9))
        assertThat(at("dinner with Riya tomorrow at 7", Kind.Event)).isEqualTo(on(11, 5, 19))
        assertThat(at("lunch with Sam tomorrow at 1", Kind.Event)).isEqualTo(on(11, 5, 13))
    }

    @Test
    fun aPluralWeekdayIsThatWeekday() {
        // Review P2-39: "on fridays" matched no weekday, so the reminder landed today, a Wednesday.
        assertThat((at("remind me on fridays at 6 pm to call mum") as Resolved.At).at.dayOfWeek).isEqualTo(java.time.DayOfWeek.FRIDAY)
    }

    @Test
    fun inNDaysTakesTheDayRuleForABareHour() {
        // Review P2-34: with a day said, a bare 1-6 is the afternoon; parso had it, narso and "in 2 days" didn't.
        assertThat(at("parso 4 baje yaad dilana")).isEqualTo(on(11, 6, 16))
        assertThat(at("narso 4 baje yaad dilana")).isEqualTo(on(11, 7, 16))
        assertThat(at("remind me in 2 days at 5 to call the bank")).isEqualTo(on(11, 6, 17))
        assertThat(at("remind me in 3 days to pay the bill")).isEqualTo(on(11, 7, 9))
    }

    @Test
    fun weekdays() {
        assertThat(at("remind me next wednesday to pay rent")).isEqualTo(on(11, 11, 9))
        assertThat(at("remind me on wednesday at 5 pm to pay rent")).isEqualTo(on(11, 4, 17))
        // Its default time has passed: a week on.
        assertThat(at("remind me wednesday to pay rent")).isEqualTo(on(11, 11, 9))
        assertThat(at("remind me friday to pay rent")).isEqualTo(on(11, 6, 9))
        assertThat(at("remind me next friday to pay rent")).isEqualTo(on(11, 6, 9))
    }

    @Test
    fun bareHours() {
        // No day: the next of 3:00 and 15:00.
        assertThat(at("remind me at 3 to stretch")).isEqualTo(on(11, 4, 15))
        assertThat(at("remind me at 11 to stretch")).isEqualTo(on(11, 4, 11))
        // With a later day: 7-11 am, 12 noon, 1-6 pm.
        assertThat(at("remind me tomorrow at 8 to stretch")).isEqualTo(on(11, 5, 8))
        assertThat(at("remind me tomorrow at 4 to stretch")).isEqualTo(on(11, 5, 16))
        // Today: whichever is still ahead.
        assertThat(at("remind me at 9 today to stretch")).isEqualTo(on(11, 4, 21))
    }

    @Test
    fun partsOfTheDayAndClockWords() {
        assertThat(at("remind me this evening to cook")).isEqualTo(on(11, 4, 18))
        assertThat(at("remind me tomorrow afternoon to cook")).isEqualTo(on(11, 5, 14))
        assertThat(at("remind me tomorrow evening at 7 to cook")).isEqualTo(on(11, 5, 19))
        assertThat(at("remind me at half past 4 tomorrow to cook")).isEqualTo(on(11, 5, 16, 30))
        assertThat(at("remind me at noon to cook")).isEqualTo(on(11, 4, 12))
        assertThat(at("remind me at midnight to cook")).isEqualTo(on(11, 5, 0))
    }

    @Test
    fun lengthsFromNow() {
        assertThat(at("remind me in 45 minutes to check the oven")).isEqualTo(on(11, 4, 10, 45))
        assertThat(at("remind me in 2 days to check the oven")).isEqualTo(on(11, 6, 9))
    }

    @Test
    fun dates() {
        assertThat(at("remind me on the 10th to renew")).isEqualTo(on(11, 10, 9))
        // Passed this month: next month's.
        assertThat(at("remind me on the 2nd to renew")).isEqualTo(on(12, 2, 9))
        // d/m, and across the year end.
        assertThat(at("remind me on 3/1 to renew")).isEqualTo(on(1, 3, 9, year = 2027))
        // "for 12/11" is a date, not 12 o'clock (as a rewrite says it, 2026-10-24).
        assertThat(at("set a reminder for 12/11 to renew")).isEqualTo(on(11, 12, 9))
        assertThat(at("remind me on 2026-11-20 at 8 pm to renew")).isEqualTo(on(11, 20, 20))
        // A date that doesn't exist asks; it doesn't throw.
        assertThat(at("remind me on 2026-02-30 at 9 to renew")).isInstanceOf(Resolved.Ask::class.java)
        assertThat(at("remind me on 31/11 to renew")).isInstanceOf(Resolved.Ask::class.java)
    }

    @Test
    fun hindi() {
        assertThat(at("kal subah saat baje yaad dilana gym jaana hai")).isEqualTo(on(11, 5, 7))
        assertThat(at("parso shaam 6 baje yaad dilana")).isEqualTo(on(11, 6, 18))
        assertThat(at("agle budhvaar yaad dilana")).isEqualTo(on(11, 11, 9))
        assertThat(at("kal saade paanch baje yaad dilana")).isEqualTo(on(11, 5, 17, 30))
    }

    @Test
    fun halfPastInEveryRomanSpelling() {
        // The voice bench's fraction fix (2026-10-29): "saadhe" lost its half hour (16:00), as "sade" and "saade" didn't.
        assertThat(at("kal saadhe chaar baje yaad dilana")).isEqualTo(on(11, 5, 16, 30))
        assertThat(at("kal sadhe chaar baje yaad dilana")).isEqualTo(on(11, 5, 16, 30))
        assertThat(at("kal sade chaar baje yaad dilana")).isEqualTo(on(11, 5, 16, 30))
        assertThat(at("kal saarhe chaar baje yaad dilana")).isEqualTo(on(11, 5, 16, 30))
        assertThat(at("kal sawa chaar baje yaad dilana")).isEqualTo(on(11, 5, 16, 15))
        assertThat(at("kal pone chaar baje yaad dilana")).isEqualTo(on(11, 5, 15, 45))
    }

    @Test
    fun hindiNumberWordsAsShrutiWritesThem() {
        // Shruti writes numbers as words, Hindi in Devanagari, English words in Latin, no
        // punctuation. The first two are its own transcripts of voice-bench clips (2026-12-11).
        assertThat(at("सुबह सात बजे का alarm लगाना", Kind.Alarm)).isEqualTo(on(11, 5, 7))
        assertThat(at("यह मुझे like कल शाम को न छ बजे का alarm लगा देना", Kind.Alarm)).isEqualTo(on(11, 5, 18))
        assertThat(at("कल सुबह छ बजे याद दिलाना")).isEqualTo(on(11, 5, 6))
        assertThat(at("कल सुबह साढ़े छ बजे का alarm लगा दो", Kind.Alarm)).isEqualTo(on(11, 5, 6, 30))
        // "बजकर … मिनट": the hour, then its minutes.
        assertThat(at("कल सुबह छ बजकर तीस मिनट का alarm लगा दो", Kind.Alarm)).isEqualTo(on(11, 5, 6, 30))
        assertThat(at("आज शाम पाँच बजकर पैंतालीस मिनट पर याद दिलाना")).isEqualTo(on(11, 4, 17, 45))
        assertThat(at("आज रात नौ बजकर पंद्रह मिनट पर याद दिलाना")).isEqualTo(on(11, 4, 21, 15))
        assertThat(at("कल सुबह सात बजकर चालीस मिनट पर उठा देना", Kind.Alarm)).isEqualTo(on(11, 5, 7, 40))
        assertThat(at("कल सुबह आठ बजकर पाँच मिनट पर उठा देना", Kind.Alarm)).isEqualTo(on(11, 5, 8, 5))
    }

    @Test
    fun asksRatherThanGuesses() {
        assertThat(at("remind me to buy milk")).isInstanceOf(Resolved.Ask::class.java)
        assertThat(at("remind me today to buy milk")).isInstanceOf(Resolved.Ask::class.java)
        assertThat(at("remind me today at 8 am to buy milk")).isInstanceOf(Resolved.Ask::class.java)
        assertThat(at("set an alarm for tomorrow", Kind.Alarm)).isInstanceOf(Resolved.Ask::class.java)
        assertThat(at("set an alarm for tomorrow morning", Kind.Alarm)).isInstanceOf(Resolved.Ask::class.java)
        // Tonight, said after 20:00 with no time.
        assertThat(at("remind me tonight to lock up", clock = LocalDateTime.of(2026, 11, 4, 21, 0))).isInstanceOf(Resolved.Ask::class.java)
    }

    @Test
    fun alarmsAndRepeats() {
        assertThat(at("wake me up at 6:30 am", Kind.Alarm)).isEqualTo(on(11, 5, 6, 30))
        assertThat(at("set an alarm for 10 a.m.", Kind.Alarm)).isEqualTo(on(11, 5, 10))
        assertThat(at("remind me at 8 P.M. to call", Kind.Reminder)).isEqualTo(on(11, 4, 20))
        assertThat(at("remind me at 7 a m tomorrow to call", Kind.Reminder)).isEqualTo(on(11, 5, 7))
        assertThat(at("remind me every day at 8 pm to take my pills")).isEqualTo(Resolved.At(LocalDateTime.of(2026, 11, 4, 20, 0), Rule.Daily))
        assertThat((at("remind me every weekday at 9 am to stand up") as Resolved.At).rule).isEqualTo(Rule.Weekdays)
    }

    /** Found by scoring on tool-check/times.txt (2026-10-24); the wording here is new. */
    @Test
    fun timesTxtBugs() {
        // Hindi lengths.
        assertThat(at("15 minute mein yaad dilana")).isEqualTo(on(11, 4, 10, 15))
        assertThat(at("do ghante mein yaad dilana")).isEqualTo(on(11, 4, 12))
        assertThat(at("aadhe ghante mein yaad dilana")).isEqualTo(on(11, 4, 10, 30))
        // Two parts to a length.
        assertThat(at("remind me in 1 hour 10 minutes to leave")).isEqualTo(on(11, 4, 11, 10))
        assertThat(at("remind me in 3 hours and 5 min to leave")).isEqualTo(on(11, 4, 13, 5))
        // Repeats said with a part of the day, or har.
        assertThat(at("remind me every evening to walk")).isEqualTo(Resolved.At(LocalDateTime.of(2026, 11, 4, 18, 0), Rule.Daily))
        assertThat(at("har shukravar 7 baje yaad dilana")).isEqualTo(Resolved.At(LocalDateTime.of(2026, 11, 6, 7, 0), Rule.Weekly))
        // Not one day: ask.
        assertThat(at("remind me at the weekend to clean")).isInstanceOf(Resolved.Ask::class.java)
        assertThat(at("remind me on tuesday and thursday at 6 to swim")).isInstanceOf(Resolved.Ask::class.java)
        // Today's weekday with a bare hour still ahead today (the said-day rule: 4 is 4 pm).
        assertThat(at("meeting on wednesday at 4", Kind.Event)).isEqualTo(on(11, 4, 16))
        assertThat(at("meeting on wednesday at 9", Kind.Event)).isEqualTo(on(11, 11, 9))
    }

    /** Waking words: a bare hour is the morning's (set v2); a part of the day still decides. */
    @Test
    fun wakingWords() {
        assertThat(at("wake me at 9", Kind.Alarm)).isEqualTo(on(11, 5, 9))
        assertThat(at("I have to get up at quarter to 6 on friday", Kind.Alarm)).isEqualTo(on(11, 6, 5, 45))
        assertThat(at("parso 4 baje jaga dena", Kind.Alarm)).isEqualTo(on(11, 6, 4))
        assertThat(at("shaam 5 baje utha dena", Kind.Alarm)).isEqualTo(on(11, 4, 17))
        // No waking word: the frozen rule.
        assertThat(at("alarm at 9", Kind.Alarm)).isEqualTo(on(11, 4, 21))
    }

    /** A rewrite with the calendar says both; the date wins, even when they disagree. */
    @Test
    fun aDateWinsOverItsWeekday() {
        assertThat(at("remind me on Friday 13 November at 10 to book tickets")).isEqualTo(on(11, 13, 10))
        assertThat(at("remind me on Monday 6 November to book tickets")).isEqualTo(on(11, 6, 9))
    }

    /** A1 (before the blind set): Devanagari, narso, dedh and dhai, baad, an event's span, raat 12. */
    @Test
    fun a1() {
        assertThat(at("कल सुबह सात बजे याद दिलाना")).isEqualTo(on(11, 5, 7))
        assertThat(at("परसों शाम ६ बजे याद दिलाना")).isEqualTo(on(11, 6, 18))
        assertThat(at("अगले शुक्रवार याद दिलाना")).isEqualTo(on(11, 6, 9))
        assertThat(at("साढ़े पाँच बजे उठा देना", Kind.Alarm)).isEqualTo(on(11, 5, 5, 30))
        assertThat(at("दस मिनट में याद दिलाना")).isEqualTo(on(11, 4, 10, 10))
        assertThat(at("narso yaad dilana")).isEqualTo(on(11, 7, 9))
        assertThat(at("narso shaam 4 baje yaad dilana")).isEqualTo(on(11, 7, 16))
        assertThat(at("dedh ghante baad yaad dilana")).isEqualTo(on(11, 4, 11, 30))
        assertThat(at("20 minute baad yaad dilana")).isEqualTo(on(11, 4, 10, 20))
        assertThat(at("kal dhai baje meeting", Kind.Event)).isEqualTo(on(11, 5, 14, 30))
        assertThat(at("dinner tomorrow from 7 to 9 pm", Kind.Event)).isEqualTo(on(11, 5, 19))
        assertThat(at("raat 12 baje yaad dilana")).isEqualTo(on(11, 5, 0))
        // After a day it asks (the user's decision, 2026-11-16): aNightHourFromTwelveToFourAfterADayAsks.
        assertThat(at("kal raat 12 baje yaad dilana")).isInstanceOf(Resolved.Ask::class.java)
    }

    /** The user's rules (2026-10-25): a bare hour for today is the nearest ahead outside 00:00-04:59; alarms with a day 5-11 am, 1-4 pm. */
    @Test
    fun bareHours2() {
        fun alarm(text: String, h: Int, m: Int = 0) = at(text, Kind.Alarm, clock = LocalDateTime.of(2026, 11, 4, h, m))
        fun remind(text: String, h: Int, m: Int = 0) = at(text, Kind.Reminder, clock = LocalDateTime.of(2026, 11, 4, h, m))
        // For today: the nearest half still ahead, never 00:00-04:59 unless said.
        assertThat(alarm("alarm for 5:45", 3)).isEqualTo(on(11, 4, 5, 45))
        assertThat(alarm("alarm at 7", 5)).isEqualTo(on(11, 4, 7))
        assertThat(alarm("alarm at 7", 8)).isEqualTo(on(11, 4, 19))
        assertThat(alarm("alarm at 7", 20)).isEqualTo(on(11, 5, 7))
        assertThat(alarm("alarm at 2", 10)).isEqualTo(on(11, 4, 14))
        assertThat(alarm("alarm at 2", 15)).isEqualTo(on(11, 5, 14))
        assertThat(remind("remind me at 12 to eat", 13)).isEqualTo(on(11, 5, 12))
        assertThat(remind("remind me at 3 to call", 23)).isEqualTo(on(11, 5, 15))
        assertThat(at("add a call today at 1", Kind.Event, clock = LocalDateTime.of(2026, 11, 4, 10, 0))).isEqualTo(on(11, 4, 13))
        // Said explicitly, the small hours are fine: 2 am, raat 2 baje, 02:30.
        assertThat(alarm("alarm at 2 am", 22)).isEqualTo(on(11, 5, 2))
        assertThat(alarm("raat 2 baje ka alarm", 22)).isEqualTo(on(11, 5, 2))
        assertThat(alarm("alarm at 02:30", 22)).isEqualTo(on(11, 5, 2, 30))
        assertThat(alarm("alarm at 14:00", 10)).isEqualTo(on(11, 4, 14))
        // With a day: alarms 5-11 am, 12 noon, 1-4 pm.
        assertThat(alarm("alarm 6:30 tomorrow", 23, 50)).isEqualTo(on(11, 5, 6, 30))
        assertThat(alarm("alarm at 5 tomorrow", 10)).isEqualTo(on(11, 5, 5))
        assertThat(alarm("alarm at 4 tomorrow", 10)).isEqualTo(on(11, 5, 16))
        assertThat(alarm("alarm at 12 on friday", 10)).isEqualTo(on(11, 6, 12))
        // Said otherwise, as said: am or pm, a part of the day, a waking word.
        assertThat(alarm("alarm for 5:45 pm", 3)).isEqualTo(on(11, 4, 17, 45))
        assertThat(alarm("wake me at 5:45", 3)).isEqualTo(on(11, 4, 5, 45))
        assertThat(alarm("alarm at 6 in the evening tomorrow", 10)).isEqualTo(on(11, 5, 18))
        // Reminders keep their day rule: kal 6 baje is 6 pm; the alarm is 6 am.
        assertThat(at("kal 6 baje yaad dilana")).isEqualTo(on(11, 5, 18))
        assertThat(at("kal 6 baje ka alarm", Kind.Alarm)).isEqualTo(on(11, 5, 6))
    }

    /** The gaps blind-1 showed (2026-10-29), in new wording. */
    @Test
    fun blindOneGaps() {
        // Monthly on a day of the month: the next such date (today Wednesday 4 Nov, 10:00).
        assertThat(at("remind me every month on the 4th to pay rent")).isEqualTo(Resolved.At(LocalDateTime.of(2026, 12, 4, 9, 0), Rule.Monthly))
        assertThat(at("remind me every month on the 20th at 6 pm to back up the phone")).isEqualTo(Resolved.At(LocalDateTime.of(2026, 11, 20, 18, 0), Rule.Monthly))
        assertThat(at("har mahine 10 tarikh ko yaad dilana")).isInstanceOf(Resolved.At::class.java)
        // A past year asks; a coming one is that date.
        assertThat(at("remind me on 8 june 2025 to renew")).isInstanceOf(Resolved.Ask::class.java)
        assertThat(at("remind me on June 8, 2025 to renew")).isInstanceOf(Resolved.Ask::class.java)
        assertThat(at("remind me on 8 june 2027 to renew")).isEqualTo(on(6, 8, 9, year = 2027))
        // Typed tomorrows.
        assertThat(at("remind me tmrw at 8 am to call")).isEqualTo(on(11, 5, 8))
        assertThat(at("remind me tommorow at 8 am to call")).isEqualTo(on(11, 5, 8))
        // Weekdays as spelled in Latin letters.
        assertThat(at("budhwar ko yaad dilana", clock = LocalDateTime.of(2026, 11, 2, 10, 0))).isEqualTo(on(11, 4, 9))
        assertThat(at("guruwaar ko yaad dilana")).isEqualTo(on(11, 5, 9))
        assertThat(at("itwar ko yaad dilana")).isEqualTo(on(11, 8, 9))
        // har weekday is every weekday.
        assertThat((at("har weekday subah 8 baje yaad dilana") as Resolved.At).rule).isEqualTo(Rule.Weekdays)
    }

    @Test
    fun agendaDays() {
        assertThat(at("what's on tomorrow", Kind.Agenda)).isEqualTo(Resolved.Day(LocalDate.of(2026, 11, 5)))
        assertThat(at("what do I have on saturday", Kind.Agenda)).isEqualTo(Resolved.Day(LocalDate.of(2026, 11, 7)))
        assertThat(at("what's on my calendar", Kind.Agenda)).isEqualTo(Resolved.Day(LocalDate.of(2026, 11, 4)))
    }

    @Test
    fun spelledOutMinutes() {
        val four = LocalDateTime.of(2026, 11, 4, 16, 0)
        assertThat(at("remind me at seven thirty to stretch", clock = four)).isEqualTo(on(11, 4, 19, 30))
        assertThat(at("wake me up at six fifteen", Kind.Alarm, four)).isEqualTo(on(11, 5, 6, 15))
        assertThat(at("remind me at ten forty five pm to lock the door", clock = four)).isEqualTo(on(11, 4, 22, 45))
        assertThat(at("remind me tomorrow at eight oh five to call the bank")).isEqualTo(on(11, 5, 8, 5))
        assertThat(at("call the bank at 9 thirty tomorrow")).isEqualTo(on(11, 5, 9, 30))
        // Already read before, unchanged.
        assertThat(at("remind me at quarter to eight tonight to feed the cat")).isEqualTo(on(11, 4, 19, 45))
        assertThat(at("remind me at half past six tomorrow evening")).isEqualTo(on(11, 5, 18, 30))
        assertThat(at("kal saade saat baje yaad dilana")).isEqualTo(on(11, 5, 7, 30))
        // A length isn't a time.
        assertThat(at("remind me in twenty minutes to check the oven")).isEqualTo(on(11, 4, 10, 20))
    }

    // --- 0.3-beta.2: the date reader's logged misses (clk04, trp02, trp04, trp05, content-blind's
    // "12 March at 11"), each in other words than the spent sets'.

    @Test
    fun anHourWithMinutesInWordsKeepsItsMinutes() {
        assertThat(at("wake me up at seven thirty tomorrow", Kind.Alarm)).isEqualTo(on(11, 5, 7, 30))
        assertThat(at("remind me at eight fifteen tomorrow to call the bank")).isEqualTo(on(11, 5, 8, 15))
    }

    @Test
    fun aDateBeforeTheTimeIsntTheHour() {
        assertThat(at("put the dentist on my calendar for 12 March at 11", Kind.Event)).isEqualTo(on(3, 12, 11, year = 2027))
        assertThat(at("book the vet for 20 november at 4", Kind.Event)).isEqualTo(on(11, 20, 16))
    }

    @Test
    fun aTimeInsideTheWordsToSendOrWriteIsntTheRequests() {
        // The reminder's own time wins over one in what it says.
        assertThat(at("remind me at 8 tonight that my train leaves at 9:15 tomorrow")).isEqualTo(on(11, 4, 20))
        // A message's time is the message's: the request has none.
        assertThat(at("text Ravi I'll be there by 6")).isInstanceOf(Resolved.Ask::class.java)
        assertThat(at("Neha ko message karo meeting kal 3 baje hai")).isInstanceOf(Resolved.Ask::class.java)
        assertThat(at("message Arjun saying dinner is at 9")).isInstanceOf(Resolved.Ask::class.java)
        // A time outside the message is the request's; a reminder with only its content's time keeps it.
        assertThat(at("text Asha at 6 pm that the gate is open")).isEqualTo(on(11, 4, 18))
        // As the time guard reads it, the words to keep already out.
        assertThat(at("text Asha at 6 pm that")).isEqualTo(on(11, 4, 18))
        assertThat(at("remind me that the plumber comes tomorrow at 4")).isEqualTo(on(11, 5, 16))
    }

    @Test
    fun ordinalDatesAreRead() {
        assertThat(at("remind me on the fifth of December to pay rent")).isEqualTo(on(12, 5, 9))
        assertThat(at("remind me on the twenty first at 6 pm")).isEqualTo(on(11, 21, 18))
        assertThat(at("remind me on the 15th to renew the insurance")).isEqualTo(on(11, 15, 9))
        assertThat(at("remind me 15th ko rent dena hai")).isEqualTo(on(11, 15, 9))
        assertThat(at("15 तारीख को किराया याद दिलाना")).isEqualTo(on(11, 15, 9))
        assertThat(at("18 tareekh ko shaam 7 baje sangeet", Kind.Event)).isEqualTo(on(11, 18, 19))
    }

    @Test
    fun annuallyAndYearlyRepeatOnTheirDate() {
        // An event with no time said is all day, on its next date (2026-12-29: yearly events are made now).
        assertThat(at("Maa's birthday on 9 March annually", Kind.Event)).isEqualTo(Resolved.Day(LocalDate.of(2027, 3, 9), DateResolver.Rule.Yearly))
        assertThat(at("anniversary every year on the 2nd of February", Kind.Event)).isEqualTo(Resolved.Day(LocalDate.of(2027, 2, 2), DateResolver.Rule.Yearly))
        assertThat(at("har saal 20 november ko bhaiya ka birthday", Kind.Event)).isEqualTo(Resolved.Day(LocalDate.of(2026, 11, 20), DateResolver.Rule.Yearly))
        // With a time, at it; a reminder with none at the default hour, as before.
        assertThat(at("dinner for our anniversary every year on 2 February at 8 pm", Kind.Event)).isEqualTo(Resolved.At(LocalDateTime.of(2027, 2, 2, 20, 0), DateResolver.Rule.Yearly))
        assertThat(at("remind me about Maa's birthday every year on 9 March")).isEqualTo(Resolved.At(LocalDateTime.of(2027, 3, 9, 9, 0), DateResolver.Rule.Yearly))
    }
}
