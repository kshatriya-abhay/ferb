@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.abhay.assistant.ui

import androidx.compose.ui.res.stringResource
import android.Manifest
import androidx.compose.ui.graphics.Color
import dev.abhay.assistant.notes.SafNotes
import dev.abhay.assistant.notes.VaultCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.abhay.assistant.onboarding.Tip
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.ui.input.nestedscroll.nestedScroll
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.abhay.assistant.R
import dev.abhay.assistant.tools.CalendarBook
import dev.abhay.assistant.tools.CalendarInfo
import dev.abhay.assistant.tools.Keywords
import dev.abhay.assistant.tools.Tool
import dev.abhay.assistant.tools.ToolConfig
import dev.abhay.assistant.providers.Domain
import dev.abhay.assistant.providers.Fix
import dev.abhay.assistant.providers.ProviderFacts
import dev.abhay.assistant.providers.Providers
import dev.abhay.assistant.providers.Resolved
import dev.abhay.assistant.providers.ToolState
import dev.abhay.assistant.tools.ToolSettings
import dev.abhay.assistant.tools.Tools
import dev.abhay.assistant.voice.Part
import kotlinx.coroutines.launch
import java.util.Locale
import org.json.JSONObject
import kotlin.math.roundToInt

/** The settings home: the tools and Ferb Link (pages of their own), how Ferb understands you (its steps), the tips, and privacy. */
@Composable
fun SettingsScreen(settings: SettingsViewModel, onOpenTools: () -> Unit, onOpenLink: () -> Unit, onOpenProviders: () -> Unit = {}, onOpenAdvanced: () -> Unit = {}, onOpenBench: () -> Unit = {}, onOpenLicences: () -> Unit = {}, onOpenPrivacy: () -> Unit = {}, onBack: () -> Unit) {
    val saved by settings.saved.collectAsStateWithLifecycle()
    val pipeline by settings.pipeline.collectAsStateWithLifecycle()
    val usesComputer = pipeline.usesComputer
    val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(Modifier.nestedScroll(bar.nestedScrollConnection), containerColor = MaterialTheme.colorScheme.surfaceContainer, topBar = { TopBar(stringResource(R.string.assistant_settings), onBack = onBack, scroll = bar) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Group(listOf(
                { shapes ->
                    SegmentedListItem(
                        onClick = onOpenTools,
                        shapes = shapes,
                        leadingContent = { IconBadge(Icons.Default.Build) },
                        supportingContent = { Text(stringResource(R.string.settings_s_of_s_on, ToolSettings.enabledNames(saved).size, Tools.all.size)) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    ) { Text(stringResource(R.string.settings_tools)) }
                },
                { shapes ->
                    SegmentedListItem(
                        onClick = onOpenProviders,
                        shapes = shapes,
                        leadingContent = { IconBadge(R.drawable.ic_apps) },
                        supportingContent = { Text(stringResource(R.string.settings_providers_summary)) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    ) { Text(stringResource(R.string.settings_providers)) }
                },
                { shapes -> LinkRow(settings, onOpen = onOpenLink, shapes = shapes) },
            ))
            // The model choice: one choice; the steps one by one are under Advanced.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { ModelSection(settings, onOpenAdvanced) }
            // Debug builds only: the phone bench (Needle 3 and Gemini Nano on tool-check's requests).
            if (dev.abhay.assistant.DebugBench.AVAILABLE) Group(listOf { shapes ->
                SegmentedListItem(
                    onClick = onOpenBench,
                    shapes = shapes,
                    leadingContent = { IconBadge(Icons.Default.PlayArrow) },
                    supportingContent = { Text(stringResource(R.string.settings_the_bench_s_requests)) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                ) { Text(stringResource(R.string.settings_bench_debug)) }
            })
            Group(listOf(
                { shapes ->
                    SegmentedListItem(
                        onClick = { settings.onboarding.rerun() },
                        shapes = shapes,
                        leadingContent = { IconBadge(Icons.Default.Refresh) },
                        supportingContent = { Text(stringResource(R.string.settings_the_first_launch_s_pages)) },
                    ) { Text(stringResource(R.string.settings_run_setup_again)) }
                },
                { shapes ->
                    SegmentedListItem(
                        onClick = { settings.onboarding.reset() },
                        shapes = shapes,
                        leadingContent = { IconBadge(R.drawable.ic_lightbulb) },
                        supportingContent = { Text(stringResource(R.string.settings_the_setup_pages_and_tips)) },
                    ) { Text(stringResource(R.string.settings_show_tips_again)) }
                },
            ))
            Group(listOf(
                { shapes -> ChatHistoryRow(settings, shapes) },
                { shapes ->
                    SegmentedListItem(
                        onClick = onOpenPrivacy,
                        shapes = shapes,
                        leadingContent = { IconBadge(R.drawable.ic_lock) },
                        supportingContent = {
                            Text(stringResource(if (!usesComputer) R.string.settings_private_phone else R.string.settings_private_computer))
                        },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    ) { Text(stringResource(R.string.ui_privacy)) }
                },
                { shapes ->
                    SegmentedListItem(
                        onClick = onOpenLicences,
                        shapes = shapes,
                        leadingContent = { IconBadge(Icons.Default.Info) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    ) { Text(stringResource(R.string.ui_licences)) }
                },
            ))
        }
    }
}

/** How long the chat is kept, as a row; tapped, the choices, and what changing it deletes. */
@Composable
private fun ChatHistoryRow(settings: SettingsViewModel, shapes: ListItemShapes) {
    val keep by settings.chatKeep.collectAsStateWithLifecycle()
    var choosing by rememberSaveable { mutableStateOf(false) }
    SegmentedListItem(
        onClick = { choosing = true },
        shapes = shapes,
        leadingContent = { IconBadge(R.drawable.ic_sms) },
        supportingContent = { Text(stringResource(keepLabel(keep))) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
    ) { Text(stringResource(R.string.settings_chat_history)) }
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text(stringResource(R.string.settings_chat_history)) },
        text = {
            Column {
                Text(stringResource(R.string.settings_chat_history_body), Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyMedium)
                dev.abhay.assistant.chat.Keep.entries.forEach { k ->
                    KeepOption(k, selected = k == keep) { settings.setChatKeep(k); choosing = false }
                }
            }
        },
        confirmButton = { TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.settings_chat_history_done)) } },
    )
}

