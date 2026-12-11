package dev.abhay.assistant

import android.os.Debug
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.engine.SpeechModel
import dev.abhay.assistant.voice.ModelStore
import dev.abhay.assistant.voice.OptionalModel
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Shruti in Ferb's process, from a file as a user would add it: the downloaded shruti.cact is
 * imported through [ModelStore] (size, SHA-256, rename into the no-backup folder), loaded, and hears
 * recorded clips, then Whistle hears the same clips. Only with its arguments, so the usual device
 * runs skip it: files pushed to /data/local/tmp, read through the shell (the app can't read there):
 * `am instrument -w -e class dev.abhay.assistant.ShrutiDeviceTest -e shruti /data/local/tmp/…/shruti.cact
 * -e clips a.wav,b.wav …`. Results are logged under the tag ShrutiDeviceTest.
 */
@RunWith(AndroidJUnit4::class)
class ShrutiDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as AssistantApp
    private val args = InstrumentationRegistry.getArguments()

    @Test
    fun shrutiFromAFileHearsTheClips() = runBlocking<Unit> {
        val source = args.getString("shruti")
        val clips = args.getString("clips")?.split(",").orEmpty().filter { it.isNotBlank() }
        assumeTrue("-e shruti and -e clips", source != null && clips.isNotEmpty())

        val store = ModelStore(File(app.noBackupFilesDir, "models"))
        val size = shell("stat -c %s $source").readBytes().decodeToString().trim().toLong()
        val started = System.nanoTime()
        val imported = store.import(OptionalModel.Shruti, size, File(source!!).name) { shell("cat $source") }
        Log.i(TAG, "import: $imported in ${(System.nanoTime() - started) / 1_000_000} ms")
        assertThat(imported).isEqualTo(ModelStore.Import.Done(OptionalModel.Shruti.latest))
        val shruti = SpeechModel.Shruti(store.installed(OptionalModel.Shruti)!!.file)

        val pcms = clips.map { it to wav(shell("cat $it").readBytes()) }
        val base = pss()
        for (model in listOf(shruti, SpeechModel.Whistle)) {
            for ((path, pcm) in pcms) {
                val heard = app.engine.transcribe(pcm, model)
                Log.i(TAG, "${model.label} ${File(path).name} (${heard.audioMs} ms of audio): '${heard.text}' in ${heard.ms} ms; " +
                    "load ${app.engine.speechLoadMs} ms; PSS +${(pss() - base) / 1024} MB")
            }
        }
    }

    private fun shell(command: String): InputStream =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))

    private fun pss(): Long = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss.toLong()

    /** 16-bit mono PCM WAV at 16 kHz (the voice bench's clips) as floats in [-1, 1]. */
    private fun wav(bytes: ByteArray): FloatArray {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var i = 12
        while (i + 8 <= bytes.size) {
            val id = String(bytes, i, 4, Charsets.US_ASCII)
            val n = b.getInt(i + 4)
            if (id == "data") return FloatArray(n / 2) { b.getShort(i + 8 + 2 * it) / 32768f }
            i += 8 + n + (n and 1)
        }
        error("no data chunk")
    }

    private companion object {
        const val TAG = "ShrutiDeviceTest"
    }
}
