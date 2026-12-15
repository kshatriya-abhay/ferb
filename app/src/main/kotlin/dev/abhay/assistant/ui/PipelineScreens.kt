package dev.abhay.assistant.ui

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.abhay.assistant.R
import dev.abhay.assistant.link.FerbLink
import dev.abhay.assistant.link.LinkStatus
import dev.abhay.assistant.link.describe
import dev.abhay.assistant.pipeline.Abilities
import dev.abhay.assistant.pipeline.AudioStep
import dev.abhay.assistant.pipeline.Availability
import dev.abhay.assistant.pipeline.LinkAvailability
import dev.abhay.assistant.pipeline.Step
import dev.abhay.assistant.pipeline.ModelChoice
import dev.abhay.assistant.pipeline.RewriteStep
import dev.abhay.assistant.pipeline.ToolStep
import dev.abhay.assistant.voice.GeminiOffer
import dev.abhay.assistant.voice.ModelGet
import dev.abhay.assistant.voice.OptionalModel
import dev.abhay.assistant.voice.GeminiSetup
import dev.abhay.assistant.voice.GeminiWatch
import dev.abhay.assistant.voice.Part

/** One option of a step, as Settings and onboarding list it. */
internal data class StepOption<T : Step>(val value: T, val title: String, val hint: String, val gemini: Boolean = false)

internal val AudioOptions = AudioStep.entries.map { StepOption(it, it.title, it.hint, gemini = it == AudioStep.Gemini) }
internal val RewriteOptions = RewriteStep.entries.map { StepOption(it, it.title, it.hint, gemini = it == RewriteStep.Gemini) }
internal val ToolOptions = ToolStep.entries.map {
    // Jev's hint says plainly that every request's text leaves for TypeSafe, not only some.
    StepOption(it, it.title, if (it == ToolStep.Link) "${it.hint}. Requests go to TypeSafe (US)" else it.hint)
}

/** What each option needs now ([Availability]): Ferb Link's state, and Gemini Nano's setup. */
internal fun availability(status: LinkStatus?, computerHears: Boolean?, setup: GeminiSetup) = Availability(
    link = when (status) {
        null -> LinkAvailability.Unavailable(CHECKING)
        is LinkStatus.Ready -> LinkAvailability.Ready
        LinkStatus.NotInstalled -> LinkAvailability.NotInstalled
        LinkStatus.NotSetUp -> LinkAvailability.NotPaired
        else -> LinkAvailability.Unavailable(describe(status))
    },
    geminiSpeech = setup.speech.let { if (it == Part.Checking) null else it != Part.Unavailable },
    geminiRewrite = setup.rewrite.let { if (it == Part.Checking) null else it != Part.Unavailable },
    linkAudioReason = when (computerHears) { true -> null; false -> Availability.LINK_NO_AUDIO; null -> CHECKING },
    jevReason = (status as? LinkStatus.Ready)?.let { if (it.jevCapped) Availability.JEV_CAPPED else if (!it.jev) Availability.JEV_OFF else null },
)

/** [availability], kept up to date: Ferb Link's state on each resume, whether its model hears, and Gemini Nano's setup. */
@Composable
internal fun rememberAvailability(link: FerbLink, gemini: GeminiSetup): Availability {
    val status = rememberLinkStatus(link)
    val hears = rememberVoiceAvailable(link, status)
    return availability(status, hears, gemini)
}

/**
 * A step's options as radio rows: the one in use selected, those that can't be used now greyed
 * out with why, and Gemini Nano's with its setup and, past a divider, its own settings button
 * (M3's split list item: the row selects, the button opens Settings → Gemini Nano).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T : Step> StepOptions(
    options: List<StepOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    available: Availability,
    gemini: GeminiSetup,
    onOpenGemini: () -> Unit,
    /** Marked "Recommended" (onboarding). */
    recommended: T? = null,
    /** Gemini Nano's settings button (not in onboarding, which has no page for it). */
    geminiButton: Boolean = true,
) {
    // One that can't ever work here isn't offered, unless it's the one in use.
    Group(options.filter { !available.hidden(it.value) || it.value == selected }.map { option ->
        { shapes ->
            val reason = available.reason(option.value)
            // One to get first (Shruti) stays enabled: picking it starts getting it.
            val enabled = reason == null || option.value == selected || available.toGet(option.value)
            SegmentedListItem(
                selected = option.value == selected,
                onClick = { onSelect(option.value) },
                shapes = shapes,
                enabled = enabled,
                leadingContent = { RadioButton(selected = option.value == selected, onClick = null, enabled = enabled) },
                supportingContent = {
                    val line = when {
                        reason != null -> reason
                        option.gemini -> "${option.hint} · ${gemini.summary()}"
                        else -> option.hint
                    }
                    Text(if (option.value == recommended && reason == null) "${stringResource(RECOMMENDED)} · $line" else line)
                },
                trailingContent = if (option.gemini && geminiButton) {
                    {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            VerticalDivider(Modifier.height(32.dp).padding(end = 4.dp))
                            IconButton(onClick = onOpenGemini, modifier = Modifier.size(48.dp)) {
                                Icon(painterResource(R.drawable.ic_tune), contentDescription = stringResource(GEMINI_SETTINGS))
                            }
                        }
                    }
                } else null,
            ) { Text(option.title) }
        }
    })
}

