@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.abhay.assistant.ui

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.IconButton
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.Tab
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.abhay.assistant.R
import dev.abhay.assistant.reminders.Reminder
import dev.abhay.assistant.reminders.RecentReminder
import dev.abhay.assistant.reminders.ReminderBook
import dev.abhay.assistant.reminders.ReminderTime
import java.time.LocalDateTime
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.abhay.assistant.notes.NoteRef
import dev.abhay.assistant.notes.NoteStore
import dev.abhay.assistant.notes.SafNotes
import dev.abhay.assistant.notes.VaultCheck
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Notes screen: two primary tabs, swiped between or tapped. Notes: the notes Ferb made in the
 * notes folder ([NoteStore.ferbs]), newest first; tap one to read it. Without a folder, a way to
 * pick one (in the Obsidian vault, say). Reminders: [RemindersTab]. Both are read again whenever the
 * screen comes back, as Obsidian and Syncthing change the folder too.
 */
@Composable
fun NotesScreen(viewModel: AssistantViewModel, onOpen: (NoteRef) -> Unit, onBack: () -> Unit, tab: NotesTab = NotesTab.Notes, onNewReminder: () -> Unit = {}) {
    val notes = viewModel.notes
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumed++
        onPauseOrDispose { }
    }
    // Each load waits for the first resume, which comes right after the first composition: started
    // on both, the blocking folder reads ran twice per open (review P2-144).
    val list by produceState<List<NoteRef>?>(null, resumed) {
        if (resumed == 0) return@produceState
        value = withContext(Dispatchers.IO) { if (notes.ready) NoteStore.ferbs(notes.list(), notes::read).sortedByDescending { it.modified } else null }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            notes.pick(tree)
            resumed++
        }
    }
    // A folder that isn't a vault's top folder: said above the notes, nothing blocked.
    val warning by produceState<String?>(null, resumed) {
        if (resumed == 0) return@produceState
        value = withContext(Dispatchers.IO) { if (notes.ready) VaultCheck.warning(notes.vaultCheck()) else null }
    }
    val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val pager = rememberPagerState(initialPage = tab.ordinal) { NotesTab.entries.size }
    val scope = rememberCoroutineScope()
    val motion = MaterialTheme.motionScheme
    val snackbar = remember { SnackbarHostState() }
    val couldntClear = stringResource(R.string.notes_couldn_t_clear_it)
    val clearedLine = stringResource(R.string.notes_reminder_cleared)
    val undoLabel = stringResource(R.string.notes_undo)
    // Reminders cleared here, hidden at once while the store catches up (and shown again on Undo).
    var hidden by remember { mutableStateOf(emptySet<String>()) }
    // Upcoming's clear removes the reminder (a repeat entirely); Recent's takes the entry off Recent.
    val clear = { reminder: Reminder, recent: Boolean ->
        val key = rowKey(reminder, recent)
        hidden = hidden + key
        scope.launch {
            val cleared = withContext(Dispatchers.IO) {
                if (recent) viewModel.dismissReminder(reminder.id) else viewModel.clearReminder(reminder.id)
            }
            if (cleared == null) {
                hidden = hidden - key
                snackbar.showSnackbar(couldntClear)
                return@launch
            }
            val undo = snackbar.showSnackbar(clearedLine, actionLabel = undoLabel, withDismissAction = true, duration = SnackbarDuration.Long)
            if (undo == SnackbarResult.ActionPerformed) {
                withContext(Dispatchers.IO) { viewModel.restoreReminder(cleared) }
                hidden = hidden - key
            }
        }
        Unit
    }
    val reminderList = rememberLazyListState()
    Scaffold(Modifier.nestedScroll(bar.nestedScrollConnection), containerColor = MaterialTheme.colorScheme.surfaceContainer,
        snackbarHost = { SnackbarHost(snackbar) },
        // New reminder: an extended FAB, as its label makes a screen's main action clear
        // (https://m3.material.io/components/extended-fab/guidelines), only on the Reminders tab,
        // scaling and fading with the theme's springs as the tab changes, and collapsing to its
        // icon once the list scrolls, as the guidance suggests for long lists.
        floatingActionButton = {
            AnimatedVisibility(pager.targetPage == NotesTab.Reminders.ordinal,
                enter = scaleIn(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
                exit = scaleOut(motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec())) {
                val atTop by remember { derivedStateOf { reminderList.firstVisibleItemIndex == 0 && reminderList.firstVisibleItemScrollOffset == 0 } }
                NewReminderButton(expanded = atTop, onClick = onNewReminder)
            }
        },
        topBar = {
            Column {
                TopBar(stringResource(R.string.assistant_notes), subtitle = notes.folderName(), onBack = onBack, scroll = bar)
                // Primary tabs, under the top bar (https://m3.material.io/components/tabs/guidelines);
                // a tap moves the pager with the theme's spatial spring, as the screens move.
                PrimaryTabRow(selectedTabIndex = pager.currentPage, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    NotesTab.entries.forEach { tab ->
                        Tab(selected = pager.currentPage == tab.ordinal, text = { Text(stringResource(tab.title)) },
                            onClick = { scope.launch { pager.animateScrollToPage(tab.ordinal, animationSpec = motion.defaultSpatialSpec()) } })
                    }
                }
            }
        }) { padding ->
        HorizontalPager(pager, Modifier.padding(padding).fillMaxSize(), verticalAlignment = Alignment.Top) { page ->
            when (NotesTab.entries[page]) {
                NotesTab.Notes -> NotesList(notes, list, warning, onPick = { pick.launch(null) }, onOpen = onOpen)
                NotesTab.Reminders -> RemindersTab(viewModel, reminderList, resumed, hidden, onClear = clear)
            }
        }
    }
}

