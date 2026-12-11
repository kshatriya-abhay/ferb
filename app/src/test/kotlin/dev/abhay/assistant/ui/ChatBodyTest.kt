package dev.abhay.assistant.ui

import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.engine.AssistantEngine
import org.junit.Test

/** What the chat shows above the box while Needle 3 loads, once it's ready, and when it couldn't start. */
class ChatBodyTest {
    private val ready = AssistantEngine.State.Ready(loadMs = 1, tools = emptyList(), prefixTokens = 0, initMs = 1)

    @Test
    fun theKeptChatShowsWhileTheModelLoads() {
        // The UI audit, 2026-12-11: a cold start hid it behind a loader for about 20 s.
        assertThat(chatBody(AssistantEngine.State.Loading, hasChat = true)).isEqualTo(ChatBody.History)
        assertThat(chatBody(ready, hasChat = true)).isEqualTo(ChatBody.History)
    }

    @Test
    fun anEmptyChatShowsTheStartScreenWhileLoadingAndOnceReady() {
        assertThat(chatBody(AssistantEngine.State.Loading, hasChat = false)).isEqualTo(ChatBody.Welcome)
        assertThat(chatBody(ready, hasChat = false)).isEqualTo(ChatBody.Welcome)
    }

    @Test
    fun aModelThatCouldntStartSaysSoWithTryAgain() {
        assertThat(chatBody(AssistantEngine.State.Failed("no model"), hasChat = true)).isEqualTo(ChatBody.Failed)
        assertThat(chatBody(AssistantEngine.State.Failed("no model"), hasChat = false)).isEqualTo(ChatBody.Failed)
    }

    @Test
    fun onlyAReadyModelTakesRequests() {
        assertThat(takesRequests(AssistantEngine.State.Loading)).isFalse()
        assertThat(takesRequests(AssistantEngine.State.Failed("no model"))).isFalse()
        assertThat(takesRequests(ready)).isTrue()
    }
}