internal val RECOMMENDED = R.string.ui_recommended

/** The Gemini Nano rows' settings button, which opens its page (the row itself only selects it). */
internal val GEMINI_SETTINGS = R.string.ui_gemini_settings

/** A step's name and what it's for, above its options. */
@Composable
internal fun StepTitle(title: String, hint: String) {
    Column(Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The model choice as radio rows: the one in use selected, each with its line, and one that can't
 * ever work here greyed out with why. In Settings ([advanced]; null in setup), a last row,
 * Advanced, naming the steps in use and selected once a step was changed there, which opens its
 * page. Under
 * them, what the one picked still needs: Gemini Nano's download and its progress ([GeminiSetUp]),
 * or Ferb Link's pairing, with a button to open it ([onOpenLink], null when it can't be opened).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ModelOptions(
    selected: ModelChoice?,
    can: Abilities,
    onSelect: (ModelChoice) -> Unit,
    gemini: GeminiSetup,
    onSetUpGemini: () -> Unit,
    onCheckGemini: () -> Unit,
    onOpenLink: (() -> Unit)?,
    advanced: AdvancedRow? = null,
    recommended: ModelChoice? = null,
    showReady: Boolean = false,
    watch: GeminiWatch = GeminiWatch.Off,
    brief: Boolean = false,
) {
    val openLabel = stringResource(OPEN)
    Group(ModelChoice.entries.map<ModelChoice, @Composable (ListItemShapes) -> Unit> { model ->
        { shapes ->
            val reason = model.reason(can)
            // Setup (brief): the title alone, or a few words when it can't be used yet.
            val status = if (model == selected && model.needsPairing(can)) ModelChoice.NOT_PAIRED else model.shortReason(can)
            val enabled = reason == null || model == selected
            SegmentedListItem(
                selected = model == selected,
                onClick = { onSelect(model) },
                shapes = shapes,
                enabled = enabled,
                leadingContent = { RadioButton(selected = model == selected, onClick = null, enabled = enabled) },
                supportingContent = if (brief) status?.let { { Text(it) } } else ({
                    val line = reason ?: model.hint
                    Text(if (model == recommended && reason == null) "${stringResource(RECOMMENDED)} · $line" else line)
                }),
            ) { Text(model.title) }
        }
    } + listOfNotNull(advanced?.let { (steps, open) ->
        { shapes: ListItemShapes ->
            // The user's own steps: a radio like the others, but it opens its page (the chevron,
            // and TalkBack's "Open") rather than picking anything; a built-in row goes back. Its
            // line names the steps in use, so it says what Advanced is now, or would start from.
            val custom = selected == null
            SegmentedListItem(
                selected = custom,
                onClick = open,
                shapes = shapes,
                modifier = Modifier.semantics { onClick(label = openLabel) { open(); true } },
                leadingContent = { RadioButton(selected = custom, onClick = null) },
                supportingContent = { Text(steps) },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            ) { Text(stringResource(ADVANCED)) }
        }
    }))
    when {
        selected == ModelChoice.Gemini -> GeminiSetUp(gemini, onSetUpGemini, onCheckGemini, showReady = showReady, watch = watch, brief = brief)
        selected?.needsPairing(can) == true -> Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!brief) Text(ModelChoice.PAIR_LINK, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            onOpenLink?.let { OutlinedButton(onClick = it) { Text(stringResource(OPEN_FERB_LINK)) } }
        }
    }
}

