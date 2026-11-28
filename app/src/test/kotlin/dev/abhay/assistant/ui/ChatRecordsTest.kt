package dev.abhay.assistant.ui

import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.chat.ChatRecord
import dev.abhay.assistant.chat.Head
import dev.abhay.assistant.chat.RecordItem
import dev.abhay.assistant.chat.RecordLine
import dev.abhay.assistant.engine.Decision
import dev.abhay.assistant.engine.NeedleReply
import dev.abhay.assistant.engine.ToolCall
import dev.abhay.assistant.request.CallState
import dev.abhay.assistant.request.Status
import dev.abhay.assistant.tools.FollowUp
import dev.abhay.assistant.tools.Line
import dev.abhay.assistant.tools.Outcome
import dev.abhay.assistant.tools.Prepared
import org.junit.Test

/**
 * What the chat keeps of a reply: what it said, as words only. A restored reply is a record: no
 * call in it can run again, so a Confirm card from yesterday can't do anything today.
 */
class ChatRecordsTest {
    private fun reply(error: String? = null) = NeedleReply(emptyList(), emptyList(), "", 0.9, 0.0, 0.0, error)
    private fun exchange(calls: List<CallState>, error: String? = null, turnOn: List<String> = emptyList(), nothingAsked: Boolean = false) =
        AssistantViewModel.Exchange(7, "set an alarm for 7", reply(error), Decision.Confirm, 0.5, null, emptyList(), calls, 10,
            heard = "alarm saat baje", turnOn = turnOn, nothingAsked = nothingAsked, at = 1_000)
    private fun call(name: String, status: Status, summary: String = "Alarm at 7:00 am") =
        CallState(ToolCall(name, emptyMap()), Prepared.Ready(summary) { Outcome.Done("ran") }, status)

    @Test
    fun aCardNeverConfirmedIsKeptAsNotDone() {
        val record = exchange(listOf(call("set_alarm", Status.Waiting))).record()
        assertThat(record).isEqualTo(ChatRecord(1_000, "set an alarm for 7", heard = "alarm saat baje", head = Head.NotDone,
            reply = listOf(RecordLine("Alarm at 7:00 am", tool = "set_alarm", kind = RecordLine.Kind.NotDone))))
        // Queued (the process died before it ran) and skipped ones too: nothing says they were done.
        assertThat(exchange(listOf(call("set_alarm", Status.Queued))).record().reply.single().kind).isEqualTo(RecordLine.Kind.NotDone)
        assertThat(exchange(listOf(call("set_alarm", Status.Skipped))).record().reply.single().kind).isEqualTo(RecordLine.Kind.NotDone)
    }

    @Test
    fun whatRanIsKeptAsItsWordsWithoutItsButtons() {
        val agenda = Outcome.Done("2 events tomorrow", actions = listOf(FollowUp("Undo") { Outcome.Done("undone") }),
            lines = listOf(Line("9:00 am", "Standup", "Work", open = { error("not kept") }), Line("All day", "Holiday")))
        val record = exchange(listOf(
            CallState(ToolCall("show_agenda", emptyMap()), Prepared.Ready("Show tomorrow") { agenda }, Status.Finished(agenda)),
            CallState(ToolCall("set_alarm", emptyMap()), Prepared.Invalid("No time given"), Status.Finished(Outcome.Failed("No time given"))),
        )).record()
        assertThat(record.head).isNull()
        assertThat(record.reply).containsExactly(
            RecordLine("2 events tomorrow", tool = "show_agenda", items = listOf(RecordItem("9:00 am", "Standup", "Work"), RecordItem("All day", "Holiday"))),
            RecordLine("No time given", tool = "set_alarm", kind = RecordLine.Kind.Failed),
        ).inOrder()
    }

    @Test
    fun aReplyWithoutCallsKeepsWhyNot() {
        assertThat(exchange(emptyList(), error = "boom").record().head).isEqualTo(Head.Error)
        assertThat(exchange(emptyList(), turnOn = listOf("add_event")).record().let { it.head to it.offTool }).isEqualTo(Head.Off to "add_event")
        assertThat(exchange(emptyList(), nothingAsked = true).record().head).isEqualTo(Head.NothingAsked)
        assertThat(exchange(emptyList()).record().head).isEqualTo(Head.CantDo)
    }

    @Test
    fun theChatIsTheKeptRecordsThenThisSessionsInTimeOrder() {
        val past = ChatRecord(500, "earlier", reply = emptyList())
        val state = AssistantViewModel.UiState(past = listOf(past), history = listOf(exchange(listOf(call("set_alarm", Status.Waiting)))))
        assertThat(state.records().map { it.at }).containsExactly(500L, 1_000L).inOrder()
    }
}
