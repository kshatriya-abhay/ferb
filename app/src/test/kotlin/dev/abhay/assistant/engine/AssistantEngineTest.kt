package dev.abhay.assistant.engine

import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.testing.FakeApp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import org.junit.Assert.assertThrows
import org.junit.Test

/** [AssistantEngine]'s own rules, with a fake native engine. */
class AssistantEngineTest {
    private class Native : EngineCalls {
        var loads = 0
        val loading = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        override suspend fun load(asset: String) { loading.complete(Unit); release.await(); loads++ }
        override suspend fun init(systemFacts: String, toolsJson: String) = 42
        override suspend fun complete(request: String) = "{}"
        override suspend fun transcribe(pcm: FloatArray, language: String?) = "{}"
    }

    /** Records the speech models loaded and the language each transcription asked for. */
    private class Ears : EngineCalls {
        val loaded = mutableListOf<String>()
        val languages = mutableListOf<String?>()
        override suspend fun load(asset: String) { loaded += asset }
        override suspend fun init(systemFacts: String, toolsJson: String) = 42
        override suspend fun complete(request: String) = "{}"
        override suspend fun transcribe(pcm: FloatArray, language: String?): String { languages += language; return """{"text":"hi"}""" }
    }

    private val pcm = FloatArray(1600)

    @Test
    fun whistleLoadsOnceAndHearsEnglish() = runBlocking<Unit> {
        val native = Ears()
        val engine = AssistantEngine(FakeApp.allocate(FakeApp.PrefsContext::class.java), native) { 0L }
        engine.transcribe(pcm)
        engine.transcribe(pcm)
        assertThat(native.loaded).containsExactly(AssistantEngine.WHISTLE_ASSET)
        assertThat(native.languages).containsExactly("en", "en")
    }

    @Test
    fun aLoadAScreenStopsWaitingForStillCountsAndIsntRepeated() = runBlocking<Unit> {
        // Review P2-89: the cancel was caught as a failure, loadMs stayed unset though the model had
        // loaded, and the next configure loaded Needle 3 a second time.
        val native = Native()
        var now = 0L
        val engine = AssistantEngine(FakeApp.allocate(FakeApp.PrefsContext::class.java), native) { now }
        val screen = launch(Dispatchers.Default) { engine.configure(listOf("set_alarm"), "[]") }
        native.loading.await()
        now = 300
        // The screen goes while the model is still loading; then the load finishes.
        screen.cancel()
        native.release.complete(Unit)
        screen.join()
        assertThat(engine.state.value).isInstanceOf(AssistantEngine.State.Ready::class.java)
        assertThat((engine.state.value as AssistantEngine.State.Ready).loadMs).isEqualTo(300)
        engine.configure(listOf("set_timer"), "[]")
        assertThat(native.loads).isEqualTo(1)
        assertThat((engine.state.value as AssistantEngine.State.Ready).tools).containsExactly("set_timer")
    }
}
