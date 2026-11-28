package dev.abhay.assistant.ui

import dev.abhay.assistant.chat.ChatRecord
import dev.abhay.assistant.chat.Head
import dev.abhay.assistant.chat.RecordItem
import dev.abhay.assistant.chat.RecordLine
import dev.abhay.assistant.request.Status
import dev.abhay.assistant.tools.Outcome
import dev.abhay.assistant.tools.Prepared

/**
 * What the chat keeps of an exchange: its words as the bubble showed them, without buttons,
 * choices or sliders. A call that hadn't run when it was kept (waiting for Do it, queued, skipped)
 * is kept as not done: restored, it's a record, and can't run.
 */
internal fun AssistantViewModel.Exchange.record(): ChatRecord {
    val lines = calls.map { c ->
        val tool = c.call.name
        when (val s = c.status) {
            is Status.Finished -> when (val o = s.outcome) {
                is Outcome.Done -> RecordLine(o.message, tool, RecordLine.Kind.Done, o.lines.map { RecordItem(it.lead, it.text, it.detail) })
                is Outcome.Failed -> RecordLine(o.reason, tool, RecordLine.Kind.Failed)
            }
            else -> when (val p = c.prepared) {
                is Prepared.Ready -> RecordLine(p.summary, tool, RecordLine.Kind.NotDone)
                is Prepared.Invalid -> RecordLine(p.reason, tool, RecordLine.Kind.Failed)
            }
        }
    } + listOfNotNull(unavailable?.let { RecordLine(it.text, tool = it.tool, kind = RecordLine.Kind.Failed) })
    val head = when {
        reply.error != null -> Head.Error
        turnOn.isNotEmpty() -> Head.Off
        nothingAsked -> Head.NothingAsked
        calls.isEmpty() -> Head.CantDo
        calls.none { it.status is Status.Finished } -> Head.NotDone
        else -> null
    }
    return ChatRecord(at, request, heard, understood, head, lines, offTool = turnOn.firstOrNull().takeIf { head == Head.Off })
}

/** The whole chat as kept: the records restored, then this process's exchanges. */
internal fun AssistantViewModel.UiState.records(): List<ChatRecord> = past + history.map { it.record() }