internal val OPEN_FERB_LINK = R.string.link_open_ferb_link

/**
 * Opens Ferb Link, or null when it isn't installed: looked up once per [status] (an install is
 * seen), not on every recomposition, which asked PackageManager on Main each time (review P2-140).
 */
@Composable
internal fun rememberOpenLink(link: FerbLink, status: LinkStatus? = link.last): (() -> Unit)? {
    val context = androidx.compose.ui.platform.LocalContext.current
    val intent = androidx.compose.runtime.remember(status) { link.openIntent() }
    return intent?.let { { context.startActivity(it) } }
}

/**
 * What this phone can use now, kept up to date while shown: Gemini Nano (checked once) and Ferb
 * Link (on each resume, with a live check of whether the computer hears).
 */
@Composable
internal fun rememberAbilities(settings: SettingsViewModel): Abilities {
    LaunchedEffect(Unit) { settings.checkGemini() }
    val status = rememberLinkStatus(settings.link)
    val hears = rememberVoiceAvailable(settings.link, status)
    // Nothing to tell before the first read: Off would re-resolve the steps without Ferb Link (review P2-120).
    LaunchedEffect(status, hears) { status?.let { settings.linkChanged(it, hears.takeIf { it == true }) } }
    val can by settings.abilities.collectAsStateWithLifecycle()
    return can
}

/** Settings' Advanced row: the steps in use, in a line ([dev.abhay.assistant.pipeline.Pipeline.names]), and opening the page. */
internal data class AdvancedRow(val steps: String, val open: () -> Unit)

/** Settings → Choose your preferred model, with Advanced (the steps one by one) as its last row. */
@Composable
internal fun ModelSection(settings: SettingsViewModel, onOpenAdvanced: () -> Unit) {
    val chosen by settings.chosen.collectAsStateWithLifecycle()
    val can = rememberAbilities(settings)
    SectionTitle(ModelChoice.TITLE)
    val selected = chosen.model ?: if (chosen.custom) null else ModelChoice.default(can)
    val gemini by settings.gemini.collectAsStateWithLifecycle()
    val watch by settings.geminiWatch.collectAsStateWithLifecycle()
    val pipeline by settings.pipeline.collectAsStateWithLifecycle()
    ModelOptions(selected, can, { settings.setModel(it) }, gemini, settings::setUpGemini, settings::checkGemini,
        rememberOpenLink(settings.link), AdvancedRow(pipeline.names, onOpenAdvanced), watch = watch)
}

/**
 * Gemini Nano's setup under the model choice, when Gemini Nano is picked: the check, a download button, its progress
 * (Ferb works on what's there meanwhile, and switches when it's ready), a failed download's reason
 * with Try again, a status check that threw ("couldn't check", Try again: [onCheckAgain]), or one
 * line when AICore says it can't run on this phone. [showReady]: say when it's ready; it's said
 * anyway when it became ready while Ferb waited ([watch]). A download still going after Ferb
 * stopped asking ([GeminiWatch.GaveUp]) has Try again. [brief] (setup): status only, no
 * explanations, and no download button (setup's Download button starts it).
 */
@Composable
internal fun GeminiSetUp(setup: GeminiSetup, onSetUp: () -> Unit, onCheckAgain: () -> Unit, showReady: Boolean = false, watch: GeminiWatch = GeminiWatch.Off,
                         brief: Boolean = false) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (val offer = GeminiOffer.of(setup, watch)) {
            GeminiOffer.Ready -> if (showReady || watch == GeminiWatch.Ready) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.ui_gemini_ready), style = MaterialTheme.typography.bodyMedium)
            }
            is GeminiOffer.Unchecked -> {
                Text(stringResource(R.string.ui_gemini_unchecked, offer.why), style = MaterialTheme.typography.bodyMedium, color = muted)
                OutlinedButton(onClick = onCheckAgain) { Text(stringResource(R.string.ui_try_again)) }
            }
            GeminiOffer.CantRun -> Text(stringResource(R.string.ui_gemini_cant_run), style = MaterialTheme.typography.bodyMedium, color = muted)
            GeminiOffer.StillDownloading -> {
                Text(stringResource(if (brief) R.string.ui_gemini_not_ready else R.string.ui_gemini_still_downloading), style = MaterialTheme.typography.bodyMedium, color = muted)
                OutlinedButton(onClick = onCheckAgain) { Text(stringResource(R.string.ui_try_again)) }
            }
            GeminiOffer.Downloading -> {
                // No percentage: AICore's byte counts may be misleading (its model is shared across apps).
                Text(stringResource(R.string.ui_gemini_downloading), style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!brief) Text(stringResource(R.string.ui_gemini_meanwhile), style = MaterialTheme.typography.bodySmall, color = muted)
            }
            is GeminiOffer.Failed -> {
                Text(stringResource(R.string.ui_gemini_failed, offer.why), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = onSetUp) { Text(stringResource(R.string.ui_try_again)) }
            }
            GeminiOffer.SetUp -> if (!brief) {
                Text(stringResource(R.string.ui_gemini_offer), style = MaterialTheme.typography.bodyMedium, color = muted)
                FilledTonalButton(onClick = onSetUp) { Text(stringResource(SET_UP_GEMINI)) }
            }
            GeminiOffer.Checking -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.ui_gemini_checking), style = MaterialTheme.typography.bodyMedium, color = muted)
            }
        }
    }
}

