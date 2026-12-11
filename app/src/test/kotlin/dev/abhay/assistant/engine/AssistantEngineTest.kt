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
        override suspend fun loadFile(path: String) = error("not used")
        override suspend fun transcribe(pcm: FloatArray, language: String?) = "{}"
    }

    /** Records the speech models loaded and the language each transcription asked for. */
    private class Ears : EngineCalls {
        val loaded = mutableListOf<String>()
        val languages = mutableListOf<String?>()
        var failFiles = false
        override suspend fun load(asset: String) { loaded += asset }
        override suspend fun loadFile(path: String) { if (failFiles) throw IOException("no file"); loaded += path }
        override suspend fun init(systemFacts: String, toolsJson: String) = 42
        override suspend fun complete(request: String) = "{}"
        override suspend fun transcribe(pcm: FloatArray, language: String?): String { languages += language; return """{"text":"hi"}""" }
    }

    private val pcm = FloatArray(1600)
    private val shruti = SpeechModel.Shruti(File("/data/models/shruti.cact"))

    @Test
    fun eachSpeechModelLoadsOnceAndIsAskedInItsLanguage() = runBlocking<Unit> {
        val native = Ears()
        val engine = AssistantEngine(FakeApp.allocate(FakeApp.PrefsContext::class.java), native) { 0L }
        engine.transcribe(pcm, SpeechModel.Whistle)
        engine.transcribe(pcm, SpeechModel.Whistle)
        // Whistle hears English only; Shruti is left to detect Hindi or English (2026-12-11:
        // "en" garbles its Hindi, "hi" writes English in Devanagari).
        engine.transcribe(pcm, shruti)
        engine.transcribe(pcm, shruti)
        assertThat(native.loaded).containsExactly(AssistantEngine.WHISTLE_ASSET, "/data/models/shruti.cact").inOrder()
        assertThat(native.languages).containsExactly("en", "en", null, null).inOrder()
        assertThat(engine.speechLoaded).isEqualTo(shruti)
    }

    @Test
    fun switchingBackReloadsTheOther() = runBlocking<Unit> {
        // The engine holds one speech model: a load replaces the one before (checked on the laptop, 2026-12-11).
        val native = Ears()
        val engine = AssistantEngine(FakeApp.allocate(FakeApp.PrefsContext::class.java), native) { 0L }
        engine.transcribe(pcm, shruti)
        engine.transcribe(pcm, SpeechModel.Whistle)
        engine.transcribe(pcm, shruti)
        assertThat(native.loaded).containsExactly("/data/models/shruti.cact", AssistantEngine.WHISTLE_ASSET, "/data/models/shruti.cact").inOrder()
    }

    @Test
    fun aFailedLoadIsTriedAgainNextTime() = runBlocking<Unit> {
        val native = Ears()
        val engine = AssistantEngine(FakeApp.allocate(FakeApp.PrefsContext::class.java), native) { 0L }
        engine.transcribe(pcm, SpeechModel.Whistle)
        native.failFiles = true
        assertThrows(IOException::class.java) { runBlocking { engine.transcribe(pcm, shruti) } }
        // Not taken as loaded: neither Shruti nor still Whistle, which the failed load may have replaced.
        assertThat(engine.speechLoaded).isNull()
        native.failFiles = false
        engine.transcribe(pcm, shruti)
        assertThat(native.loaded.last()).isEqualTo("/data/models/shruti.cact")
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