/** One of Chat history's choices: a radio row. */
@Composable
internal fun KeepOption(keep: dev.abhay.assistant.chat.Keep, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .selectable(selected = selected, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = null)
        Text(stringResource(keepLabel(keep)), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

private fun keepLabel(keep: dev.abhay.assistant.chat.Keep) = when (keep) {
    dev.abhay.assistant.chat.Keep.None -> R.string.settings_keep_none
    dev.abhay.assistant.chat.Keep.Day -> R.string.settings_keep_day
    dev.abhay.assistant.chat.Keep.Week -> R.string.settings_keep_week
    dev.abhay.assistant.chat.Keep.Month -> R.string.settings_keep_month
    dev.abhay.assistant.chat.Keep.Forever -> R.string.settings_keep_forever
}

/**
 * Gemini Nano (POC): the language it expects, whether each part is on the phone (hearing, and
 * writing what was heard in English for Needle 3), and Set up, which downloads what's missing
 * (a moving bar, no amount). Downloads go through Android; Ferb has no internet access.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GeminiScreen(settings: SettingsViewModel, onBack: () -> Unit) {
    val setup by settings.gemini.collectAsStateWithLifecycle()
    val watch by settings.geminiWatch.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { settings.checkGemini() }
    val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(Modifier.nestedScroll(bar.nestedScrollConnection), containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = { TopBar(stringResource(R.string.settings_gemini_nano), subtitle = setup.summary(), onBack = onBack, scroll = bar) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            Text(
                "Gemini Nano hears you and tidies your request, on this phone. It needs a one-time download.",
                Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SectionTitle("On this phone")
            Group(listOf(
                { shapes -> PartRow("Hearing you", setup.speech, R.drawable.ic_mic, shapes, onDownload = settings::setUpGeminiSpeech) },
                { shapes -> PartRow("Writing it in English", setup.rewrite, R.drawable.ic_sms, shapes, onDownload = settings::setUpGeminiRewrite) },
            ))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp), horizontalArrangement = Arrangement.End) {
                // The same offer as under the model choice ([GeminiOffer], review P2-135).
                when (dev.abhay.assistant.voice.GeminiOffer.of(setup, watch)) {
                    dev.abhay.assistant.voice.GeminiOffer.Ready, is dev.abhay.assistant.voice.GeminiOffer.Unchecked,
                    dev.abhay.assistant.voice.GeminiOffer.CantRun, dev.abhay.assistant.voice.GeminiOffer.StillDownloading ->
                        OutlinedButton(onClick = settings::checkGemini) { Text(stringResource(R.string.settings_check_again)) }
                    dev.abhay.assistant.voice.GeminiOffer.Downloading -> Button(onClick = {}, enabled = false) { Text(stringResource(R.string.settings_downloading)) }
                    is dev.abhay.assistant.voice.GeminiOffer.Failed, dev.abhay.assistant.voice.GeminiOffer.SetUp ->
                        Button(onClick = settings::setUpGemini) { Text(stringResource(R.string.settings_set_up)) }
                    dev.abhay.assistant.voice.GeminiOffer.Checking -> Button(onClick = {}, enabled = false) { Text(stringResource(R.string.settings_set_up)) }
                }
            }
            Text(
                "Android downloads it, not Ferb. Keep Ferb open.",
                Modifier.padding(horizontal = 32.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * One part of Gemini Nano's setup: where it stands, with a moving bar while it downloads (no amount:
 * AICore's byte counts may be misleading). Only a
 * part to download can be tapped, which downloads it; one that needs a download also links to
 * AICore's settings, where turning it on made the rewriting model available (2026-10-24).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PartRow(title: String, part: Part, @DrawableRes icon: Int, shapes: ListItemShapes, onDownload: () -> Unit) {
    val context = LocalContext.current
    val canDownload = part.needsDownload
    val leading: @Composable () -> Unit = { IconBadge(if (part == Part.Ready) R.drawable.ic_check else icon, active = part == Part.Ready) }
    val supporting: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (canDownload) "${part.label()}: tap to download" else part.label(),
                color = if (part is Part.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            if (part is Part.Downloading) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    val trailing: @Composable () -> Unit = {
        if (part == Part.NeedsDownload) TextButton(onClick = { dev.abhay.assistant.voice.NanoEars.openAiCoreSettings(context) }) { Text(stringResource(R.string.settings_aicore_settings)) }
    }
    if (canDownload) SegmentedListItem(onClick = onDownload, shapes = shapes, leadingContent = leading, supportingContent = supporting, trailingContent = trailing) { Text(title) }
    else SegmentedListItem(shapes = shapes, leadingContent = leading, supportingContent = supporting) { Text(title) }
}

/**
 * Rows grouped the Material 3 Expressive way: each in its own rounded container, a small gap
 * between them, the group's outer corners rounder. Each row gets its [ListItemShapes] by position.
 */
@Composable
internal fun Group(rows: List<@Composable (ListItemShapes) -> Unit>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        rows.forEachIndexed { i, row -> row(ListItemDefaults.segmentedShapes(i, rows.size)) }
    }
}

/**
 * Every tool, one row each: the switch turns it on or off, the rest of the row opens its page.
 * Changes here and on the tools' pages are one draft, saved together; leaving with unsaved
 * changes asks first.
 */
@Composable
fun ToolsScreen(settings: SettingsViewModel, onOpenTool: (String) -> Unit, onBack: () -> Unit) {
    val draft by settings.draft.collectAsStateWithLifecycle()
    val saved by settings.saved.collectAsStateWithLifecycle()
    var confirmLeave by remember { mutableStateOf(false) }
    val back = { if (draft != saved) confirmLeave = true else onBack() }
    // Unsaved changes: back asks first (no predictive peek then); otherwise the navigation's own back.
    BackHandler(enabled = draft != saved, onBack = back)
    val on = ToolSettings.enabledNames(draft).size
    val choice by settings.providers.collectAsStateWithLifecycle()
    val facts = rememberFacts(settings)
    val askPermissions = rememberPermissionFlow { }
    val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val onboarding by settings.onboarding.state.collectAsStateWithLifecycle()

    Scaffold(
        Modifier.nestedScroll(bar.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = { TopBar(stringResource(R.string.settings_tools), subtitle = stringResource(R.string.settings_s_of_s_on, on, Tools.all.size), onBack = back, scroll = bar) },
        bottomBar = { SaveBar(settings) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            // The guide's second step, once: what the switches do.
            if (Tip.Switches !in onboarding.seen) item(key = "tip") {
                TipCard(Tip.Switches, onDismiss = { settings.onboarding.seen(Tip.Switches) }, Modifier.padding(bottom = 8.dp))
            }
            itemsIndexed(Tools.all, key = { _, tool -> tool.name }) { i, tool ->
                val config = draft.getValue(tool.name)
                val blocked = facts?.let { (Providers.state(tool, config, choice, it) as? ToolState.Unavailable)?.why }
                ToolRow(tool, config, blocked, ListItemDefaults.segmentedShapes(i, Tools.all.size), onOpen = { onOpenTool(tool.name) }, onToggle = { enabled ->
                    settings.onboarding.seen(Tip.Switches)
                    if (enabled) askPermissions.run(tool.permissions)
                    settings.update(tool.name) { it.copy(enabled = enabled) }
                })
            }
        }
    }

    if (confirmLeave) UnsavedDialog(settings, onDone = { confirmLeave = false; onBack() }, onCancel = { confirmLeave = false })
}

/**
 * The split list item: the row opens the tool's page; the switch, past a divider, toggles it.
 * [blocked]: why it's on but can't run with its provider, in place of the policy.
 */
@Composable
internal fun ToolRow(tool: Tool, config: ToolConfig, blocked: String?, shapes: ListItemShapes, onOpen: () -> Unit, onToggle: (Boolean) -> Unit) {
    val note = blocked ?: policy(tool, config)
    SegmentedListItem(
        onClick = onOpen,
        shapes = shapes,
        leadingContent = { IconBadge(tool.icon, active = config.enabled) },
        supportingContent = note?.let { { Text(it, color = if (blocked != null) MaterialTheme.colorScheme.error else Color.Unspecified) } },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VerticalDivider(Modifier.height(32.dp).padding(end = 16.dp))
                // Named, as the split row's switch is its own node for TalkBack: "Alarms, switch, on".
                Switch(checked = config.enabled, onCheckedChange = onToggle, modifier = Modifier.semantics { contentDescription = tool.title })
            }
        },
    ) { Text(tool.title) }
}

