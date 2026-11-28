package dev.abhay.assistant.providers

import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.tools.Flashlight
import dev.abhay.assistant.tools.SetAlarm
import dev.abhay.assistant.tools.SetTimer
import dev.abhay.assistant.tools.ShowAlarms
import dev.abhay.assistant.tools.Tools
import org.junit.Test

/** The catalogue: which apps do the work, what each can do, and which one a domain uses. */
class ProvidersTest {
    private val google = InstalledClock(Clocks.GOOGLE, "Clock", showsAlarms = true)
    private val fossify = InstalledClock("org.fossify.clock", "Fossify Clock", showsAlarms = true)
    private val chrono = InstalledClock("com.vicolo.chrono", "Chrono", showsAlarms = true)
    private val simple = InstalledClock("com.better.alarm", "Simple Alarm Clock", showsAlarms = false)
    private val oem = InstalledClock("com.android.deskclock", "Clock", showsAlarms = true)
    private val bare = InstalledClock("com.example.clock", "Bare Clock", showsAlarms = false)

    private fun clock(facts: ProviderFacts, choice: ProviderChoice = ProviderChoice()) =
        (Providers.resolve(Domain.Clock, choice, facts) as Resolved.Found).provider as ClockApp

    @Test
    fun eachClockCanDoWhatWasMeasured() {
        // ferb-link's emulator measurements ("Research - Clock apps and alarm intents", 2026-11-28).
        assertThat(Clocks.of(google).can).containsExactly(Capability.AlarmSet, Capability.AlarmShow, Capability.AlarmDismiss, Capability.TimerSet, Capability.TimerShow)
        for (c in listOf(fossify, chrono)) assertThat(Clocks.of(c).can).containsExactly(Capability.AlarmSet, Capability.AlarmShow, Capability.TimerSet, Capability.TimerShow)
        assertThat(Clocks.of(simple).can).containsExactly(Capability.AlarmSet)
    }

    @Test
    fun anUnknownClockSetsAlarmsAndShowsThemOnlyIfItSaysSo() {
        assertThat(Clocks.of(oem).can).containsExactly(Capability.AlarmSet, Capability.AlarmShow)
        assertThat(Clocks.of(bare).can).containsExactly(Capability.AlarmSet)
        // Never dismiss: a declared action isn't a working one (HyperOS's clock, 2026-10-07).
        assertThat(Clocks.of(oem.copy(showsAlarms = true)).can).doesNotContain(Capability.AlarmDismiss)
    }

    @Test
    fun withNothingChosenTheClockIsGooglesThenAKnownOneThenAnyOther() {
        assertThat(clock(ProviderFacts(clocks = listOf(bare, simple, google))).packageName).isEqualTo(Clocks.GOOGLE)
        assertThat(clock(ProviderFacts(clocks = listOf(bare, chrono, fossify))).packageName).isEqualTo("org.fossify.clock")
        assertThat(clock(ProviderFacts(clocks = listOf(bare, oem))).packageName).isEqualTo("com.example.clock")
        // Chosen: that one, whatever else is installed.
        assertThat(clock(ProviderFacts(clocks = listOf(google, simple)), ProviderChoice(mapOf(Domain.Clock to "com.better.alarm"))).packageName).isEqualTo("com.better.alarm")
        assertThat(Providers.resolve(Domain.Clock, ProviderChoice(), ProviderFacts())).isInstanceOf(Resolved.Missing::class.java)
    }

    @Test
    fun theClocksOfferedAreTheInstalledOnesInThatOrder() {
        val offered = Providers.offered(Domain.Clock, ProviderFacts(clocks = listOf(bare, simple, google)), ProviderChoice())
        assertThat(offered.map { it.id }).containsExactly(Clocks.GOOGLE, "com.better.alarm", "com.example.clock").inOrder()
    }

    @Test
    fun notesGoToTheNotesAppUntilMarkdownIsChosen() {
        assertThat(Providers.resolve(Domain.Notes, ProviderChoice(), ProviderFacts(notesApp = true))).isEqualTo(Resolved.Found(NotesApp))
        assertThat(Providers.resolve(Domain.Notes, ProviderChoice(mapOf(Domain.Notes to MarkdownNotes.id)), ProviderFacts())).isEqualTo(Resolved.Found(MarkdownNotes))
        // An id no provider has (a later version's, or garbage) means the default.
        assertThat(Providers.resolve(Domain.Notes, ProviderChoice(mapOf(Domain.Notes to "gone")), ProviderFacts(notesApp = true))).isEqualTo(Resolved.Found(NotesApp))
    }

    @Test
    fun theNotesChoicesAsTheUserSeesThem() {
        // As the Notes tool's "Save notes to" was: the notes app always; Markdown notes only with
        // Obsidian installed, or while it's the one chosen.
        assertThat(NotesApp.description).contains("Google Keep")
        assertThat(MarkdownNotes.label).isEqualTo("Markdown notes (powered by Obsidian)")
        assertThat(Providers.offered(Domain.Notes, ProviderFacts(), ProviderChoice())).containsExactly(NotesApp)
        assertThat(Providers.offered(Domain.Notes, ProviderFacts(obsidian = true), ProviderChoice())).containsExactly(NotesApp, MarkdownNotes).inOrder()
        assertThat(Providers.offered(Domain.Notes, ProviderFacts(), ProviderChoice(mapOf(Domain.Notes to MarkdownNotes.id)))).containsExactly(NotesApp, MarkdownNotes).inOrder()
    }

    @Test
    fun listsAreMarkdownAndTheCalendarIsThePhones() {
        assertThat(Providers.resolve(Domain.Lists, ProviderChoice(), ProviderFacts())).isEqualTo(Resolved.Found(MarkdownNotes))
        assertThat(Providers.resolve(Domain.Calendar, ProviderChoice(), ProviderFacts())).isEqualTo(Resolved.Found(PhoneCalendar))
    }

    @Test
    fun eachToolNeedsOneDomainAndTheClockToolsTheClock() {
        Tools.all.forEach { tool -> assertThat(tool.needs.map { it.domain }.distinct().size).isAtMost(1) }
        listOf(SetAlarm, SetTimer, ShowAlarms).forEach { assertThat(it.domain).isEqualTo(Domain.Clock) }
        assertThat(Flashlight.needs).isEmpty()
        assertThat(Flashlight.domain).isNull()
    }
}
