package dev.abhay.assistant

import com.google.common.truth.Truth.assertThat
import java.io.File
import java.security.MessageDigest
import org.junit.Test

/**
 * The publish gate: scripts/rc-verify.sh passes an APK only with a release-candidate record for its
 * sha256, file, version and commit, with every step passed (as Ferb Link's release/rc-verify.sh).
 */
class RcVerifyTest {
    private val repo = File("..").canonicalFile
    private val dir = kotlin.io.path.createTempDirectory("rc").toFile().apply { deleteOnExit() }
    private val apk = File(dir, "ferb-9.9.apk").apply { writeText("not really an apk") }
    private val sha = MessageDigest.getInstance("SHA-256").digest(apk.readBytes()).joinToString("") { "%02x".format(it) }
    private val commit = "0123456789abcdef0123456789abcdef01234567"
    private val rc = File(dir, "ferb-9.9.rc")

    init { File(dir, "ferb-9.9.commit").writeText("$commit\n") }

    private fun record(vararg changes: Pair<String, String?>): File {
        val fields = linkedMapOf(
            "name" to "ferb", "version" to "9.9", "apk" to apk.name, "sha256" to sha, "commit" to commit,
            "date" to "2026-11-19T18:00:00+05:30", "emulator" to "system-images;android-36;google_apis;x86_64",
            "upgrade_from" to "v9.8 ${"a".repeat(64)}", "upgrade" to "pass 12/12", "fresh" to "pass 12/12",
            "cross" to "pass ferb-link v9.8 ${"b".repeat(64)}", "phone" to "pass 2026-11-19", "result" to "pass",
        )
        for ((k, v) in changes) if (v == null) fields.remove(k) else fields[k] = v
        rc.writeText(fields.entries.joinToString("") { "${it.key}=${it.value}\n" })
        return rc
    }

    private fun verify(record: File = rc, version: String? = "9.9"): Pair<Int, String> {
        val p = ProcessBuilder(listOfNotNull("bash", "scripts/rc-verify.sh", record.path, apk.path, version))
            .directory(repo).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        return p.waitFor() to out
    }

    @Test
    fun aPassingRecordPasses() {
        record()
        assertThat(verify()).isEqualTo(0 to "Release candidate passed: ferb-9.9.apk, checked 2026-11-19T18:00:00+05:30, phone 2026-11-19.\n")
    }

    @Test
    fun noRecordIsRefused() {
        assertThat(verify(File(dir, "missing.rc")).first).isNotEqualTo(0)
    }

    @Test
    fun aRecordForAnotherApkIsRefused() {
        record("sha256" to "f".repeat(64))
        assertThat(verify().second).contains("is for another APK")
    }

    @Test
    fun anotherFileOrVersionIsRefused() {
        record("apk" to "ferb-9.8.apk")
        assertThat(verify().first).isNotEqualTo(0)
        record("version" to "9.8")
        assertThat(verify().first).isNotEqualTo(0)
    }

    @Test
    fun aRecordForAnotherCommitIsRefused() {
        record("commit" to "f".repeat(40))
        assertThat(verify().second).contains("is for commit")
    }

    @Test
    fun aFailedOrMissingStepIsRefused() {
        record("upgrade" to "fail 3/12 ChatActivity crashed")
        assertThat(verify().second).contains("upgrade: fail 3/12")
        record("cross" to "fail ferb-link v9.8 Versions differ")
        assertThat(verify().second).contains("cross: fail")
        record("cross" to null)
        assertThat(verify().second).contains("has no cross result")
    }

    @Test
    fun thePhoneChecklistMustBeDone() {
        record("phone" to "pending", "result" to "fail")
        assertThat(verify().second).contains("the phone checklist isn't done")
    }

    @Test
    fun theResultMustSayPass() {
        record("result" to "fail")
        assertThat(verify().second).contains("result is fail")
    }

    @Test
    fun publishChecksTheRecordBeforeAsking() {
        val publish = File(repo, "scripts/publish.sh").readText()
        val gate = publish.indexOf("scripts/rc-verify.sh \"dist/ferb-\$VERSION.rc\" \"\$APK\" \"\$VERSION\"")
        assertThat(gate).isAtLeast(0)
        assertThat(gate).isLessThan(publish.indexOf("Type the version to confirm"))
    }
}
