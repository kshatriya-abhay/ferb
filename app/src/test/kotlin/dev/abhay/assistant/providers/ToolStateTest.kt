package dev.abhay.assistant.providers

import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.tools.AddEvent
import dev.abhay.assistant.tools.AddToList
import dev.abhay.assistant.tools.CheckOff
import dev.abhay.assistant.tools.CreateNote
import dev.abhay.assistant.tools.Flashlight
import dev.abhay.assistant.tools.SetAlarm
import dev.abhay.assistant.tools.SetTimer
import dev.abhay.assistant.tools.ShowAgenda
import dev.abhay.assistant.tools.ShowAlarms
import dev.abhay.assistant.tools.ShowList
import dev.abhay.assistant.tools.Tool
import dev.abhay.assistant.tools.ToolConfig
import org.junit.Test

/** Whether a tool can run with the providers chosen: derived each time, never stored. */
class ToolStateTest {
    private val google = InstalledClock(Clocks.GOOGLE, "Clock", showsAlarms = true)
    private val simple = InstalledClock("com.better.alarm", "Simple Alarm Clock", showsAlarms = false)
    private val phone = ProviderFacts(clocks = listOf(google), notesApp = true, obsidian = true, folder = true)
    private val markdown = ProviderChoice(mapOf(Domain.Notes to MarkdownNotes.id))

    private fun on(tool: Tool) = ToolConfig.defaults(tool).copy(enabled = true)
    private fun state(tool: Tool, facts: ProviderFacts = phone, choice: ProviderChoice = ProviderChoice(), config: ToolConfig = on(tool)) =
        Providers.state(tool, config, choice, facts)
    private fun why(tool: Tool, facts: ProviderFacts = phone, choice: ProviderChoice = ProviderChoice()) =
        (state(tool, facts, choice) as ToolState.Unavailable)

    @Test
    fun onWhenTheProviderCanDoIt() {
        listOf(SetAlarm, SetTimer, ShowAlarms, CreateNote, AddToList, ShowList, CheckOff, ShowAgenda, AddEvent, Flashlight)
            .forEach { assertThat(state(it, choice = markdown)).isEqualTo(ToolState.On) }
    }

    @Test
    fun offBeatsUnavailable() {
        assertThat(state(SetAlarm, ProviderFacts(), config = ToolConfig.defaults(SetAlarm).copy(enabled = false))).isEqualTo(ToolState.Off)
    }

    @Test
    fun noClockAppIsUnavailableAndNotRouted() {
        val none = why(SetAlarm, phone.copy(clocks = emptyList()))
        assertThat(none.why).isEqualTo("No clock app on this phone takes alarms from other apps")
        assertThat(none.fix).isEqualTo(Fix.ChooseProvider)
        assertThat(none.routed).isFalse()
    }

    @Test
    fun aChosenClockThatsGoneSaysSoRatherThanUsingAnother() {
        val gone = why(SetAlarm, phone, ProviderChoice(mapOf(Domain.Clock to "com.better.alarm")))
        assertThat(gone.why).isEqualTo("The clock app chosen in Providers isn't on this phone")
        assertThat(gone.fix).isEqualTo(Fix.ChooseProvider)
    }

    @Test
    fun aClockThatCantDoItMakesOnlyThatToolUnavailable() {
        val facts = phone.copy(clocks = listOf(google, simple))
        val choice = ProviderChoice(mapOf(Domain.Clock to "com.better.alarm"))
        assertThat(state(SetAlarm, facts, choice)).isEqualTo(ToolState.On)
        assertThat(why(SetTimer, facts, choice).why).isEqualTo("Simple Alarm Clock can't start timers")
        assertThat(why(ShowAlarms, facts, choice).why).isEqualTo("Simple Alarm Clock can't show alarms")
    }

