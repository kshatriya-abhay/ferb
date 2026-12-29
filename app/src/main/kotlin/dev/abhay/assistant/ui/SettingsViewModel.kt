package dev.abhay.assistant.ui

import android.app.Application
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import dev.abhay.assistant.voice.GeminiSetup
import dev.abhay.assistant.voice.GeminiWatch
import dev.abhay.assistant.pipeline.ModelChoice
import dev.abhay.assistant.link.LinkStatus
import dev.abhay.assistant.pipeline.AudioStep
import dev.abhay.assistant.pipeline.Pipeline
import dev.abhay.assistant.pipeline.RewriteStep
import dev.abhay.assistant.pipeline.ToolStep
import dev.abhay.assistant.AssistantApp
import dev.abhay.assistant.tools.ToolConfig
import dev.abhay.assistant.providers.Domain
import dev.abhay.assistant.providers.ProviderChoice
import dev.abhay.assistant.providers.ProviderFacts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * Settings' one view model: the tool draft ([draft], [update], [save]: one draft across the Tools
 * list and every tool's page, saved together; each request gives Needle 3 the tools it mentions,
 * from the saved set, so nothing needs reloading), and the app's other settings passed through as
 * they are (the pipeline, Gemini Nano, Ferb Link, onboarding, notes).
 */
class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AssistantApp
    private val settings = app.toolSettings

    /** Ferb Link (Settings → Ferb Link), for its page and for the steps that use it. */
    val link = app.link
    /** How Ferb understands you (Settings): each step as chosen, and the steps in use. Saved at once. */
    private val steps = app.pipeline
    val pipeline: StateFlow<Pipeline> = steps.pipeline
    /** The model choice ([dev.abhay.assistant.pipeline.Saved.model]), or none when the steps were changed under Advanced. */
    val chosen get() = steps.saved
    val abilities get() = steps.abilities
    /**
     * The model choice. Picking Gemini Nano while it's still to download starts the download
     * ([download] false: only saved, as onboarding's Next saves the choice shown).
     */
    fun setModel(model: ModelChoice, download: Boolean = true) {
        steps.setModel(model)
        if (download && model.waitsForGemini(steps.abilities.value) && nano.setup.value.needsSetUp) nano.setUp()
    }
    fun linkChanged(status: LinkStatus, heard: Boolean? = null) = steps.linkChanged(app.linkState(status), heard)
    fun setAudio(step: AudioStep) = steps.setAudio(step)

    fun setRewrite(step: RewriteStep) = steps.setRewrite(step)
    fun setTools(step: ToolStep) = steps.setTools(step)
    /** Gemini Nano's setup (Settings → Gemini Nano): what's on the phone, and download progress. */
    private val nano = app.nanoEars
    val gemini: StateFlow<GeminiSetup> = nano.setup
    /** Waiting for its download: until ready, given up (Try again), or ready while Ferb waited. */
    val geminiWatch: StateFlow<GeminiWatch> = nano.watch
    fun checkGemini() {
        viewModelScope.launch {
            app.followGemini()
            ChatSession.followGemini(app.nanoEars.watch)
            nano.refresh()
        }
    }
    fun setUpGemini() = nano.setUp()
    fun setUpGeminiSpeech() = nano.setUpSpeech()
    fun setUpGeminiRewrite() = nano.setUpRewrite()

    val saved: StateFlow<Map<String, ToolConfig>> = settings.configs

    /** How long the chat is kept (Settings → Chat history). */
    val chatKeep: StateFlow<dev.abhay.assistant.chat.Keep> = app.chatKeep.keep

    /** Keeps the chat for [keep] from now: what's older is deleted at once, from the chat and its file. */
    fun setChatKeep(keep: dev.abhay.assistant.chat.Keep) {
        app.chatKeep.set(keep)
        ChatSession.keepChanged(keep, java.time.Instant.now())
        val records = ChatSession.state.value.records()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { app.chatLog.save(records) }
    }

    /** The one-time tips (a tool's page has one), and "Show tips again". */
    val onboarding = app.onboarding

    /** The notes folder (Settings → Providers), picked at once, apart from the draft. */
    val notes = app.notes

    /** The providers chosen (Settings → Providers), saved at once, apart from the draft. */
    val providers: StateFlow<ProviderChoice> = app.providers.choice
    fun choose(domain: Domain, id: String) = app.providers.choose(domain, id)
    fun chooseCalendar(id: String) = app.providers.chooseCalendar(id)

    /** What's on the phone now (package queries, the folder's grant): call off the main thread. */
    fun facts(): ProviderFacts = app.providerLookup.facts()

    /**
     * The user's unsaved edits, by tool: only the fields they changed ([ToolEdit]). The draft is the
     * saved set with those fields over it, so a tool turned on elsewhere (the chat's "Turn on")
     * shows here at once and isn't an unsaved change, Save doesn't write a stale copy over it
     * (review P2-133), and an edit undone drops out (review P2-154: a switch flipped on and off
     * kept the whole config as it was, hiding the chat's change).
     */
    private val edits = MutableStateFlow(emptyMap<String, ToolEdit>())
    val draft: StateFlow<Map<String, ToolConfig>> =
        combine(saved, edits, ::merged).stateIn(viewModelScope, SharingStarted.Eagerly, saved.value)

    private fun merged(saved: Map<String, ToolConfig>, edits: Map<String, ToolEdit>) =
        saved.mapValues { (name, config) -> edits[name]?.over(config) ?: config }

    fun update(name: String, change: (ToolConfig) -> ToolConfig) = edits.update { e ->
        val was = saved.value.getValue(name)
        val edit = ToolEdit.of(was, change(e[name]?.over(was) ?: was))
        if (edit.none) e - name else e + (name to edit)
    }

    fun save() {
        settings.save(merged(saved.value, edits.value))
        edits.value = emptyMap()
    }

    /**
     * Turns these tools on or off and saves that at once, outside the draft (setup's tools page):
     * the draft's other unsaved changes stay unsaved.
     */
    fun setEnabled(names: Collection<String>, on: Boolean) {
        settings.save(saved.value + names.associateWith { saved.value.getValue(it).copy(enabled = on) })
        edits.update { e -> e.mapValues { (name, edit) -> if (name in names) edit.copy(enabled = null) else edit }.filterValues { !it.none } }
    }

    fun discard() {
        edits.value = emptyMap()
    }
}

/** A tool's unsaved edit: the fields the user changed, null for those as saved (review P2-154). */
internal data class ToolEdit(
    val enabled: Boolean? = null,
    val alwaysConfirm: Boolean? = null,
    val runFrom: Double? = null,
    val keywords: List<String>? = null,
) {
    val none get() = this == ToolEdit()

    fun over(saved: ToolConfig) = saved.copy(
        enabled = enabled ?: saved.enabled,
        alwaysConfirm = alwaysConfirm ?: saved.alwaysConfirm,
        runFrom = runFrom ?: saved.runFrom,
        keywords = keywords ?: saved.keywords,
    )

    companion object {
        /** [edited] against [saved]: only what differs. */
        fun of(saved: ToolConfig, edited: ToolConfig) = ToolEdit(
            enabled = edited.enabled.takeIf { it != saved.enabled },
            alwaysConfirm = edited.alwaysConfirm.takeIf { it != saved.alwaysConfirm },
            runFrom = edited.runFrom.takeIf { it != saved.runFrom },
            keywords = edited.keywords.takeIf { it != saved.keywords },
        )
    }
}