enum class NotesTab(@androidx.annotation.StringRes val title: Int) { Notes(R.string.notes_notes), Reminders(R.string.notes_reminders) }

/**
 * The Reminders tab's "New reminder" button, its label shrunk away once the list scrolls. Named on
 * the button itself: the extended FAB's label is drawn but left out of Android's accessibility tree
 * (0.2: an unnamed button to TalkBack and uiautomator), and the icon alone has no name.
 */
@Composable
internal fun NewReminderButton(expanded: Boolean, onClick: () -> Unit) {
    val label = stringResource(R.string.newreminder_new_reminder)
    ExtendedFloatingActionButton(onClick = onClick, expanded = expanded, modifier = Modifier.semantics { contentDescription = label },
        icon = { Icon(painterResource(R.drawable.ic_alarm_add), contentDescription = null) }, text = { Text(label) })
}

@Composable
private fun NotesList(notes: SafNotes, shown: List<NoteRef>?, warning: String?, onPick: () -> Unit, onOpen: (NoteRef) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        warning?.let {
            // Not an error: notes are saved; they just won't open in Obsidian.
            Text(it, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        when {
            !notes.ready -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Button(onClick = onPick) { Text(stringResource(R.string.notes_pick_a_notes_folder)) }
            }
            shown == null -> Loading()
            shown.isEmpty() -> Empty(stringResource(R.string.notes_no_notes_yet))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = LIST_PADDING, verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                itemsIndexed(shown, key = { _, n -> n.id }) { i, note ->
                    SegmentedListItem(
                        onClick = { onOpen(note) },
                        shapes = ListItemDefaults.segmentedShapes(i, shown.size),
                        supportingContent = { Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(note.modified))) },
                    ) { Text(note.name) }
                }
            }
        }
    }
}

/**
 * Two sections. Upcoming: every reminder still to come, soonest first ([ReminderBook.upcoming],
 * what the alarms are set for), with its next time and repeat. Recent: those whose last occurrence
 * showed or was done in the past day, newest first, quieter ([ReminderBook.recent]); a repeat can
 * be in both. Rows aren't clickable; each has a clear button ([onClear]), and those just cleared
 * are [hidden] (by [rowKey]). A section without rows has no header; with neither, a short line.
 * Read again when the screen comes back and whenever the reminders change.
 */
