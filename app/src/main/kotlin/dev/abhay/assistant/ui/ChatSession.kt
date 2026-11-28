package dev.abhay.assistant.ui

import dev.abhay.assistant.chat.ChatLog
import dev.abhay.assistant.chat.Keep
import dev.abhay.assistant.voice.GeminiWatch
import java.time.Instant
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The chat, for the process: the full chat and the assistant's sheet over another app show the
 * same conversation, so opening the chat from the sheet carries it on. Screen state, so it lives
 * with the screens, not in the Application. Kept between launches as [Keep] allows ([keep]).
 */
object ChatSession {
    val state = MutableStateFlow(AssistantViewModel.UiState())
    val exchangeIds = AtomicLong()

    private val following = AtomicBoolean()
    private val keeping = AtomicBoolean()

    /**
     * Keeps the chat in [log], once per process: restores what's kept (older than the setting
     * deleted) into [AssistantViewModel.UiState.past], then saves the whole chat at each change,
     * off the main thread. Clear chat empties it, which deletes the file.
     */
    fun keep(log: ChatLog) {
        if (!keeping.compareAndSet(false, true)) return
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            val past = withContext(Dispatchers.IO) { log.restore() }
            state.update { it.copy(past = past) }
            state.map { it.past to it.history }.distinctUntilChanged().conflate().collect { (past, history) ->
                withContext(Dispatchers.IO) { log.save(past + history.map { it.record() }) }
            }
        }
    }

    /**
     * The setting changed to [keep]: what it doesn't keep goes from the chat now (the save then
     * deletes it from the file). With Don't keep, this session's chat stays on screen until Ferb
     * closes, as before there was a kept chat; only the kept part goes.
     */
    fun keepChanged(keep: Keep, now: Instant) = state.update { s ->
        if (keep == Keep.None) s.copy(past = emptyList())
        else s.copy(past = keep.kept(s.past, now), history = s.history.filter { keep.keeps(it.at, now) })
    }

    /** When a Gemini Nano download Ferb waited for is ready ([watch]), the chat says so ([GEMINI_READY]); once per process. */
    fun followGemini(watch: Flow<GeminiWatch>) {
        if (!following.compareAndSet(false, true)) return
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            watch.drop(1).filter { it == GeminiWatch.Ready }.collect { state.update { it.copy(notice = Notice(GEMINI_READY)) } }
        }
    }

    /** The chat's note when a Gemini Nano download Ferb waited for is ready. */
    const val GEMINI_READY = "Gemini Nano is ready"
}
