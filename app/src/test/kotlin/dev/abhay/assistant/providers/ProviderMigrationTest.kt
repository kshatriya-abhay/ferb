package dev.abhay.assistant.providers

import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.testing.FakeApp
import dev.abhay.assistant.tools.CreateNote
import dev.abhay.assistant.tools.ToolConfig
import org.junit.Test

/**
 * An upgrade from 0.2.x keeps the user's choices: they were options of the Notes and Calendar
 * tools (prefs "tools"), and are now the providers' (prefs "providers").
 */
class ProviderMigrationTest {
    /** Exactly as 0.2's ToolConfig.toJson wrote them (Android's JSONObject keeps insertion order). */
    private val markdown = """{"v":2,"options":{"save_to":"folder"}}"""
    private val keep = """{"v":2,"options":{}}"""
    private val calendar = """{"v":2,"enabled":true,"options":{"calendar":"7"}}"""
    /** From before 2026-11-16 (0.1.x): every value saved, no "v". */
    private val old = """{"enabled":true,"always_confirm":false,"run_from":0.3,"options":{"save_to":"keep"}}"""
    private val oldClock = """{"enabled":true,"always_confirm":false,"run_from":0.3,"options":{"clock":"system_clock"}}"""

    private fun phone(vararg tools: Pair<String, String>) = FakeApp.PrefsContext().also { context ->
        context.getSharedPreferences("tools", 0).edit().apply { tools.forEach { (name, json) -> putString("tool.$name", json) } }.apply()
    }
    private fun FakeApp.PrefsContext.providers() = (getSharedPreferences("providers", 0) as FakeApp.MemoryPrefs).values.toMap()

    @Test
    fun markdownAndTheCalendarAreKept() {
        val context = phone("create_note" to markdown, "add_event" to calendar)
        assertThat(ProviderSettings(context).choice.value).isEqualTo(ProviderChoice(mapOf(Domain.Notes to MarkdownNotes.id), calendar = "7"))
    }

    @Test
    fun runTwiceItEndsTheSame() {
        val context = phone("create_note" to markdown, "add_event" to calendar)
        val first = ProviderSettings(context).choice.value
        val saved = context.providers()
        assertThat(ProviderSettings(context).choice.value).isEqualTo(first)
        assertThat(context.providers()).isEqualTo(saved)
    }

    @Test
    fun markdownWithNoFolderStaysMarkdown() {
        // No notes folder picked (prefs "notes" empty): not moved to the notes app (the user's decision).
        val choice = ProviderSettings(phone("create_note" to markdown)).choice.value
        val state = Providers.state(CreateNote, ToolConfig.defaults(CreateNote), choice, ProviderFacts(notesApp = true, folder = false))
        assertThat(state).isEqualTo(ToolState.Unavailable(Providers.PICK_FOLDER, Fix.PickFolder))
    }

    @Test
    fun theNotesAppAndTheOneClockLeaveNothingChosen() {
        // Nothing to keep: the defaults are what they chose.
        for (context in listOf(phone("create_note" to keep), phone("create_note" to old, "set_alarm" to oldClock, "set_timer" to oldClock), phone())) {
            assertThat(ProviderSettings(context).choice.value).isEqualTo(ProviderChoice())
        }
    }

    @Test
    fun onceMigratedTheOldOptionsAreNotReadAgain() {
        val context = phone("create_note" to markdown)
        ProviderSettings(context).choose(Domain.Notes, NotesApp.id)
        // The Notes tool's old save still says Markdown; the user's newer choice wins.
        assertThat(ProviderSettings(context).choice.value.chosen[Domain.Notes]).isEqualTo(NotesApp.id)
    }

    @Test
    fun aToolsOldOptionsReadAsItsDefaultsAndGoOnItsNextSave() {
        val config = ToolConfig.fromJson(markdown, CreateNote)
        assertThat(config).isEqualTo(ToolConfig.defaults(CreateNote))
        assertThat(config.toJson(CreateNote)).doesNotContain("options")
    }
}