    @Test
    fun markdownWithoutAFolderAsksForOneAndStaysRouted() {
        // The user's decision (2026-11-28): Markdown stays Markdown; its tools say "Pick a notes folder".
        val noFolder = phone.copy(folder = false)
        for (tool in listOf(CreateNote, AddToList, ShowList, CheckOff)) {
            val blocked = why(tool, noFolder, markdown)
            assertThat(blocked.why).isEqualTo(Providers.PICK_FOLDER)
            assertThat(blocked.fix).isEqualTo(Fix.PickFolder)
            // Still sent to Needle 3: the call's own reply offers the picker, in the chat.
            assertThat(blocked.routed).isTrue()
        }
        // The notes app needs no folder.
        assertThat(state(CreateNote, noFolder)).isEqualTo(ToolState.On)
    }

    @Test
    fun theNotesAppMissingIsUnavailable() {
        assertThat(why(CreateNote, phone.copy(notesApp = false)).why).isEqualTo("No notes app on this phone takes notes from other apps (Google Keep does)")
        assertThat(state(CreateNote, phone.copy(notesApp = false), markdown)).isEqualTo(ToolState.On)
    }

    @Test
    fun theUsersSwitchSurvivesAProviderThatCantAndComesBackWithOneThatCan() {
        val facts = phone.copy(clocks = listOf(google, simple))
        val config = on(SetTimer)
        assertThat(state(SetTimer, facts, ProviderChoice(mapOf(Domain.Clock to "com.better.alarm")), config)).isInstanceOf(ToolState.Unavailable::class.java)
        assertThat(config.enabled).isTrue()
        assertThat(state(SetTimer, facts, ProviderChoice(mapOf(Domain.Clock to Clocks.GOOGLE)), config)).isEqualTo(ToolState.On)
    }

    @Test
    fun toolsWithoutAProviderDontCare() {
        assertThat(state(Flashlight, ProviderFacts())).isEqualTo(ToolState.On)
        assertThat(ToolState.On.routed).isTrue()
        assertThat(ToolState.Off.routed).isFalse()
    }

    @Test
    fun onlyToolsTheirProvidersServeReachNeedleAndARequestForAnotherSaysWhy() {
        val facts = phone.copy(clocks = listOf(simple), folder = false)
        val tools = listOf(SetAlarm, SetTimer, ShowAlarms, AddToList, Flashlight)
        val configs = tools.associate { it.name to on(it) }
        val (routed, unrouted) = Providers.routed(tools, configs, markdown, facts)
        // Lists without the folder still reach it: their reply offers the picker.
        assertThat(routed).containsExactly(SetAlarm, AddToList, Flashlight).inOrder()
        assertThat(unrouted).containsExactly(SetTimer, ShowAlarms).inOrder()
        // No other clock installed: nothing to choose, so the reply doesn't send you to Providers.
        assertThat(Providers.whyNot("set a timer for 10 minutes", unrouted, configs, markdown, facts)?.text)
            .isEqualTo("Timers: Simple Alarm Clock can't start timers.")
        assertThat(Providers.whyNot("turn on the torch", unrouted, configs, markdown, facts)).isNull()
    }

    @Test
    fun theReplyNamesAnotherProviderOnlyWhenOneCouldDoIt() {
        fun why(tool: Tool, facts: ProviderFacts, choice: ProviderChoice = ProviderChoice()) =
            Providers.whyNot(tool.keywords.first(), listOf(tool), mapOf(tool.name to on(tool)), choice, facts)?.text
        val simpleChosen = ProviderChoice(mapOf(Domain.Clock to "com.better.alarm"))
        assertThat(why(SetTimer, phone.copy(clocks = listOf(simple, google)), simpleChosen))
            .isEqualTo("Timers: Simple Alarm Clock can't start timers. Choose Clock in Settings → Providers.")
        assertThat(why(SetAlarm, phone.copy(clocks = emptyList()))).isEqualTo("Alarms: ${Providers.NO_CLOCK}.")
        assertThat(why(CreateNote, phone.copy(notesApp = false)))
            .isEqualTo("Notes: ${Providers.NO_NOTES_APP}. Choose ${MarkdownNotes.label} in Settings → Providers.")
    }

    @Test
    fun anUnmeasuredClockThatDeclaresTimersRunsThem() {
        val oem = InstalledClock("com.android.deskclock", "Clock", showsAlarms = true, setsTimers = true)
        assertThat(state(SetTimer, phone.copy(clocks = listOf(oem)))).isEqualTo(ToolState.On)
    }
}