@Composable
private fun RemindersTab(viewModel: AssistantViewModel, state: LazyListState, resumed: Int, hidden: Set<String>, onClear: (Reminder, Boolean) -> Unit) {
    val reminders = viewModel.reminders
    val changed by reminders.changes.collectAsStateWithLifecycle()
    val shown by produceState<Triple<List<Reminder>, List<RecentReminder>, LocalDateTime>?>(null, resumed, changed) {
        if (resumed == 0) return@produceState
        value = withContext(Dispatchers.IO) { Triple(reminders.upcoming(), reminders.recent(), LocalDateTime.now()) }
    }
    val (allUpcoming, allRecent, now) = shown ?: return Loading()
    val upcoming = allUpcoming.filter { rowKey(it, recent = false) !in hidden }
    val recent = allRecent.filter { rowKey(it.reminder, recent = true) !in hidden }
    if (upcoming.isEmpty() && recent.isEmpty()) return Empty(ReminderTime.NONE_UPCOMING)
    // One just made by hand: scrolled to, in its place (under Upcoming's header).
    val added by viewModel.justAdded.collectAsStateWithLifecycle()
    LaunchedEffect(upcoming, added) {
        val at = upcoming.indexOfFirst { it.id == added }
        if (at >= 0) {
            state.animateScrollToItem(at + 1)
            viewModel.justAdded.value = null
        }
    }
    val clearButton: @Composable (Reminder, Boolean) -> Unit = { reminder, isRecent ->
        IconButton(onClick = { onClear(reminder, isRecent) }) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.notes_clear_reminder)) }
    }
    // Room under the last row for the FAB.
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        if (upcoming.isNotEmpty()) {
            item(key = "upcoming") { SectionHeader(stringResource(R.string.notes_upcoming), Modifier.animateItem()) }
            itemsIndexed(upcoming, key = { _, r -> rowKey(r, recent = false) }) { i, reminder ->
                val supporting = listOfNotNull(ReminderTime.next(reminder.due, now), ReminderTime.repeat(reminder)).joinToString(" · ")
                SegmentedListItem(shapes = ListItemDefaults.segmentedShapes(i, upcoming.size), modifier = Modifier.animateItem(),
                    leadingContent = { IconBadge(R.drawable.ic_reminder) }, supportingContent = { Text(supporting) },
                    trailingContent = { clearButton(reminder, false) },
                ) { Text(reminder.title) }
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent") { SectionHeader(stringResource(R.string.notes_recent), Modifier.animateItem().padding(top = if (upcoming.isEmpty()) 0.dp else 16.dp)) }
            itemsIndexed(recent, key = { _, e -> rowKey(e.reminder, recent = true) }) { i, entry ->
                // Quieter: a muted badge with a tick, and the secondary text colour.
                val quiet = MaterialTheme.colorScheme.onSurfaceVariant
                val supporting = listOfNotNull(ReminderTime.recent(entry, now), ReminderTime.repeat(entry.reminder)).joinToString(" · ")
                SegmentedListItem(shapes = ListItemDefaults.segmentedShapes(i, recent.size), modifier = Modifier.animateItem(),
                    leadingContent = { IconBadge(R.drawable.ic_check, active = false) }, supportingContent = { Text(supporting, color = quiet) },
                    trailingContent = { clearButton(entry.reminder, true) },
                ) { Text(entry.reminder.title, color = quiet) }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(start = 16.dp, bottom = 8.dp, top = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

/** A row's key: a repeat can be in both sections. */
private fun rowKey(reminder: Reminder, recent: Boolean) = (if (recent) "r:" else "u:") + reminder.id

private val LIST_PADDING = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)

@Composable
private fun Loading() = Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) { LoadingIndicator() }

@Composable
private fun Empty(text: String) = Text(text, Modifier.padding(24.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
