package dev.abhay.assistant.voice

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val good = ByteArray(4096) { (it * 31 % 251).toByte() }
    private val newer = ByteArray(5000) { (it * 17 % 241).toByte() }
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private val model = OptionalModel(
        id = "test", title = "Test", file = "test.cact", url = "https://example.invalid/test.cact",
        versions = listOf(OptionalModel.Version("1.0", good.size.toLong(), sha(good))),
    )
    private fun store() = ModelStore(File(tmp.root, "models"))
    private fun import(store: ModelStore, bytes: ByteArray, size: Long? = bytes.size.toLong(), m: OptionalModel = model) =
        store.import(m, size) { ByteArrayInputStream(bytes) }

    @Test
    fun theRightFileIsCopiedInAndFound() {
        val store = store()
        assertThat(store.installed(model)).isNull()
        val seen = mutableListOf<Long>()
        val result = store.import(model, good.size.toLong(), progress = { seen += it }) { ByteArrayInputStream(good) }
        assertThat(result).isEqualTo(ModelStore.Import.Done(model.versions[0]))
        val installed = store.installed(model)!!
        assertThat(installed.version.name).isEqualTo("1.0")
        assertThat(installed.file.readBytes()).isEqualTo(good)
        assertThat(seen.last()).isEqualTo(good.size.toLong())
        // Nothing else is left in the folder.
        assertThat(File(tmp.root, "models").list()!!.toList()).containsExactly("test.cact")
    }

    @Test
    fun aFileOfAnotherSizeIsRefusedBeforeItsRead() {
        var opened = false
        val result = store().import(model, 123_456L) { opened = true; ByteArrayInputStream(good) }
        assertThat(result).isEqualTo(ModelStore.Import.WrongFile)
        assertThat(opened).isFalse()
    }

    @Test
    fun aShorterFileWithTheModelsNameIsCutShort() {
        val store = store()
        assertThat(store.import(model, 1000L, name = "test (1).cact") { ByteArrayInputStream(good.copyOf(1000)) }).isEqualTo(ModelStore.Import.CutShort)
        // Another file that happens to be smaller isn't a download cut short.
        assertThat(store.import(model, 1000L, name = "photo.jpg") { ByteArrayInputStream(good.copyOf(1000)) }).isEqualTo(ModelStore.Import.WrongFile)
    }

    @Test
    fun theRightSizeWithOtherBytesIsDamagedAndLeavesNothing() {
        val store = store()
        val bad = good.copyOf().also { it[100] = (it[100] + 1).toByte() }
        assertThat(import(store, bad)).isEqualTo(ModelStore.Import.Damaged)
        assertThat(store.installed(model)).isNull()
        assertThat(File(tmp.root, "models").list().orEmpty().toList()).isEmpty()
    }

    @Test
    fun anUnknownSizeIsReadAndJudgedByItsBytes() {
        // A provider may not say the size: the bytes are counted as they're copied.
        assertThat(import(store(), good, size = null)).isEqualTo(ModelStore.Import.Done(model.versions[0]))
        assertThat(import(store(), good.copyOf(100), size = null)).isEqualTo(ModelStore.Import.CutShort)
        // More bytes than any version has: not this model, and copying stops there.
        assertThat(import(store(), good + good, size = null)).isEqualTo(ModelStore.Import.WrongFile)
    }

    @Test
    fun aDamagedImportKeepsTheFileAlreadyThere() {
        val store = store()
        import(store, good)
        val bad = good.copyOf().also { it[0] = 9 }
        assertThat(import(store, bad)).isEqualTo(ModelStore.Import.Damaged)
        assertThat(store.installed(model)!!.file.readBytes()).isEqualTo(good)
    }

    @Test
    fun importingTwiceEndsTheSame() {
        val store = store()
        assertThat(import(store, good)).isInstanceOf(ModelStore.Import.Done::class.java)
        assertThat(import(store, good)).isInstanceOf(ModelStore.Import.Done::class.java)
        assertThat(File(tmp.root, "models").list()!!.toList()).containsExactly("test.cact")
    }

    @Test
    fun aReadErrorFailsAndLeavesNoPart() {
        val store = store()
        val broken = object : InputStream() {
            var n = 0
            override fun read(): Int = if (n++ < 100) 1 else throw IOException("gone")
        }
        val result = store.import(model, good.size.toLong()) { broken }
        assertThat(result).isInstanceOf(ModelStore.Import.Failed::class.java)
        assertThat(File(tmp.root, "models").list().orEmpty().toList()).isEmpty()
    }

    @Test
    fun aPartLeftByACrashIsCleanedUp() {
        val dir = File(tmp.root, "models").apply { mkdirs() }
        File(dir, "test.cact.part").writeBytes(good.copyOf(10))
        store().cleanUp()
        assertThat(dir.list()!!.toList()).isEmpty()
    }

    @Test
    fun aFileOfNoListedSizeIsNotInstalled() {
        // A file cut short on disk, or a version no longer listed: Ferb asks for it again.
        val dir = File(tmp.root, "models").apply { mkdirs() }
        File(dir, "test.cact").writeBytes(good.copyOf(10))
        assertThat(store().installed(model)).isNull()
    }

    @Test
    fun anOlderVersionStillListedKeepsWorkingAndTheNewestIsOffered() {
        val store = store()
        import(store, good)
        val both = model.copy(versions = model.versions + OptionalModel.Version("1.1", newer.size.toLong(), sha(newer)))
        assertThat(both.latest.name).isEqualTo("1.1")
        assertThat(store.installed(both)!!.version.name).isEqualTo("1.0")
        assertThat(import(store, newer, m = both)).isEqualTo(ModelStore.Import.Done(both.latest))
        assertThat(store.installed(both)!!.version.name).isEqualTo("1.1")
    }

    @Test
    fun shrutiIsPinnedToItsV1File() {
        val v = OptionalModel.Shruti.versions.single()
        assertThat(v.size).isEqualTo(29_546_527L)
        assertThat(v.sha256).isEqualTo("b189e954aaed4a9fd41acbad3ac05e486381e96325b22a4c695b9ea5153d7065")
        assertThat(OptionalModel.Shruti.url).isEqualTo(
            "https://huggingface.co/udgamlabs/Shruti/resolve/98e3084974a3db7fea42062009b18effc33ec5c5/shruti.cact")
    }
}
