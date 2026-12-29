package dev.abhay.assistant.eval

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test

/**
 * tool-check's sets, by name (review P2-166, P2-178). The rule: a test may read a [CLOSED] set
 * (blind or held out) only to prove nothing leaked into Ferb, and never prints a line from it;
 * evals score [OPEN] sets by default. Every .txt in tool-check must be named here.
 */
object EvalSets {
    /** Dev and bench sets: tuned on, scored, printed. */
    /** changes.txt to changes-4.txt: scored and printed, but each written before what it measures and never tuned on. */
    val OPEN = listOf("audio.txt", "changes.txt", "changes-2.txt", "changes-3.txt", "changes-4.txt", "datetime.txt", "datetime-v2.txt", "models.txt", "requests.txt", "suite.txt")
    /** Blind and held-out sets: never tuned on, never printed. */
    val CLOSED = listOf("content-blind.txt", "content-blind-2.txt", "datetime-blind.txt", "datetime-blind-2.txt", "rewrite-heldout.txt", "times.txt")

    val dir = File("../tool-check")
    fun file(name: String) = File(dir, name)

    /** The repository's root: tests run in app/, so a path given on the command line is read from here. */
    val repo: File = File("..").canonicalFile

    /**
     * The file an eval reads, from env var [name] (else [default]): a relative path from the repo's
     * root, as typed at the command line; one that isn't there fails, naming it (2026-12-29: a path
     * read from app/ wasn't found, and a stale report was read instead).
     */
    fun input(name: String, default: String? = null): File? {
        val path = System.getenv(name) ?: default ?: return null
        val file = File(path).let { if (it.isAbsolute) it else File(repo, path) }
        require(file.exists()) { "$name: no ${file.path}" }
        return file
    }

    /** Where an eval writes, from env var [name]: a relative path from the repo's root. */
    fun output(name: String): File? = System.getenv(name)?.let { File(it).let { f -> if (f.isAbsolute) f else File(repo, it) } }

    /** For an eval: [name] may be scored and printed only if it's open. */
    fun requireOpen(name: String) = require(name in OPEN) { "$name isn't an open set (EvalSets): closed sets are never scored line by line" }
}

class EvalSetsTest {
    @Test
    fun everySetInToolCheckIsNamedOpenOrClosed() {
        // File names only: no set is read here.
        val names = EvalSets.dir.list { _, n -> n.endsWith(".txt") }!!.toList()
        assertThat(names).isNotEmpty()
        assertThat(EvalSets.OPEN.intersect(EvalSets.CLOSED.toSet())).isEmpty()
        assertThat(names.filter { it !in EvalSets.OPEN && it !in EvalSets.CLOSED }).isEmpty()
    }
}