/** Only what's worth a glance: a tool that always asks, or a bar changed from the tool's own. */
private fun policy(tool: Tool, config: ToolConfig) = when {
    !config.enabled -> null
    config.alwaysConfirm -> "Always asks first"
    config.runFrom != ToolConfig.defaults(tool).runFrom -> String.format(Locale.US, "Runs from %.2f", config.runFrom)
    else -> null
}

/**
 * One tool's page: on or off, always confirm, the confidence from which it runs without asking,
 * its keywords (a page of their own), the provider it uses (Settings → Providers), examples, and,
 * on request, the schema Needle 3 gets.
 */
@Composable
fun ToolConfigScreen(settings: SettingsViewModel, name: String, onOpenKeywords: () -> Unit, onTry: ((String) -> Unit)?, onOpenProviders: () -> Unit = {}, onBack: () -> Unit) {
    val tool = Tools.byName(name)
    if (tool == null) {
        // A tool a newer version removed: go back, from an effect rather than mid-composition.
        LaunchedEffect(name) { onBack() }
        return
    }
    val draft by settings.draft.collectAsStateWithLifecycle()
    val saved by settings.saved.collectAsStateWithLifecycle()
    val onboarding by settings.onboarding.state.collectAsStateWithLifecycle()
    val config = draft.getValue(name)
    val default = ToolConfig.defaults(tool)
    fun change(change: (ToolConfig) -> ToolConfig) = settings.update(name, change)
    val askPermissions = rememberPermissionFlow { }
    var confirmStopAsking by rememberSaveable { mutableStateOf(false) }

    if (confirmStopAsking) {
        AlertDialog(
            onDismissRequest = { confirmStopAsking = false },
            title = { Text(stringResource(R.string.settings_stop_asking_first)) },
            text = {
                Text(stringResource(R.string.settings_not_recommended_for_s_s, tool.title.lowercase(), tool.whyAsk))
            },
            confirmButton = { TextButton(onClick = { change { it.copy(alwaysConfirm = false) }; confirmStopAsking = false }) { Text(stringResource(R.string.settings_stop_asking)) } },
            dismissButton = { TextButton(onClick = { confirmStopAsking = false }) { Text(stringResource(R.string.settings_keep_asking)) } },
        )
    }

    val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        Modifier.nestedScroll(bar.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = { TopBar(tool.title, onBack = onBack, scroll = bar) },
        bottomBar = { SaveBar(settings) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Header(tool)
            if (tool.permissions.isNotEmpty()) PermissionsCard(tool)
            Group(listOf(
                { shapes ->
                    // Off, the rows below are greyed: say why, so the page reads as off, not broken (the UI audit, 2026-12-11).
                    SwitchRow("Use this tool", checked = config.enabled, shapes = shapes,
                        note = "Off: Ferb won't use it. Turn it on to change when it asks first.".takeIf { !config.enabled }) { on ->
                        if (on) askPermissions.run(tool.permissions)
                        change { it.copy(enabled = on) }
                    }
                },
                { shapes ->
                    SwitchRow(
                        "Always ask first",
                        checked = config.alwaysConfirm,
                        shapes = shapes,
                        enabled = config.enabled,
                        warning = "Not recommended for this tool".takeIf { tool.confirmByDefault && !config.alwaysConfirm },
                    ) { on -> if (!on && tool.confirmByDefault) confirmStopAsking = true else change { it.copy(alwaysConfirm = on) } }
                },
                { shapes -> ConfidenceSetting(config, default, shapes, enabled = config.enabled && !config.alwaysConfirm) { value -> change { it.copy(runFrom = value) } } },
                { shapes ->
                    SegmentedListItem(
                        onClick = { settings.onboarding.seen(Tip.Keywords); onOpenKeywords() },
                        shapes = shapes,
                        supportingContent = {
                            Text(config.keywords.joinToString(", ").ifEmpty { "None: used when no tool is named" },
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    ) { Text(if (config.keywords == default.keywords) "Keywords" else "Keywords (changed)") }
                },
            ))
            if (Tip.Keywords !in onboarding.seen) {
                TipCard(Tip.Keywords, onDismiss = { settings.onboarding.seen(Tip.Keywords) }, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
            }

            if (tool.domain != null) ProviderUse(settings, tool, onOpenProviders)

            // Sends the example from the chat; only once the tool is on and this page's changes are
            // saved, so it runs as the page shows (review P2-136: it ran the saved config, and
            // jumped past "Save changes?").
            // Not during setup (onTry null): it would end setup before the assistant page.
            if (onTry != null) {
                SectionTitle("Try it")
                val unsaved = draft.getValue(name) != saved.getValue(name)
                val usable = saved.getValue(name).enabled && !unsaved
                if (unsaved) Text("Save your changes to try them.", Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tool.examples.forEach { example ->
                        SuggestionChip(
                            onClick = { onTry(example) },
                            enabled = usable,
                            label = { Text(example) },
                            icon = { Icon(painterResource(tool.icon), contentDescription = null, Modifier.size(18.dp)) },
                        )
                    }
                }
            }
            Schema(tool)
        }
    }
}

/**
 * A tool's keywords: a request containing one goes to the tool, and a call to it from a request
 * without one asks first. Add, edit (tap a word), delete, or go back to the tool's own words; part
 * of the same draft as the rest of the Tools screens.
 */
@Composable
fun KeywordsScreen(settings: SettingsViewModel, name: String, onBack: () -> Unit) {
    val tool = Tools.byName(name)
    if (tool == null) {
        LaunchedEffect(name) { onBack() }
        return
    }
    val draft by settings.draft.collectAsStateWithLifecycle()
    val words = draft.getValue(name).keywords
    fun change(words: List<String>) = settings.update(name) { it.copy(keywords = words) }
    // The word being edited (its index), -1 for a new one, null when no dialog is open.
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }

    val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        Modifier.nestedScroll(bar.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = { TopBar(stringResource(R.string.settings_keywords), subtitle = tool.title, onBack = onBack, scroll = bar) },
        bottomBar = { SaveBar(settings) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editing = -1 },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.settings_add)) },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 96.dp)) {
            item {
                Text(stringResource(R.string.settings_requests_with_these_words_go),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (words.isEmpty()) item {
                Text(stringResource(R.string.settings_no_keywords_used_only_when),
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            items(words.size, key = { words[it] }) { index ->
                SegmentedListItem(
                    onClick = { editing = index },
                    shapes = ListItemDefaults.segmentedShapes(index, words.size),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = ListItemDefaults.SegmentedGap / 2),
                    trailingContent = {
                        IconButton(onClick = { change(words - words[index]) }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.settings_delete_s, words[index]))
                        }
                    },
                ) { Text(words[index]) }
            }
            if (words != tool.keywords) item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { change(tool.keywords) }) { Text(stringResource(R.string.settings_reset_to_default_words)) }
                }
            }
        }
    }

    editing?.let { index ->
        KeywordDialog(
            initial = words.getOrNull(index).orEmpty(),
            taken = words.filterIndexed { i, _ -> i != index },
            onDone = { word ->
                change(if (index in words.indices) words.toMutableList().apply { this[index] = word } else words + word)
                editing = null
            },
            onCancel = { editing = null },
        )
    }
}

