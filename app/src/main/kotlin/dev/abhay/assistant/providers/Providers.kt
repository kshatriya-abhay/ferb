package dev.abhay.assistant.providers

import dev.abhay.assistant.tools.Tool
import dev.abhay.assistant.tools.ToolConfig
import dev.abhay.assistant.tools.ToolRouter
import dev.abhay.assistant.tools.of

/**
 * The apps that do a tool's work, chosen once per [Domain] (Settings → Providers) rather than on
 * each tool's page: one clock serves the alarm, timer and alarm-list tools. Each provider says
 * what it can do ([Provider.can]); a tool whose provider can't do what it [Tool.needs] is
 * unavailable, and says why ([Providers.state]).
 */
enum class Domain(val title: String) {
    Clock("Clock"), Notes("Notes"), Lists("Lists"), Calendar("Calendar"),
}

/** One thing a provider can do, in its [domain]; [doing] completes "… can't …". */
enum class Capability(val domain: Domain, val doing: String) {
    AlarmSet(Domain.Clock, "set alarms"),
    AlarmShow(Domain.Clock, "show alarms"),
    /** Only one alarm, whose next ring is within 24 hours (Google Clock 7.5); no tool uses it yet. */
    AlarmDismiss(Domain.Clock, "turn off alarms"),
    TimerSet(Domain.Clock, "start timers"),
    TimerShow(Domain.Clock, "show timers"),
    NoteAdd(Domain.Notes, "save notes"),
    ListAdd(Domain.Lists, "add to lists"),
    ListShow(Domain.Lists, "show lists"),
    ListTick(Domain.Lists, "tick off items"),
    EventAdd(Domain.Calendar, "add events"),
    EventRead(Domain.Calendar, "read your agenda"),
}

/**
 * An app that does a domain's work. What it [can] do is what was measured, not what its intent
 * filters declare: HyperOS's clock declares DISMISS_ALARM and ignores it (2026-10-07), and Keep
 * answers CREATE_NOTE with a draft for the user to save (2026-10-08).
 */
sealed interface Provider {
    /** Saved as the choice: a clock's package, or a fixed id. */
    val id: String
    val label: String
    val description: String
    val can: Set<Capability>
}

/** A clock app on this phone, by its package. */
data class ClockApp(val packageName: String, override val label: String, override val can: Set<Capability>) : Provider {
    override val id get() = packageName
    /** What its tools use it for; not AlarmDismiss, which no tool offers yet. */
    override val description get() = "Can " + listOf(Capability.AlarmSet, Capability.AlarmShow, Capability.TimerSet)
        .filter { it in can }.joinToString(", ") { it.doing }
}

/** The notes app that takes Google's "create note" action (Keep): it opens the note for the user to save. */
data object NotesApp : Provider {
    override val id = "notes_app"
    override val label = "Your notes app"
    override val description = "Such as Google Keep, to save there"
    override val can = setOf(Capability.NoteAdd)
}

/** Ferb's own Markdown files in the notes folder, opened in Obsidian: notes and lists. */
data object MarkdownNotes : Provider {
    override val id = "markdown"
    override val label = "Markdown notes (powered by Obsidian)"
    override val description = "Markdown files in a folder of your Obsidian vault, opened in Obsidian"
    override val can = setOf(Capability.NoteAdd, Capability.ListAdd, Capability.ListShow, Capability.ListTick)
}

/** The phone's calendars (Android's calendar provider), as synced by their accounts. */
data object PhoneCalendar : Provider {
    override val id = "phone_calendar"
    override val label = "Your phone's calendar"
    override val description = "Every calendar synced to this phone"
    override val can = setOf(Capability.EventAdd, Capability.EventRead)
}

/** A clock app found on the phone: it takes SET_ALARM; [showsAlarms], whether it declares SHOW_ALARMS. */
data class InstalledClock(val packageName: String, val label: String, val showsAlarms: Boolean)

/** The clocks measured, by package ("Research - Clock apps and alarm intents", ferb-link, 2026-11-28, on the test emulator). */
object Clocks {
    const val GOOGLE = "com.google.android.deskclock"
    private val timers = setOf(Capability.AlarmSet, Capability.AlarmShow, Capability.TimerSet, Capability.TimerShow)
    /** In the order a clock is picked when none is chosen. */
    val known: Map<String, Set<Capability>> = linkedMapOf(
        GOOGLE to timers + Capability.AlarmDismiss,  // Google Clock 7.5
        "org.fossify.clock" to timers,               // Fossify Clock 1.6.0
        "com.vicolo.chrono" to timers,               // Chrono 0.6.0
        "com.better.alarm" to setOf(Capability.AlarmSet), // Simple Alarm Clock 3.15.04
    )

    /** A clock never measured sets alarms, and shows them if it says it can; nothing more is trusted. */
    fun of(clock: InstalledClock) = ClockApp(clock.packageName, clock.label,
        known[clock.packageName] ?: setOfNotNull(Capability.AlarmSet, Capability.AlarmShow.takeIf { clock.showsAlarms }))
}

/** What's on the phone, as read when it's needed ([ProviderLookup]): never saved. */
data class ProviderFacts(
    val clocks: List<InstalledClock> = emptyList(),
    /** An app takes Google's "create note" action. */
    val notesApp: Boolean = false,
    val obsidian: Boolean = false,
    /** The notes folder is picked and readable. */
    val folder: Boolean = false,
)

/** Reads [ProviderFacts] off the phone. */
fun interface ProviderLookup {
    fun facts(): ProviderFacts
}

