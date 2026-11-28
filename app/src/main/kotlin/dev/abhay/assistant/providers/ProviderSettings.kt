package dev.abhay.assistant.providers

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import dev.abhay.assistant.notes.Obsidian
import dev.abhay.assistant.tools.CreateNote
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * The providers chosen (prefs "providers"), saved at once. Until 0.2.x they were options of the
 * Notes and Calendar tools (prefs "tools"): on the first read they're carried over, once.
 */
class ProviderSettings(context: Context) {
    private val prefs = context.getSharedPreferences("providers", Context.MODE_PRIVATE)
    private val tools = context.getSharedPreferences("tools", Context.MODE_PRIVATE)

    private val _choice = MutableStateFlow(read())
    val choice: StateFlow<ProviderChoice> = _choice.asStateFlow()

    private fun read(): ProviderChoice {
        if (!prefs.contains(VERSION)) write(migrated())
        return ProviderChoice(
            chosen = Domain.entries.mapNotNull { domain -> prefs.getString(domain.key, null)?.let { domain to it } }.toMap(),
            calendar = prefs.getString(CALENDAR, null).orEmpty(),
        )
    }

    /**
     * What 0.2.x's tool options chose: Markdown notes (the Notes tool's `save_to` "folder") and the
     * Calendar tool's calendar. The notes app and the one clock were the defaults, so nothing is
     * chosen for them. The tools' old options are left: each goes on that tool's next save.
     */
    private fun migrated(): ProviderChoice {
        fun options(tool: String) = tools.getString("tool.$tool", null)?.let { runCatching { JSONObject(it).optJSONObject("options") }.getOrNull() }
        val markdown = options(CreateNote.name)?.optString("save_to") == "folder"
        return ProviderChoice(
            chosen = if (markdown) mapOf(Domain.Notes to MarkdownNotes.id) else emptyMap(),
            calendar = options("add_event")?.optString("calendar").orEmpty(),
        )
    }

    private fun write(choice: ProviderChoice) {
        prefs.edit().apply {
            putInt(VERSION, 1)
            Domain.entries.forEach { domain -> choice.chosen[domain]?.let { putString(domain.key, it) } ?: remove(domain.key) }
            if (choice.calendar.isEmpty()) remove(CALENDAR) else putString(CALENDAR, choice.calendar)
        }.apply()
    }

    private fun set(choice: ProviderChoice) {
        write(choice)
        _choice.value = choice
    }

    fun choose(domain: Domain, id: String) = set(_choice.value.copy(chosen = _choice.value.chosen + (domain to id)))

    fun chooseCalendar(id: String) = set(_choice.value.copy(calendar = id))

    private val Domain.key get() = name.lowercase()

    companion object {
        private const val VERSION = "v"
        private const val CALENDAR = "calendar_id"

        /** Reads what's installed: the clocks (SET_ALARM, SHOW_ALARMS, SET_TIMER, SHOW_TIMERS), a notes app (CREATE_NOTE) and Obsidian. Visible through the manifest's `<queries>`. */
        fun read(context: Context, folder: Boolean): ProviderFacts {
            val pm = context.packageManager
            fun handlers(intent: Intent) = pm.queryIntentActivities(intent, 0).map { it.activityInfo }
            fun packages(action: String) = handlers(Intent(action)).map { it.packageName }.toSet()
            val shows = packages(AlarmClock.ACTION_SHOW_ALARMS)
            val timers = packages(AlarmClock.ACTION_SET_TIMER)
            val showsTimers = packages(AlarmClock.ACTION_SHOW_TIMERS)
            val clocks = handlers(Intent(AlarmClock.ACTION_SET_ALARM)).distinctBy { it.packageName }
                .map { InstalledClock(it.packageName, it.applicationInfo.loadLabel(pm).toString(), it.packageName in shows, it.packageName in timers, it.packageName in showsTimers) }
            return ProviderFacts(
                clocks = clocks,
                notesApp = handlers(Intent(CreateNote.ACTION).setType("text/plain")).isNotEmpty(),
                obsidian = Obsidian.installed(context),
                folder = folder,
            )
        }
    }
}