/** Adds a keyword ([initial] empty) or edits one; [taken] are the tool's other words, which it can't repeat. */
@Composable
private fun KeywordDialog(initial: String, taken: List<String>, onDone: (String) -> Unit, onCancel: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val word = Keywords.clean(text)
    val problem = when {
        text.isBlank() -> null
        word == null -> "At most ${Keywords.MAX_LENGTH} characters"
        word in taken -> "Already a keyword"
        else -> null
    }
    val ok = word != null && problem == null
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(if (initial.isEmpty()) "Add keyword" else "Edit keyword") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.focusRequester(focus),
                label = { Text(stringResource(R.string.settings_word_or_phrase)) },
                singleLine = true,
                isError = problem != null,
                supportingText = { Text(problem ?: "For example \"lamp\" or \"night light\"") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (ok) onDone(word!!) }),
            )
        },
        confirmButton = { TextButton(onClick = { onDone(word!!) }, enabled = ok) { Text(if (initial.isEmpty()) "Add" else "Save") } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.newreminder_cancel)) } },
    )
}

/**
 * A settings page's top bar: Material 3 Expressive's large flexible bar, which collapses into a
 * small one as the page scrolls ([scroll], whose nested scroll the page's Scaffold takes). Settings
 * pages sit on surfaceContainer, so their grouped rows (surface) stand out, as in Android's settings.
 */