/** The user's picks: a provider's id by domain (only those picked), and which calendar events go to ("" the account's own). */
data class ProviderChoice(val chosen: Map<Domain, String> = emptyMap(), val calendar: String = "")

/** A domain's provider, or why there's none. */
sealed interface Resolved {
    data class Found(val provider: Provider) : Resolved
    data class Missing(val why: String) : Resolved
}

/** Whether a tool can run now: off (the user's switch), on, or unavailable with [Unavailable.why]. */
sealed interface ToolState {
    data object Off : ToolState
    data object On : ToolState
    data class Unavailable(val why: String, val fix: Fix) : ToolState

    /**
     * Whether requests reach it: on, or missing only what its own reply offers in the chat (the
     * notes folder's picker). One its provider can't serve isn't given to Needle 3.
     */
    val routed get() = this == On || (this as? Unavailable)?.fix == Fix.PickFolder
}

/** What makes an unavailable tool available: another provider, or picking the notes folder. */
enum class Fix { ChooseProvider, PickFolder }

object Providers {
    const val PICK_FOLDER = "Pick a notes folder, in your Obsidian vault for example"
    const val NO_CLOCK = "No clock app on this phone takes alarms from other apps"
    const val CLOCK_GONE = "The clock app chosen in Providers isn't on this phone"
    const val NO_NOTES_APP = "No notes app on this phone takes notes from other apps (Google Keep does)"

    /** The providers to choose from for [domain]: the installed ones, in the order they're picked by default. */
    fun offered(domain: Domain, facts: ProviderFacts, choice: ProviderChoice): List<Provider> = when (domain) {
        Domain.Clock -> facts.clocks.map(Clocks::of).sortedBy { clock -> Clocks.known.keys.indexOf(clock.packageName).let { if (it < 0) Int.MAX_VALUE else it } }
        // Markdown is offered with Obsidian, which opens its notes, or while it's the one chosen.
        Domain.Notes -> listOfNotNull(NotesApp, MarkdownNotes.takeIf { facts.obsidian || choice.chosen[Domain.Notes] == MarkdownNotes.id })
        Domain.Lists -> listOf(MarkdownNotes)
        Domain.Calendar -> listOf(PhoneCalendar)
    }

    /** The provider [domain] uses: the one chosen, else the first offered; for the clock, none if it's gone. */
    fun resolve(domain: Domain, choice: ProviderChoice, facts: ProviderFacts): Resolved {
        val id = choice.chosen[domain]
        return when (domain) {
            Domain.Clock -> {
                val clocks = offered(domain, facts, choice)
                when {
                    id != null -> clocks.firstOrNull { it.id == id }?.let(Resolved::Found) ?: Resolved.Missing(CLOCK_GONE)
                    else -> clocks.firstOrNull()?.let(Resolved::Found) ?: Resolved.Missing(NO_CLOCK)
                }
            }
            Domain.Notes -> Resolved.Found(if (id == MarkdownNotes.id) MarkdownNotes else NotesApp)
            Domain.Lists -> Resolved.Found(MarkdownNotes)
            Domain.Calendar -> Resolved.Found(PhoneCalendar)
        }
    }

    /** [tool]'s provider, or null when it needs none or there's none. */
    fun provider(tool: Tool, choice: ProviderChoice, facts: ProviderFacts): Provider? =
        tool.domain?.let { (resolve(it, choice, facts) as? Resolved.Found)?.provider }

    /** Why [tool] can't run with these providers, whether or not it's on; null when it can. */
    fun blocker(tool: Tool, choice: ProviderChoice, facts: ProviderFacts): ToolState.Unavailable? {
        val domain = tool.domain ?: return null
        val provider = when (val r = resolve(domain, choice, facts)) {
            is Resolved.Found -> r.provider
            is Resolved.Missing -> return ToolState.Unavailable(r.why, Fix.ChooseProvider)
        }
        tool.needs.firstOrNull { it !in provider.can }?.let { return ToolState.Unavailable("${provider.label} can't ${it.doing}", Fix.ChooseProvider) }
        return when {
            provider == NotesApp && !facts.notesApp -> ToolState.Unavailable(NO_NOTES_APP, Fix.ChooseProvider)
            provider == MarkdownNotes && !facts.folder -> ToolState.Unavailable(PICK_FOLDER, Fix.PickFolder)
            else -> null
        }
    }

    /**
     * Of the tools turned on, those requests reach ([ToolState.routed]); the others, whose provider
     * can't serve them, aren't given to Needle 3.
     */
    fun routed(enabled: List<Tool>, configs: Map<String, ToolConfig>, choice: ProviderChoice, facts: ProviderFacts): Pair<List<Tool>, List<Tool>> =
        enabled.partition { state(it, configs.of(it), choice, facts).routed }

    /** For a request no tool did: why a tool it names can't run with its provider, or null. */
    fun whyNot(request: String, unrouted: List<Tool>, configs: Map<String, ToolConfig>, choice: ProviderChoice, facts: ProviderFacts): String? =
        ToolRouter.route(request, unrouted, configs).firstNotNullOfOrNull { tool ->
            blocker(tool, choice, facts)?.let { "${tool.title}: ${it.why}. Choose another in Settings → Providers." }
        }

    /** [tool]'s state: the user's switch first, then what its provider can do. */
    fun state(tool: Tool, config: ToolConfig, choice: ProviderChoice, facts: ProviderFacts): ToolState = when {
        !config.enabled -> ToolState.Off
        else -> blocker(tool, choice, facts) ?: ToolState.On
    }
}
