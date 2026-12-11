package dev.abhay.assistant.ui

import androidx.compose.ui.res.stringResource
import android.Manifest
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.LoadingIndicator
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.abhay.assistant.R
import dev.abhay.assistant.engine.AssistantEngine
import dev.abhay.assistant.voice.BatterySaver
import dev.abhay.assistant.voice.Mic

/** What the sheet shows of the conversation: the requests made since it opened, the newest last. */
internal fun sheetHistory(state: AssistantViewModel.UiState, since: Long): List<AssistantViewModel.Exchange> =
    state.history.filter { it.id >= since }.takeLast(SHEET_EXCHANGES)

/** At most this many exchanges in the sheet; the rest are in the full chat. */
internal const val SHEET_EXCHANGES = 2

internal val OPEN_CHAT = R.string.ui_open_chat
internal val LISTENING = R.string.ui_listening
/** The sheet's box or recording bar, for the device test. */
internal const val SHEET_BAR = "sheet_bar"
internal const val SHEET_NOTICE = "sheet_notice"
/** How long the sheet shows a notice. */
private const val NOTICE_MS = 4_000L
/** How far a drag up on the conversation goes before the full chat opens. */
private val DRAG_UP_TO_OPEN = 80.dp

/**
 * Ferb as the phone's assistant (holding the power button, or the corner swipe), over the app in
 * front: an M3 Expressive bottom sheet, sized to its content, that starts listening at once (with audio processing off,
 * or the microphone refused, the box takes focus with the keyboard up), shows what's heard as it
 * comes, then the reply and any "Shall I do this?", with ✕ and ✓ as in the chat. Tapping the
 * conversation, its open button, or dragging the sheet up opens the full chat, which carries the
 * same conversation ([ChatSession]). Swiping down, a tap outside or back
 * (with predictive back) dismisses it, dropping a recording. [opened] counts the assist invocations.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AssistSheet(viewModel: AssistantViewModel, opened: Int, onOpenChat: () -> Unit, onDismiss: () -> Unit, listen: Boolean = true) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val engine by viewModel.engine.collectAsStateWithLifecycle()
    val pipeline by viewModel.pipeline.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The conversation since the sheet opened (the first exchange id it can show).
    var since by rememberSaveable { mutableStateOf(Long.MAX_VALUE) }
    var focus by remember { mutableIntStateOf(0) }
    val mic = rememberPermissionFlow { granted -> if (Manifest.permission.RECORD_AUDIO in granted) viewModel.startRecording() else focus++ }
    val micNeeds = listOf(Manifest.permission.RECORD_AUDIO)
    val ready = engine is AssistantEngine.State.Ready
    HoldFerbLink(viewModel.link, pipeline.usesComputer)
    val powerSave = rememberPowerSave()
    // Each invocation: listen at once, or focus the box (and with Battery Saver stopping Gemini Nano, the box).
    LaunchedEffect(opened, ready) {
        if (opened == 0) return@LaunchedEffect
        if (since == Long.MAX_VALUE) since = (state.history.lastOrNull()?.id ?: -1) + 1
        if (!ready || state.busy || state.voice != null) return@LaunchedEffect
        when {
            !Mic.shows(pipeline.audio) || BatterySaver.warns(powerSave, pipeline.audio) -> focus++
            // Not the system's trigger, or Ferb can't tell: the box, not the mic (review P2-156).
            !listen -> focus++
            // Opening the sheet never opens Android's settings: refused for good, the box.
            mic.step(micNeeds) == PermissionStep.OpenSettings -> focus++
            else -> mic.run(micNeeds)
        }
    }
    // Sized to its content (the header, the latest exchange, the box or recording bar), so the bar
    // is on screen from the start (2026-10-24: at half height it was below the fold).
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Once per invocation: a kept clip left the sheet waiting, and the next invocation's open was dead (review P2-129).
    var opening by remember(opened) { mutableStateOf(false) }
    fun openChat() {
        if (opening) return
        opening = true
        if (state.voice is AssistantViewModel.Voice.Recording) viewModel.finishRecording()
        onOpenChat()
    }
    // A drag up on the conversation, past [DRAG_UP_TO_OPEN], opens the full chat; a drag down is
    // the sheet's own, which closes it. The conversation's scroll passes on what it can't use.
    val density = LocalDensity.current
    val dragUp = remember {
        object : NestedScrollConnection {
            var dragged = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y >= 0f) {
                    dragged = 0f
                    return Offset.Zero
                }
                dragged -= available.y
                if (dragged > with(density) { DRAG_UP_TO_OPEN.toPx() }) openChat()
                return Offset(0f, available.y)
            }
        }
    }
    val recording = state.voice is AssistantViewModel.Voice.Recording
    ModalBottomSheet(onDismissRequest = { viewModel.discardRecording(); onDismiss() }, sheetState = sheet) {
        val maxConversation = (LocalConfiguration.current.screenHeightDp * 0.6f).dp
        // Above the keyboard as a whole, the header and conversation giving way to the bar: in
        // landscape the bar was under the keyboard, then squashed (the UI audit, 2026-12-11).
        Column(Modifier.fillMaxWidth().imePadding().padding(bottom = 8.dp)) {
          Column(Modifier.weight(1f, fill = false)) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = ::openChat, Modifier.size(48.dp)) { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = stringResource(OPEN_CHAT)) }
            }
            // The conversation, at most 60% of the screen, scrolling: a tap opens the full chat
            // (buttons on a reply still do their own thing), and so does a drag up.
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = maxConversation).nestedScroll(dragUp).verticalScroll(rememberScrollState())
                    .clickable(onClickLabel = stringResource(OPEN_CHAT), onClick = ::openChat)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
            ) {
                val shown = sheetHistory(state, since)
                // Listening: plain to see at once, with Expressive's loading indicator.
                if (recording) Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                    LoadingIndicator(Modifier.size(40.dp))
                    Text(stringResource(LISTENING), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                } else if (shown.isEmpty() && state.pending == null) {
                    Text(stringResource(R.string.assistsheet_what_would_you_like_done), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                shown.forEach { exchange ->
                    RequestBubble(exchange.request, exchange.heard, exchange.understood)
                    ReplyBubble(
                        exchange,
                        onRun = { viewModel.run(exchange.id) },
                        onSkip = { viewModel.skip(exchange.id) },
                        onChoose = { index, choice -> viewModel.choose(exchange.id, index, choice) },
                        onFollowUp = { index, action -> viewModel.followUp(exchange.id, index, action) },
                        onAdjust = { index, value -> viewModel.adjust(exchange.id, index, value) },
                        onFollow = { index, value -> viewModel.follow(exchange.id, index, value) },
                        // Details, turning tools on and permissions are the full chat's.
                        onDetails = ::openChat,
                        onTurnOn = { openChat() },
                        onAllow = { openChat() },
                        onOpenTools = ::openChat,
                    )
                }
                state.pending?.let { request ->
                    RequestBubble(request)
                    Thinking(state.asking, still = state.transcribing)
                }
            }
          }
            BatterySaverBanner(pipeline.audio, powerSave, Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.padding(4.dp))
            // The bar, pinned under the conversation, above the keyboard.
            val clip = state.voice
            // Why the last voice try came to nothing (the mic, nothing heard, a failure): the chat shows
            // it as a snackbar; the sheet, a line over the bar, for a few seconds (review P2-122).
            state.notice?.let { notice ->
                LaunchedEffect(notice.id) { kotlinx.coroutines.delay(NOTICE_MS); viewModel.noticeShown(notice.id) }
                Text(notice.text, Modifier.padding(horizontal = 24.dp, vertical = 4.dp).testTag(SHEET_NOTICE),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            Box(Modifier.testTag(SHEET_BAR)) {
            if (clip != null) VoiceField(clip, viewModel::finishRecording, viewModel::discardRecording, onSend = { viewModel.send() })
            else InputField(state, ready, viewModel::onInputChange, onSend = { viewModel.send() },
                onMic = {
                    mic.run(micNeeds)
                }.takeIf { Mic.shows(pipeline.audio) },
                onFocus = { if (viewModel.usesComputer) viewModel.wakeComputer() }, focus = focus)
            }
        }
    }
}