@Composable
internal fun TopBar(title: String, subtitle: String? = null, onBack: () -> Unit, scroll: TopAppBarScrollBehavior) {
    LargeFlexibleTopAppBar(
        title = { Text(title) },
        subtitle = subtitle?.let { { Text(it) } },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_back)) } },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        scrollBehavior = scroll,
    )
}

/** An icon in a tonal circle, for list rows; muted when [active] is false (a tool that's off). */
@Composable
internal fun IconBadge(@DrawableRes icon: Int, active: Boolean = true, size: Int = 40) = IconBadge(painterResource(icon), active, size)

/** A Material icon of the core set, in the same badge. */
@Composable
internal fun IconBadge(icon: androidx.compose.ui.graphics.vector.ImageVector, active: Boolean = true, size: Int = 40) =
    IconBadge(androidx.compose.ui.graphics.vector.rememberVectorPainter(icon), active, size)

@Composable
private fun IconBadge(icon: androidx.compose.ui.graphics.painter.Painter, active: Boolean, size: Int) {
    Surface(
        shape = CircleShape,
        color = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(size.dp),
    ) { Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, Modifier.size((size * 0.5).dp)) } }
}

@Composable
private fun Header(tool: Tool) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        IconBadge(tool.icon, size = 56)
        Text(tool.description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

/**
 * Asks Android for those of the permissions that aren't granted yet; [onResult] says whether all
 * were allowed. None missing: it's true at once, without asking. The tool pages and setup share it.
 */
@Composable
internal fun rememberPermissionsAsk(onResult: (Boolean) -> Unit = {}): (List<String>) -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result -> onResult(result.values.all { it }) }
    return { permissions ->
        val missing = permissions.filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) launcher.launch(missing.toTypedArray()) else onResult(true)
    }
}

