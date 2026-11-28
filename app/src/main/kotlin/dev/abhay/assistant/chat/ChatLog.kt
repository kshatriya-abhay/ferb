package dev.abhay.assistant.chat

import android.util.Log
import java.io.File
import java.time.Duration
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

/** How long the chat is kept (Settings → Chat history). */
enum class Keep(val key: String, private val age: Duration?) {
    None("none", Duration.ZERO), Day("1d", Duration.ofDays(1)), Week("7d", Duration.ofDays(7)), Month("30d", Duration.ofDays(30)), Forever("forever", null);

    /** What of [records] is young enough to keep at [now]: anything at or after the cutoff, a time ahead of [now] too (a clock set back). */
    fun kept(records: List<ChatRecord>, now: Instant): List<ChatRecord> = records.filter { keeps(it.at, now) }

    /** Whether a message asked [at] (epoch ms) is kept at [now]. */
    fun keeps(at: Long, now: Instant): Boolean = when (age) {
        null -> true
        Duration.ZERO -> false
        else -> at >= now.minus(age).toEpochMilli()
    }

    companion object {
        val DEFAULT = Week
        fun of(key: String?): Keep = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/**
 * A past request and what came of it, as words only: nothing in it can run, so a reply restored
 * from another day is a record, never a card that acts. [at]: when it was asked, epoch ms.
 */
data class ChatRecord(
    val at: Long,
    val request: String,
    val heard: String? = null,
    val understood: String? = null,
    val head: Head? = null,
    val reply: List<RecordLine>,
    /** For [Head.Off]: the tool that was off. */
    val offTool: String? = null,
)

/** The reply's line above its calls, when it had one. */
enum class Head { Error, Off, NothingAsked, CantDo, NotDone }

/** One call's line: its tool's icon ([tool]), what it did or would have done, and a result's list. */
data class RecordLine(val text: String, val tool: String? = null, val kind: Kind = Kind.Done, val items: List<RecordItem> = emptyList()) {
    enum class Kind { Done, Failed, NotDone }
}

data class RecordItem(val lead: String, val text: String, val detail: String? = null)

/** Where the chat is kept: a file of Ferb's own ([FileChatStore]), or memory in tests. */
interface ChatStore {
    fun load(): List<ChatRecord>
    fun save(records: List<ChatRecord>)
    fun clear()
}

/**
 * The kept chat, as [keep] allows at [now]: what's older is deleted when it's restored (each start)
 * and at each save; with [Keep.None], or an empty chat, there's no file at all.
 */
class ChatLog(private val store: ChatStore, private val keep: () -> Keep, private val now: () -> Instant) {
    @Synchronized
    fun restore(): List<ChatRecord> {
        val all = store.load()
        val kept = keep().kept(all, now())
        if (kept.size != all.size) save(kept)
        return kept
    }

    @Synchronized
    fun save(records: List<ChatRecord>) {
        val kept = keep().kept(records, now())
        if (kept.isEmpty()) store.clear() else store.save(kept)
    }

    @Synchronized
    fun clear() = store.clear()
}

/** The chat as JSON in [file], in Ferb's no-backup folder; written whole to a temporary file, then moved into place. */
class FileChatStore(private val file: File) : ChatStore {
    @Synchronized
    override fun load(): List<ChatRecord> {
        if (!file.exists()) return emptyList()
        val a = try {
            JSONArray(file.readText())
        } catch (e: Exception) {
            log("chat.json unreadable: ${e.javaClass.simpleName}")
            return emptyList()
        }
        return (0 until a.length()).mapNotNull { i ->
            try {
                record(a.getJSONObject(i))
            } catch (e: Exception) {
                log("a chat entry unreadable: ${e.javaClass.simpleName}")
                null
            }
        }
    }

    @Synchronized
    override fun save(records: List<ChatRecord>) {
        val a = JSONArray()
        records.forEach { a.put(json(it)) }
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(a.toString())
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    @Synchronized
    override fun clear() {
        file.delete()
        File(file.path + ".tmp").delete()
    }

    private fun JSONObject.opt(key: String, value: String?) = apply { if (value != null) put(key, value) }
    private fun JSONObject.text(key: String): String? = if (has(key) && !isNull(key)) getString(key) else null

    private fun json(r: ChatRecord) = JSONObject().put("at", r.at).put("request", r.request).opt("heard", r.heard).opt("understood", r.understood)
        .opt("head", r.head?.name).opt("offTool", r.offTool)
        .put("reply", JSONArray().apply {
            r.reply.forEach { l ->
                put(JSONObject().put("text", l.text).opt("tool", l.tool).put("kind", l.kind.name).put("items", JSONArray().apply {
                    l.items.forEach { put(JSONObject().put("lead", it.lead).put("text", it.text).opt("detail", it.detail)) }
                }))
            }
        })

    private fun record(o: JSONObject): ChatRecord {
        val reply = o.getJSONArray("reply")
        return ChatRecord(
            at = o.getLong("at"), request = o.getString("request"), heard = o.text("heard"), understood = o.text("understood"),
            head = o.text("head")?.let(Head::valueOf), offTool = o.text("offTool"),
            reply = (0 until reply.length()).map { i ->
                val l = reply.getJSONObject(i)
                val items = l.optJSONArray("items") ?: JSONArray()
                RecordLine(l.getString("text"), l.text("tool"), RecordLine.Kind.valueOf(l.getString("kind")),
                    (0 until items.length()).map { j -> items.getJSONObject(j).let { RecordItem(it.getString("lead"), it.getString("text"), it.text("detail")) } })
            },
        )
    }

    private fun log(text: String) = runCatching { Log.w("Ferb", text) }
}

/** Settings → Chat history: how long the chat is kept, saved at once. */
class ChatKeep(context: android.content.Context) {
    private val prefs = context.getSharedPreferences("chat", android.content.Context.MODE_PRIVATE)
    private val _keep = kotlinx.coroutines.flow.MutableStateFlow(Keep.of(prefs.getString("keep", null)))
    val keep: kotlinx.coroutines.flow.StateFlow<Keep> = _keep

    fun set(keep: Keep) {
        prefs.edit().putString("keep", keep.key).apply()
        _keep.value = keep
    }
}
