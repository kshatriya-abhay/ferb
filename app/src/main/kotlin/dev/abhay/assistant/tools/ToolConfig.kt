package dev.abhay.assistant.tools

import dev.abhay.assistant.engine.Decision
import dev.abhay.assistant.engine.NeedleReply
import org.json.JSONArray
import org.json.JSONObject

/**
 * How one tool is set up: whether it's on, whether its calls always ask first, the confidence from
 * which they run without asking, and the [keywords] that send a request to it ([Tool.keywords]
 * until the user changes them). Which app does its work is the provider's (Settings → Providers).
 */
data class ToolConfig(
    val enabled: Boolean,
    val alwaysConfirm: Boolean,
    val runFrom: Double,
    val keywords: List<String> = emptyList(),
    /** [Tool.ruledOutBy]: not saved, always the tool's. */
    val ruledOutBy: String? = null,
) {
    /** [keywords] as a matcher, less [ruledOutBy]; null if there are none, so no request mentions the tool. */
    val cues: Regex? by lazy { Keywords.regex(keywords, ruledOutBy) }

    /** Whether [request] contains one of the [keywords]. */
    fun mentionedIn(request: String): Boolean = cues?.containsMatchIn(request) == true


    /**
     * Only what differs from [tool]'s defaults (on or off, always asking, the bar, keywords), so a later change of a default reaches every value the user left alone (review P2-87).
     */
    fun toJson(tool: Tool): String {
        val defaults = defaults(tool)
        return JSONObject()
            .put("v", VERSION)
            .apply { if (enabled != defaults.enabled) put("enabled", enabled) }
            .apply { if (alwaysConfirm != defaults.alwaysConfirm) put("always_confirm", alwaysConfirm) }
            .apply { if (runFrom != tool.defaultRunFrom) put("run_from", runFrom) }
            .apply { if (keywords != tool.keywords) put("keywords", JSONArray(keywords)) }
            .toString()
    }

    companion object {
        fun defaults(tool: Tool) = ToolConfig(
            enabled = tool.onByDefault,
            alwaysConfirm = tool.confirmByDefault,
            runFrom = tool.defaultRunFrom,
            keywords = tool.keywords,
            ruledOutBy = tool.ruledOutBy,
        )

        /**
         * Reads [json] for [tool]; anything missing or unreadable falls back to the tool's default.
         * Until 0.2.x a save held "options" (which clock, where notes go, which calendar): now the
         * providers' ([dev.abhay.assistant.providers.ProviderSettings] carries them over), unread here.
         */
        fun fromJson(json: String, tool: Tool): ToolConfig {
            val fallback = defaults(tool)
            val o = runCatching { JSONObject(json) }.getOrNull() ?: return fallback
            return ToolConfig(
                enabled = o.optBoolean("enabled", fallback.enabled),
                alwaysConfirm = o.optBoolean("always_confirm", fallback.alwaysConfirm),
                runFrom = o.optDouble("run_from", fallback.runFrom).takeIf { !it.isNaN() && (o.has("v") || it != OLD_DEFAULT) }
                    ?.coerceIn(MIN_RUN_FROM, MAX_RUN_FROM) ?: fallback.runFrom,
                // An empty saved list is the user's choice (no keywords), not a missing one.
                keywords = o.optJSONArray("keywords")?.let { words -> (0 until words.length()).mapNotNull { Keywords.clean(words.optString(it)) }.distinct() }
                    ?: fallback.keywords,
                ruledOutBy = fallback.ruledOutBy,
            )
        }

        /** The slider's range: below 0.1 the engine withholds calls anyway; at 1.0 a tool effectively always asks. */
        const val MIN_RUN_FROM = 0.1
        const val MAX_RUN_FROM = 1.0

        /**
         * Until 2026-10-07 most tools' default, and saves kept every bar: in a save from before
         * then (without [VERSION]), a 0.3 is almost surely one nobody moved, so it means the
         * current default. In a later save it's a choice: the slider stops at 0.30.
         */
        private const val OLD_DEFAULT = 0.3

        /** Written in every save since 2026-11-16, so a bar of 0.3 isn't taken for [OLD_DEFAULT]. */
        private const val VERSION = 2
    }
}