/** Ferb's page in Android's settings: where a permission Android won't ask for again is allowed. */
internal fun openAppSettings(context: Context) =
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))

/** The notes folder picker (Storage Access Framework): a folder picked is saved at once, then [onPicked]. */
@Composable
internal fun rememberFolderPick(notes: SafNotes, onPicked: () -> Unit = {}): () -> Unit {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            notes.pick(tree)
            onPicked()
        }
    }
    return { pick.launch(null) }
}

/** What a permission lets the tool see, in words. */
private fun permissionTitle(permission: String) = when (permission) {
    Manifest.permission.READ_CONTACTS -> "Contacts"
    Manifest.permission.CALL_PHONE -> "Calls"
    Manifest.permission.READ_CALENDAR -> "Calendar"
    Manifest.permission.WRITE_CALENDAR -> "Adding events"
    else -> permission.substringAfterLast('.').lowercase().replace('_', ' ')
}

/**
 * What the tool needs from Android (e.g. the contacts), shown only while it's missing: Allow asks;
 * once Android won't ask again ([PermissionStep]), the button opens the app's page in Android's settings.
 */
@Composable
private fun PermissionsCard(tool: Tool) {
    val context = LocalContext.current
    fun granted() = tool.permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    var allowed by remember { mutableStateOf(granted()) }
    val allow = rememberPermissionFlow { allowed = granted() }
    val settingsOnly = allow.step(tool.permissions) == PermissionStep.OpenSettings
    // Back from Android's settings, or the permission changed while away.
    LifecycleResumeEffect(tool) {
        allowed = granted()
        onPauseOrDispose { }
    }
    AnimatedVisibility(!allowed, enter = expandVertically(), exit = shrinkVertically()) {
        Card(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        ) {
            Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_needs_s, tool.permissions.joinToString { permissionTitle(it) }.lowercase()), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge)
                Button(onClick = { allow.run(tool.permissions) }) { Text(if (settingsOnly) "Open settings" else "Allow") }
            }
        }
    }
}

/**
 * A row that toggles as a whole; the switch only shows the state. A plain clickable row: the
 * checkable ListItem fills checked rows with a tint, which read as a highlight, not a setting.
 */
@Composable
private fun SwitchRow(title: String, checked: Boolean, shapes: ListItemShapes, enabled: Boolean = true, warning: String? = null, note: String? = null, onChange: (Boolean) -> Unit) {
    SegmentedListItem(
        onClick = { onChange(!checked) },
        shapes = shapes,
        enabled = enabled,
        supportingContent = warning?.let { { Text(it, color = MaterialTheme.colorScheme.error) } } ?: note?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
    ) { Text(title) }
}

/** The confidence slider, in steps of 0.05, with the value in a badge and a way back to the default. */
@Composable
private fun ConfidenceSetting(config: ToolConfig, default: ToolConfig, shapes: ListItemShapes, enabled: Boolean, onChange: (Double) -> Unit) {
    val dim = if (enabled) 1f else 0.38f
    SegmentedListItem(shapes = shapes) { Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_run_without_asking_from), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = dim))
                Text(stringResource(R.string.settings_lower_means_fewer_questions), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = dim))
            }
            Surface(shape = CircleShape, color = if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest) {
                Text(String.format(Locale.US, "%.2f", config.runFrom), Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge, color = LocalContentColor.current.copy(alpha = dim))
            }
        }
        // Continuous (18 tick marks were busy); values snap to 0.05 in onValueChange.
        val slider = remember {
            SliderState(value = config.runFrom.toFloat(), trackRange = ToolConfig.MIN_RUN_FROM.toFloat()..ToolConfig.MAX_RUN_FROM.toFloat())
        }
        slider.value = config.runFrom.toFloat() // follows the draft, e.g. after Reset or Discard
        Slider(state = slider, onValueChange = { onChange((it * 20).roundToInt() / 20.0) }, enabled = enabled)
        if (config.runFrom != default.runFrom) {
            TextButton(onClick = { onChange(default.runFrom) }, enabled = enabled, modifier = Modifier.align(Alignment.End)) {
                Text(String.format(Locale.US, "Reset to %.2f", default.runFrom))
            }
        }
    } }
}