internal val SET_UP_GEMINI = R.string.ui_set_up_gemini
internal val ADVANCED = R.string.ui_advanced
internal val OPEN = R.string.ui_open

/** Settings → Advanced: the three steps, one by one. */
@Composable
fun AdvancedScreen(settings: SettingsViewModel, onOpenGemini: () -> Unit, onBack: () -> Unit) {
    val bar = androidx.compose.material3.TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    androidx.compose.material3.Scaffold(Modifier.nestedScroll(bar.nestedScrollConnection), containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = { TopBar(stringResource(ADVANCED), onBack = onBack, scroll = bar) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            UnderstandingSection(settings, onOpenGemini)
        }
    }
}

/**
 * Settings → Advanced → How Ferb understands you: the three steps in order (audio processing, prompt
 * rewrite, tool selection), each with its options. Needle 3 always makes the tool call. Saved at once.
 */
@Composable
internal fun UnderstandingSection(settings: SettingsViewModel, onOpenGemini: () -> Unit) {
    val pipeline by settings.pipeline.collectAsStateWithLifecycle()
    val gemini by settings.gemini.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { settings.checkGemini() }
    val shrutiHere by settings.shruti.collectAsStateWithLifecycle()
    val shrutiGet by settings.shrutiGet.collectAsStateWithLifecycle()
    val available = rememberAvailability(settings.link, gemini).copy(shruti = shrutiHere)
    SectionTitle(stringResource(UNDERSTANDING))
    Note("Needle 3 always picks the action, on this phone.")
    // What isn't offered here, and why, in a line each.
    if (available.link == LinkAvailability.NotInstalled) Note(Availability.INSTALL_LINK)
    if (available.geminiSpeech == false && available.geminiRewrite == false) Note("Gemini Nano: ${Availability.GEMINI_UNAVAILABLE.lowercase()}")
    StepTitle(AudioStep.TITLE, AudioStep.HINT)
    StepOptions(AudioOptions, pipeline.audio, { if (available.toGet(it)) settings.getShruti() else settings.setAudio(it) }, available, gemini, onOpenGemini)
    // Shruti hears Hindi, but Needle 3 picks the action in English.
    if (pipeline.audio == AudioStep.Shruti && pipeline.rewrite == RewriteStep.Off) Note(ModelGet.REWRITE_NOTE)
    shrutiGet?.let { state ->
        ModelGetDialog(OptionalModel.Shruti, state, settings::importShruti, settings::deleteShrutiDownload, settings::closeShrutiGet)
    }
    StepTitle(RewriteStep.TITLE, RewriteStep.HINT)
    StepOptions(RewriteOptions, pipeline.rewrite, settings::setRewrite, available, gemini, onOpenGemini)
    // Tool selection has only Jev besides off: without Ferb Link there's nothing to choose.
    if (!available.hidden(ToolStep.Link) || pipeline.tools != ToolStep.Off) {
        StepTitle(ToolStep.TITLE, ToolStep.HINT)
        StepOptions(ToolOptions, pipeline.tools, settings::setTools, available, gemini, onOpenGemini)
    }
}

/** A short line under a section title. */
@Composable
private fun Note(text: String) = Text(text, Modifier.padding(horizontal = 32.dp),
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

internal val UNDERSTANDING = R.string.ui_understanding
