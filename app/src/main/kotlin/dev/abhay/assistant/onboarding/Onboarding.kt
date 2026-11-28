package dev.abhay.assistant.onboarding

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The one-time hints, for what the screens can't show: a hidden gesture or what to do next.
 * Explanations live in Settings (the rule of 2026-10-30: no explanatory text outside it), so
 * tips that only explained what's on screen are gone (TryOne, AskFirst, Undo, Heard, MoreTools). Each shows once, on
 * the thing it explains, the first time that thing is on screen, in this order of priority; it's
 * gone once dismissed or used.
 */
enum class Tip(val text: String) {
    Details("Tap a reply to see what Ferb understood."),
    Keywords("Requests with these words go to this tool."),
    /** Settings → Tools (setup's tools page leads there): put away by ✕ or by using a switch. */
    Switches("Each switch turns a tool on or off. Tap a tool for when it asks first."),
    Fallback("A step was skipped this time. Tap the reply for why."),
    Mic("Tap the mic, speak English, then \u2713 to send."),
    SuggestLink("Ferb Link lets a bigger model on your computer help.");

    companion object {
        /** The tip to show among those whose thing is on screen ([showing]): the first not [seen] yet, or none. One at a time. */
        fun next(showing: Collection<Tip>, seen: Set<Tip>): Tip? = entries.firstOrNull { it in showing && it !in seen }
    }
}

/** What onboarding has done so far: the welcome and the steps' pages passed ([Page]), and the tips seen. */
data class OnboardingState(val welcomed: Boolean = false, val seen: Set<Tip> = emptySet())

/**
 * The welcome screen and the tips, remembered on the phone ([from]: the app's preferences) and
 * reset from Settings ("Show tips again"), which brings back the welcome screen too. Nothing
 * leaves the phone: there are no analytics.
 */
class Onboarding(private val load: () -> OnboardingState, private val store: (OnboardingState) -> Unit) {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<OnboardingState> = _state.asStateFlow()

    fun welcomed() = change { it.copy(welcomed = true) }

    /** [tip] was dismissed, or the thing it explains was used. */
    fun seen(tip: Tip) {
        if (tip !in _state.value.seen) change { it.copy(seen = it.seen + tip) }
    }

    /** "Show tips again": the welcome screen and every tip, as on the first launch. */
    fun reset() = change { OnboardingState() }

    /** "Run setup again": the welcome and the steps' pages, keeping the tips seen. */
    fun rerun() = change { it.copy(welcomed = false) }

    private fun change(update: (OnboardingState) -> OnboardingState) {
        _state.update(update)
        store(_state.value)
    }

    companion object {
        private const val PREFS = "onboarding"
        private const val WELCOMED = "welcomed"
        private const val SEEN = "tips_seen"

        /** [prefs]: device tests use their own, so the user's progress is untouched. */
        fun from(context: Context, prefsName: String = PREFS): Onboarding {
            val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            return Onboarding(
                load = {
                    OnboardingState(
                        welcomed = prefs.getBoolean(WELCOMED, false),
                        // Tips a newer version dropped are ignored.
                        seen = prefs.getStringSet(SEEN, emptySet()).orEmpty().mapNotNull { name -> Tip.entries.firstOrNull { it.name == name } }.toSet(),
                    )
                },
                store = { s -> prefs.edit().putBoolean(WELCOMED, s.welcomed).putStringSet(SEEN, s.seen.map { it.name }.toSet()).apply() },
            )
        }
    }
}

/**
 * The first launch's pages, in order: what Ferb is, the model (the recommended one picked), the
 * notes folder (lists and Markdown notes are files in it; left out once one is picked), the tools
 * that need setup, set up in place ([SetupGroup]; a link to Settings → Tools), then making Ferb the
 * phone's assistant (left out once it is). Every page can be skipped; Settings → Run setup again
 * shows them again.
 */
enum class Page {
    Welcome, Model, Folder, Tools, Assistant;

    companion object {
        /** The pages to show: [Folder] only while no notes folder is picked, [Assistant] only while Ferb isn't the phone's assistant yet. */
        fun shown(assistantHeld: Boolean, folderPicked: Boolean): List<Page> =
            entries.filter { (it != Assistant || !assistantHeld) && (it != Folder || !folderPicked) }

        /**
         * The page after [page], or null at the end (the chat). A page no longer shown (Ferb made
         * the assistant from its own page) is the end too.
         */
        fun next(page: Page, assistantHeld: Boolean, folderPicked: Boolean): Page? = shown(assistantHeld, folderPicked).let { pages ->
            pages.indexOf(page).takeIf { it >= 0 }?.let { pages.getOrNull(it + 1) }
        }

        /** The page before [page], or null at the first (back leaves the app, as on any first screen). */
        fun previous(page: Page, assistantHeld: Boolean, folderPicked: Boolean): Page? = shown(assistantHeld, folderPicked).let { pages ->
            pages.indexOf(page).takeIf { it >= 0 }?.let { pages.getOrNull(it - 1) } ?: pages.last().takeIf { page !in pages && page == Assistant }
        }
    }
}
