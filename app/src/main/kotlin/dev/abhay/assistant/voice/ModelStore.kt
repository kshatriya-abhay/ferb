package dev.abhay.assistant.voice

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/**
 * A model Ferb doesn't bundle: the user downloads it (Ferb has no internet) and picks the file, and
 * Ferb copies it in once its size and SHA-256 match one of [versions]. The newest is [latest]; an
 * older one still listed keeps working. Only Shruti so far; other optional models would be entries
 * like it.
 */
data class OptionalModel(val id: String, val title: String, val file: String, val url: String, val versions: List<Version>) {
    data class Version(val name: String, val size: Long, val sha256: String)

    val latest get() = versions.last()

    companion object {
        /**
         * Shruti v1.0 (Udgam Labs, Apache-2.0): Cactus Whistle retrained for Hindi, English and
         * Hinglish, on the same engine. Pinned to the commit its file last changed in (2026-10-19).
         */
        val Shruti = OptionalModel(
            id = "shruti", title = "Shruti", file = "shruti.cact",
            url = "https://huggingface.co/udgamlabs/Shruti/resolve/98e3084974a3db7fea42062009b18effc33ec5c5/shruti.cact",
            versions = listOf(Version("1.0", 29_546_527L, "b189e954aaed4a9fd41acbad3ac05e486381e96325b22a4c695b9ea5153d7065")),
        )
    }
}

/**
 * Optional models copied into [dir] (the no-backup folder: never in a backup or a transfer to a new
 * phone, and kept through app updates). A file is copied to a `.part` while it's hashed, and renamed
 * over the model's file only when it matches, so a model is either whole or absent, and importing
 * the same file again ends the same.
 */
class ModelStore(private val dir: File) {
    data class Installed(val version: OptionalModel.Version, val file: File)

    sealed interface Import {
        data class Done(val version: OptionalModel.Version) : Import
        /** Not this model's file at all (another size, or more bytes than any version has). */
        data object WrongFile : Import
        /** This model's file, but shorter: a download not finished, or cut off. */
        data object CutShort : Import
        /** The right size, but other bytes: damaged, or a version Ferb doesn't know. */
        data object Damaged : Import
        data class Failed(val message: String) : Import
    }

    /** The model's file, if it's there with a listed version's size (checked in full when it was imported). */
    fun installed(model: OptionalModel): Installed? {
        val file = File(dir, model.file)
        if (!file.isFile) return null
        val version = model.versions.lastOrNull { it.size == file.length() } ?: return null
        return Installed(version, file)
    }

    /**
     * Copies [model] in from [open] (a picked file of [size] bytes, null when its provider doesn't
     * say, named [name]), reporting bytes copied to [progress]. Blocking: call it off the main thread.
     */
    fun import(model: OptionalModel, size: Long?, name: String? = null, progress: (Long) -> Unit = {}, open: () -> InputStream): Import {
        val max = model.versions.maxOf { it.size }
        val namedLikeIt = name == null || name.contains(model.id, ignoreCase = true)
        if (size != null && model.versions.none { it.size == size }) {
            return if (size < max && namedLikeIt) Import.CutShort else Import.WrongFile
        }
        dir.mkdirs()
        val part = File(dir, "${model.file}.part")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var copied = 0L
            open().use { input ->
                FileOutputStream(part).use { out ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        copied += n
                        // More than any version: not this model, so stop copying.
                        if (copied > max) return Import.WrongFile.also { part.delete() }
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                        progress(copied)
                    }
                    out.fd.sync()
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            val version = model.versions.firstOrNull { it.size == copied && it.sha256 == hash }
            return when {
                version != null -> {
                    if (!part.renameTo(File(dir, model.file))) throw IOException("couldn't move the copy into place")
                    Import.Done(version)
                }
                model.versions.any { it.size == copied } -> Import.Damaged
                copied < max && namedLikeIt -> Import.CutShort
                else -> Import.WrongFile
            }
        } catch (e: IOException) {
            return Import.Failed(e.message ?: e.toString())
        } finally {
            part.delete()
        }
    }

    /** Deletes copies a crash left half-done. */
    fun cleanUp() {
        dir.listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
    }
}
