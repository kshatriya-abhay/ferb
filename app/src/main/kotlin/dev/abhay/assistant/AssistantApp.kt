package dev.abhay.assistant

import android.app.Application
import dev.abhay.assistant.engine.AssistantEngine
import dev.abhay.assistant.tools.CalendarBook
import dev.abhay.assistant.tools.ContactBook
import dev.abhay.assistant.tools.InstalledApps
import dev.abhay.assistant.tools.ToolSettings
import dev.abhay.assistant.link.FerbLink
import dev.abhay.assistant.notes.SafNotes
import dev.abhay.assistant.reminders.FileReminderStore
import dev.abhay.assistant.reminders.ReminderAlarms
import dev.abhay.assistant.reminders.ReminderBook
import dev.abhay.assistant.onboarding.Onboarding
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** One model, one tool configuration, one app list, one contact book and one calendar per process, shared by the screens. */
class AssistantApp : Application() {
    val engine by lazy { AssistantEngine(this) }
    val toolSettings by lazy { ToolSettings(this) }
    /** The providers chosen (Settings → Providers), and what's on the phone, read each time it's asked. */
    val providers by lazy { dev.abhay.assistant.providers.ProviderSettings(this) }
    val providerLookup: dev.abhay.assistant.providers.ProviderLookup by lazy {
        dev.abhay.assistant.providers.ProviderLookup { dev.abhay.assistant.providers.ProviderSettings.read(this, notes.ready) }
    }
    val apps by lazy { InstalledApps.from(this) }
    val contacts by lazy { ContactBook.from(this) }
    val calendar by lazy { CalendarBook.from(this) }
    val link by lazy { FerbLink(this) }
    val onboarding by lazy { Onboarding.from(this) }
    val notes by lazy { SafNotes(this) }
    /** Where a request's calls run, for the process ([dev.abhay.assistant.request.CallQueue]), in the assistant's screen if it's in front, else the app. */
    val callQueue by lazy { dev.abhay.assistant.request.CallQueue(dev.abhay.assistant.tools.CallRunner(foreground.inFront), { foreground.activity ?: this }) }

    /**
     * Optional models the user added (Shruti), in the no-backup folder: kept through updates, never in a
     * backup or a transfer to a new phone.
     */
    val models by lazy { dev.abhay.assistant.voice.ModelStore(java.io.File(noBackupFilesDir, "models")) }

    /** Shruti's file, if it's on this phone. */
    fun shrutiFile(): java.io.File? = models.installed(dev.abhay.assistant.voice.OptionalModel.Shruti)?.file

    /** How Ferb understands a request: audio processing, rewrite, tool selection (Settings). */
    val pipeline by lazy {
        dev.abhay.assistant.pipeline.PipelineSettings(this)
    }

    /**
     * Reads Ferb Link's status again, off the main thread (a call into another app: about 250 ms
     * when its process was killed), and tells the pipeline. [heard]: as [dev.abhay.assistant.pipeline.PipelineSettings.linkChanged].
     */
    suspend fun refreshLink(heard: Boolean? = null) {
        val status = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { link.status() }
        pipeline.linkChanged(linkState(status), heard)
    }

    /** Ferb Link's [status] as the pipeline sees it. */
    fun linkState(status: dev.abhay.assistant.link.LinkStatus): dev.abhay.assistant.pipeline.PipelineSettings.LinkState {
        val ready = status as? dev.abhay.assistant.link.LinkStatus.Ready
        return dev.abhay.assistant.pipeline.PipelineSettings.LinkState(
            installed = status != dev.abhay.assistant.link.LinkStatus.NotInstalled, ready = ready != null, audio = ready?.audio == true)
    }
    /** Gemini Nano's speech recognition (POC), when picked in Settings. */
    val nanoEars by lazy { dev.abhay.assistant.voice.NanoEars(foreground.inFront) }

    private val geminiFollow = java.util.concurrent.atomic.AtomicBoolean()
    /**
     * From the first check on, the steps follow Gemini Nano's state: each part counts once AICore
     * has answered, so Ferb works on what's there while a download runs and switches to Gemini
     * Nano the moment it's ready. Each time Ferb comes back to the front it checks again (the
     * chat's own note when a download is ready: [dev.abhay.assistant.ui.ChatSession]). Started by
     * the first screen that checks it; once per process.
     */
    fun followGemini() {
        if (!geminiFollow.compareAndSet(false, true)) return
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
        scope.launch {
            nanoEars.setup
                .filter { s -> s.parts.none { it == dev.abhay.assistant.voice.Part.Checking } }
                .map { s -> dev.abhay.assistant.voice.GeminiSetup.abilities(s) }
                .distinctUntilChanged()
                .collect { (speech, rewrite, here) -> pipeline.geminiChecked(speech, rewrite, here) }
        }
        scope.launch {
            // Coming back, not the resume that's on now (its screen has just checked).
            foreground.inFront.drop(1).filter { it }.collect { nanoEars.resumed() }
        }
        scope.launch {
            // Ferb Link may have been set up, paired or turned off meanwhile: on this resume and each one after.
            foreground.inFront.filter { it }.collect { refreshLink() }
        }
    }
    /** How long the chat is kept (Settings → Chat history). */
    val chatKeep by lazy { dev.abhay.assistant.chat.ChatKeep(this) }
    /** The kept chat: in the no-backup folder, so it's never in a backup or a transfer to a new phone either. */
    val chatLog by lazy {
        dev.abhay.assistant.chat.ChatLog(dev.abhay.assistant.chat.FileChatStore(java.io.File(noBackupFilesDir, "chat.json")),
            keep = { chatKeep.keep.value }, now = java.time.Instant::now)
    }
    val reminders by lazy { ReminderBook(FileReminderStore(java.io.File(filesDir, "reminders.json"))) { java.time.LocalDateTime.now() } }
    val alarms by lazy { ReminderAlarms(this) }

    /** The reminders scheduled from Ferb's store: on launch, and after any change. */
    fun syncReminders() {
        kotlin.concurrent.thread {
            dev.abhay.assistant.reminders.ReminderReceiver.showMissed(this, this)
            reminders.catchUp()
            reminders.prune()
            reminders.schedule(alarms::sync)
        }
    }
    /** Clears a reminder (the Reminders tab): out of the store, its alarm cancelled and its notification taken down. Blocking. */
    fun clearReminder(id: String): dev.abhay.assistant.reminders.Reminder? = reminders.clear(id)?.also {
        dev.abhay.assistant.reminders.ReminderReceiver.cancel(this, id)
        reminders.schedule(alarms::sync)
    }

    /** Takes an entry off the Reminders tab's Recent ([dev.abhay.assistant.reminders.ReminderBook.dismiss]). Blocking. */
    fun dismissReminder(id: String): dev.abhay.assistant.reminders.Reminder? = reminders.dismiss(id)?.also {
        reminders.schedule(alarms::sync)
    }

    /** Undo for [clearReminder] and [dismissReminder]: the reminder and its alarm back. Blocking. */
    fun restoreReminder(reminder: dev.abhay.assistant.reminders.Reminder) {
        reminders.restore(reminder)
        reminders.schedule(alarms::sync)
    }

    lateinit var foreground: ForegroundTracker
        private set

    override fun onCreate() {
        super.onCreate()
        // Before any activity starts, so the first resume is seen.
        foreground = ForegroundTracker(this)
        syncReminders()
        kotlin.concurrent.thread {
            // A copy a crash left half-done goes; then whether Shruti is here.
            models.cleanUp()
            pipeline.shrutiChecked(shrutiFile() != null)
        }
    }
}