/**
 * Which calendar new events go to, as one row that opens a menu of the phone's calendars that take
 * events, read whenever the page shows (so after allowing access). Until one is picked, the
 * account's own ([CalendarBook.target]).
 */
@Composable
private fun CalendarSetting(title: String, chosen: String, enabled: Boolean, onChoose: (String) -> Unit) {
    val context = LocalContext.current
    // Read off the main thread, on each resume (review P2-137: a provider query on Main).
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumed++
        onPauseOrDispose { }
    }
    val all by produceState<List<CalendarInfo>?>(null, resumed) {
        value = withContext(Dispatchers.IO) { CalendarBook.from(context).calendars() }
    }
    val writable = all?.filter { it.writable }.orEmpty()
    val current = all?.let { CalendarBook.target(it, chosen) }
    var open by remember { mutableStateOf(false) }
    Spacer(Modifier.height(16.dp))
    Group(listOf { shapes ->
        Box {
            SegmentedListItem(
                onClick = { open = true },
                shapes = shapes,
                enabled = enabled && writable.isNotEmpty(),
                supportingContent = {
                    Text(when {
                        all == null -> "Allow the calendar to choose one"
                        writable.isEmpty() -> "No calendar on this phone takes events"
                        else -> current?.name ?: "None"
                    })
                },
                trailingContent = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
            ) { Text(title) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                writable.forEach { calendar ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(calendar.name)
                                where(calendar)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        },
                        leadingIcon = { RadioButton(selected = calendar.id == current?.id, onClick = null) },
                        onClick = { open = false; onChoose(calendar.id.toString()) },
                    )
                }
            }
        }
    })
}

/** Where a calendar lives, when its name doesn't say: only on this phone, or another account's. */
private fun where(calendar: CalendarInfo) = when {
    calendar.local -> "Only on this phone"
    calendar.account != calendar.name -> calendar.account
    else -> null
}

/**
 * The notes folder: the one the user picked in their vault (Storage Access Framework), or none.
 * Picking it is saved at once, apart from the tools' draft: Android grants it there and then.
 */