/**
 * [tool]'s config, or its defaults when none is saved: the one answer for a missing config, for the
 * router, the verdict and the view model alike ([ToolSettings] keeps every tool's, so this is rare).
 */
fun Map<String, ToolConfig>.of(tool: Tool): ToolConfig = this[tool.name] ?: ToolConfig.defaults(tool)

/**
 * Whether a reply runs without asking: never if any tool it calls is set to always confirm, isn't
 * mentioned in [request] (its [ToolConfig.keywords]), or has values the request doesn't say
 * ([Tool.grounded]); otherwise when the confidence reaches the highest bar among those tools.
 * [runAt] is that bar.
 */
data class Verdict(
    val decision: Decision,
    val runAt: Double,
    val alwaysConfirm: Boolean,
    val unmentioned: Boolean = false,
    /** A call has a number the request doesn't say ([Tool.grounded]), or the rewrite brought one in. */
    val ungrounded: Boolean = false,
    /** Why the calls ask first whatever the confidence; null when only the bar decides. */
    val asks: AskFirst? = null,
) {
    companion object {
        fun of(reply: NeedleReply, configs: Map<String, ToolConfig>, request: String): Verdict {
            // A call to a tool Ferb doesn't have has no config: it's judged by the default bar, and fails its checks.
            val called = reply.calls.map { call -> Tools.byName(call.name)?.let(configs::of) }
            val runAt = called.maxOfOrNull { it?.runFrom ?: Decision.RUN_AT } ?: Decision.RUN_AT
            val alwaysConfirm = called.any { it?.alwaysConfirm == true }
            val unmentioned = called.any { it?.mentionedIn(request) == false }
            // A time Ferb asks about (the call's [dev.abhay.assistant.engine.ToolCall.time]) asks too.
            val timeAsk = reply.calls.firstNotNullOfOrNull { call -> call.time?.ask }
            val ungrounded = reply.calls.any { call -> Tools.byName(call.name)?.grounded(call.arguments, request) == false }
            val asks = when {
                alwaysConfirm -> AskFirst.AlwaysAsks
                unmentioned -> AskFirst.Unmentioned
                timeAsk != null -> AskFirst.Time(timeAsk)
                ungrounded -> AskFirst.NumbersNotSaid
                else -> null
            }
            val decision = when {
                reply.error != null -> Decision.Refuse
                asks != null && reply.calls.isNotEmpty() -> Decision.Confirm
                else -> Decision.of(reply, runAt)
            }
            return Verdict(decision, runAt, alwaysConfirm, unmentioned, ungrounded, asks)
        }
    }
}

/**
 * Why Ferb asks before running a reply's calls, whatever its confidence: the first reason that
 * holds, as the Details sheet says it (review P2-121: one flag stood for four reasons, and Details
 * told the user they hadn't said numbers they had).
 */
sealed interface AskFirst {
    val why: String
    data object AlwaysAsks : AskFirst { override val why = "this tool always asks" }
    data object Unmentioned : AskFirst { override val why = "the request doesn't name this tool" }
    /** Ferb's own question about the time ([dev.abhay.assistant.tools.FerbTime.ask]): "How long?", "That date has passed". */
    data class Time(val question: String) : AskFirst {
        override val why get() = "the time needs a word from you" + (question.trimEnd('?', '.').takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
    }
    data object NumbersNotSaid : AskFirst { override val why = "you didn't say these numbers" }
    /** One of the request's guards ([dev.abhay.assistant.request.AnswerFlow.Guard]), in its words. */
    data class Guard(override val why: String) : AskFirst
}
