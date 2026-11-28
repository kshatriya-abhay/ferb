package dev.abhay.assistant

import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.chat.ChatRecord
import dev.abhay.assistant.chat.FileChatStore
import dev.abhay.assistant.chat.Head
import dev.abhay.assistant.chat.RecordLine
import java.io.File
import java.time.Duration
import java.time.Instant
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The kept chat on a cold start (the emulator; the phone only when it's free): a process that
 * hasn't shown the chat yet restores it from Ferb's file, under its days, with what's older than
 * the setting (7 days) deleted, and yesterday's unconfirmed card as a record with no Do it.
 * Its own process: `am instrument -e class dev.abhay.assistant.ChatRestoreDeviceTest`, as the chat
 * is restored once per process. The user's own chat file is put back after.
 */
@RunWith(AndroidJUnit4::class)
@InFront
class ChatRestoreDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as AssistantApp

    @Test
    fun aColdStartRestoresTheChatAsRecords() {
        // Nothing of this process has shown the chat yet: it's this test's cold start.
        assumeTrue(dev.abhay.assistant.ui.ChatSession.state.value.let { it.past.isEmpty() && it.history.isEmpty() })
        val file = File(app.noBackupFilesDir, "chat.json")
        val users = file.takeIf { it.exists() }?.readBytes()
        val keep = app.chatKeep.keep.value
        val welcomed = app.onboarding.state.value.welcomed
        try {
            app.chatKeep.set(dev.abhay.assistant.chat.Keep.Week)
            if (!welcomed) app.onboarding.welcomed()
            val now = Instant.now()
            FileChatStore(file).save(listOf(
                ChatRecord(now.minus(Duration.ofDays(10)).toEpochMilli(), "a request from ten days ago", reply = listOf(RecordLine("Flashlight on", "toggle_flashlight"))),
                ChatRecord(now.minus(Duration.ofDays(1)).toEpochMilli(), "set an alarm for 6 am", head = Head.NotDone,
                    reply = listOf(RecordLine("Alarm at 6:00 am", "set_alarm", RecordLine.Kind.NotDone))),
                ChatRecord(now.minus(Duration.ofMinutes(5)).toEpochMilli(), "turn on the flashlight", reply = listOf(RecordLine("Flashlight on", "toggle_flashlight"))),
            ))
            val intent = Intent(app, ChatActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ActivityScenario.launch<ChatActivity>(intent).use {
                // The model loads first (slowly under the emulator's ARM translation), then the chat shows.
                compose.waitUntil(180_000) { compose.onAllNodesWithText("set an alarm for 6 am").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Yesterday").assertExists()
                compose.onNodeWithText("Today").assertExists()
                compose.onNodeWithText("turn on the flashlight").assertExists()
                compose.onNodeWithText("Not done").assertExists()
                compose.onNodeWithText("Alarm at 6:00 am").assertExists()
                // A record: yesterday's card has no button that could set the alarm today.
                assertThat(compose.onAllNodesWithText("Do it").fetchSemanticsNodes()).isEmpty()
                // Older than the setting: gone from the chat and from the file.
                assertThat(compose.onAllNodesWithText("a request from ten days ago").fetchSemanticsNodes()).isEmpty()
                assertThat(FileChatStore(file).load().map { it.request }).doesNotContain("a request from ten days ago")
            }
        } finally {
            if (users != null) file.writeBytes(users) else file.delete()
            app.chatKeep.set(keep)
            if (!welcomed) app.onboarding.rerun()
        }
    }
}