@Composable
private fun NotesFolderSetting(notes: SafNotes, enabled: Boolean, onPicked: () -> Unit = {}) {
    var name by remember { mutableStateOf(notes.folderName().takeIf { notes.ready }) }
    val pick = rememberFolderPick(notes) { name = notes.folderName(); onPicked() }
    // Whether it's a vault's top folder: a warning when not, nothing blocked.
    val vault by produceState<VaultCheck.Outcome?>(null, name) {
        value = if (name == null) null else withContext(Dispatchers.IO) { notes.vaultCheck() }
    }
    Spacer(Modifier.height(16.dp))
    Group(listOf { shapes ->
        SegmentedListItem(
            onClick = pick,
            shapes = shapes,
            enabled = enabled,
            supportingContent = { Text(name ?: "None yet") },
            trailingContent = { Text(if (name == null) "Pick" else "Change", color = MaterialTheme.colorScheme.primary) },
        ) { Text(stringResource(R.string.settings_notes_folder)) }
    })
    vault?.let(VaultCheck::warning)?.let {
        Text(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

/** What's on the phone for the providers, read off the main thread on each resume and when [again] changes; null until read. */
@Composable
private fun rememberFacts(settings: SettingsViewModel, again: Int = 0): ProviderFacts? {
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumed++
        onPauseOrDispose { }
    }
    val facts by produceState<ProviderFacts?>(null, resumed, again) { value = withContext(Dispatchers.IO) { settings.facts() } }
    return facts
}

/**
 * A tool's page: the provider that does its work, which opens Settings → Providers; when it can't
 * run, why, in red, and the fix (the notes folder's picker, in place).
 */
@Composable
private fun ProviderUse(settings: SettingsViewModel, tool: Tool, onOpenProviders: () -> Unit) {
    val choice by settings.providers.collectAsStateWithLifecycle()
    var again by remember { mutableIntStateOf(0) }
    val facts = rememberFacts(settings, again) ?: return
    val provider = Providers.provider(tool, choice, facts)
    val blocked = Providers.blocker(tool, choice, facts)
    val pick = rememberFolderPick(settings.notes) { again++ }
    val picks = blocked?.fix == Fix.PickFolder
    Spacer(Modifier.height(16.dp))
    Group(listOf { shapes ->
        SegmentedListItem(
            onClick = if (picks) pick else onOpenProviders,
            shapes = shapes,
            supportingContent = {
                if (blocked != null) Text(blocked.why, color = MaterialTheme.colorScheme.error)
                else Text("Change it in Providers")
            },
            trailingContent = {
                if (picks) Text("Pick", color = MaterialTheme.colorScheme.primary)
                else Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            },
        ) { Text("Uses: " + (provider?.label ?: tool.domain?.title.orEmpty())) }
    })
}

/**
 * Settings → Providers: the app that does each domain's work, chosen once for every tool that
 * uses it, with what each can do. Saved at once. The calendar new events go to, and the notes
 * folder Markdown notes and lists are kept in, are set here too.
 */
@Composable
fun ProvidersScreen(settings: SettingsViewModel, onBack: () -> Unit) {
    val choice by settings.providers.collectAsStateWithLifecycle()
    var again by remember { mutableIntStateOf(0) }
    val facts = rememberFacts(settings, again)
    val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        Modifier.nestedScroll(bar.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = { TopBar(stringResource(R.string.settings_providers), onBack = onBack, scroll = bar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text("The apps that do the tools' work. A tool whose app can't do something is unavailable, and says why.",
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val f = facts ?: return@Column
            Domain.entries.forEach { domain ->
                SectionTitle(domain.title)
                val offered = Providers.offered(domain, f)
                val resolved = Providers.resolve(domain, choice, f)
                val current = (resolved as? Resolved.Found)?.provider
                // Each says what the phone lacks for it.
                if (offered.isNotEmpty()) Group(offered.map { offer ->
                    { shapes ->
                        SegmentedListItem(
                            selected = offer.provider == current,
                            onClick = { settings.choose(domain, offer.provider.id) },
                            shapes = shapes,
                            supportingContent = {
                                Column {
                                    Text(offer.provider.description)
                                    // Red only for what stops it working; an optional app, the normal colour.
                                    offer.missing?.let { Text(it.why, color = if (it.blocks) MaterialTheme.colorScheme.error else Color.Unspecified) }
                                }
                            },
                            leadingContent = { RadioButton(selected = offer.provider == current, onClick = null) },
                        ) { Text(offer.provider.label) }
                    }
                })
                if (resolved is Resolved.Missing) Text(resolved.why, Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Text("Used by " + Tools.all.filter { it.domain == domain }.joinToString(", ") { it.title },
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                when (domain) {
                    // The user's finding (2026-10-19): links reach a vault Obsidian has loaded; forum reports
                    // say links to a never-opened vault fail silently on mobile.
                    Domain.Notes -> if (current == dev.abhay.assistant.providers.MarkdownNotes) Text("Notes open in Obsidian when their vault has been opened in Obsidian at least once.",
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Domain.Calendar -> CalendarSetting("Add events to", choice.calendar, enabled = true, onChoose = settings::chooseCalendar)
                    Domain.Lists -> NotesFolderSetting(settings.notes, enabled = true) { again++ }
                    Domain.Clock -> Unit
                }
            }
        }
    }
}

/** The JSON schema Needle 3 gets, behind a toggle: useful when tuning, noise otherwise. */
@Composable
private fun Schema(tool: Tool) {
    var shown by rememberSaveable { mutableStateOf(false) }
    Spacer(Modifier.height(16.dp))
    Group(listOf { shapes ->
        SegmentedListItem(
            onClick = { shown = !shown },
            shapes = shapes,
            trailingContent = {
                Icon(if (shown) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = null)
            },
        ) { Text(stringResource(R.string.settings_what_needle_3_sees)) }
    })
    AnimatedVisibility(shown, enter = expandVertically(), exit = shrinkVertically()) {
        Card(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Text(remember(tool) { JSONObject(tool.schema).toString(2) }, Modifier.padding(12.dp),
                style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
    }
}

/**
 * Save and Discard, only while there are unsaved changes across the Tools screens. Edge to edge,
 * its colour runs behind the navigation buttons and its contents stay above them.
 */
@Composable
private fun SaveBar(settings: SettingsViewModel) {
    val draft by settings.draft.collectAsStateWithLifecycle()
    val saved by settings.saved.collectAsStateWithLifecycle()
    val valid = ToolSettings.enabledNames(draft).isNotEmpty()
    AnimatedVisibility(draft != saved, enter = expandVertically(), exit = shrinkVertically()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest) {
            Column(Modifier.navigationBarsPadding()) {
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (valid) "Unsaved changes" else "Turn on at least one tool", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (valid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                    TextButton(onClick = settings::discard) { Text(stringResource(R.string.settings_discard)) }
                    Spacer(Modifier.size(8.dp))
                    Button(onClick = settings::save, enabled = valid) { Text(stringResource(R.string.newreminder_save)) }
                }
            }
        }
    }
}

@Composable
private fun UnsavedDialog(settings: SettingsViewModel, onDone: () -> Unit, onCancel: () -> Unit) {
    val draft by settings.draft.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.settings_save_changes)) },
        text = { Text(stringResource(R.string.settings_nothing_changes_until_you_save)) },
        confirmButton = {
            TextButton(onClick = { settings.save(); onDone() }, enabled = ToolSettings.enabledNames(draft).isNotEmpty()) { Text(stringResource(R.string.newreminder_save)) }
        },
        dismissButton = { TextButton(onClick = { settings.discard(); onDone() }) { Text(stringResource(R.string.settings_discard)) } },
    )
}
