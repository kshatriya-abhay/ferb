package dev.abhay.assistant.request

import dev.abhay.assistant.tools.SaidNumbers
import com.google.common.truth.Truth.assertThat
import dev.abhay.assistant.engine.Decision
import dev.abhay.assistant.engine.NeedleReply
import dev.abhay.assistant.engine.ToolCall
import dev.abhay.assistant.link.FerbLink
import dev.abhay.assistant.link.JevReply
import dev.abhay.assistant.link.LinkCalls
import dev.abhay.assistant.link.LinkStatus
import dev.abhay.assistant.link.RewriteReply
import dev.abhay.assistant.pipeline.AudioStep
import dev.abhay.assistant.pipeline.Fallback
import dev.abhay.assistant.pipeline.Pipeline
import dev.abhay.assistant.pipeline.RewriteStep
import dev.abhay.assistant.pipeline.ToolStep
import dev.abhay.assistant.tools.Flashlight
import dev.abhay.assistant.tools.SetAlarm
import dev.abhay.assistant.tools.Tool
import dev.abhay.assistant.tools.ToolConfig
import dev.abhay.assistant.voice.ContentRewrite
import dev.abhay.assistant.voice.GeminiRewrite
import dev.abhay.assistant.voice.Rewritten
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test

/** [AnswerFlow]: the rewrite, the tool selection and Needle 3, each step's fallback, and the path it records. */
class AnswerFlowTest {
    private val enabled = listOf(SetAlarm, Flashlight)
    private val configs = enabled.associate { it.name to ToolConfig.defaults(it) }

    private fun reply(confidence: Double?, vararg calls: ToolCall) = NeedleReply(
        calls = calls.toList(), suppressed = emptyList(), reasoning = "", confidence = confidence, prefillTps = 0.0, decodeTps = 0.0, error = null,
    )

    private val alarm = ToolCall(SetAlarm.name, mapOf("time" to "7:15"))
    private fun jev(choice: String, p: Double) = JevReply(choice, mapOf(choice to p))

    /** Ferb Link, scripted: its status, the computer's rewrite, Jev's picks, and what was asked. */
    private inner class FakeLink(
        var status: LinkStatus = LinkStatus.Ready(model = "gemma-4-e2b", jev = true),
        val rewrite: RewriteReply = RewriteReply(listOf("Set an alarm for 7:15 am"), raw = "Set an alarm for 7:15 am", instructed = true, ms = 41),
        val picks: Map<String, JevReply> = emptyMap(),
        /** The reply to a rewrite with the JSON schema (H2); [rewrite] answers the line prompt. */
        val typed: RewriteReply? = null,
    ) : LinkCalls {
        val asked = mutableListOf<String>()
        /** The timeout each rewrite was given, in order. */
        val rewriteTimeouts = mutableListOf<Int>()
        override fun status() = status
        override suspend fun rewrite(request: String, instructions: String, maxTokens: Int, timeoutMs: Int, jsonSchema: String?): RewriteReply {
            asked += if (jsonSchema == null) "rewrite: $request" else "rewrite (schema): $request"
            rewriteTimeouts += timeoutMs
            // Without a schema, A as one line; with one, H2.
            if (jsonSchema == null) {
                assertThat(instructions).isEqualTo(ContentRewrite.PROMPT_A)
                assertThat(maxTokens).isEqualTo(ContentRewrite.MAX_TOKENS_A)
            } else {
                assertThat(jsonSchema).isEqualTo(ContentRewrite.SCHEMA)
                assertThat(instructions).isEqualTo(ContentRewrite.PROMPT)
                assertThat(maxTokens).isEqualTo(ContentRewrite.MAX_TOKENS)
                return typed ?: error("no typed reply scripted")
            }
            return rewrite
        }
        override suspend fun decide(request: String, toolsJson: String, timeoutMs: Int): JevReply {
            asked += "decide: $request"
            return picks[request] ?: JevReply.failed("timed out", "Jev took longer than 6 s")
        }
    }

    private val needleAsked = mutableListOf<Pair<String, List<String>>>()
    private fun needle(answer: NeedleReply = reply(0.81, alarm)): suspend (String, List<Tool>) -> NeedleReply = { request, tools ->
        needleAsked += request to tools.map { it.name }
        answer
    }

    /** Gemini Nano's rewrite, scripted: [command] (null for NONE), or [fails]. */
    private fun geminiSays(command: String?, fails: Boolean = false): suspend (String) -> Rewritten = { said ->
        if (fails) error("BUSY") else Rewritten(said, command)
    }

    private fun answer(
        said: String,
        pipeline: Pipeline = Pipeline(AudioStep.Whistle, RewriteStep.Off, ToolStep.Off),
        link: FakeLink = FakeLink(),
        gemini: suspend (String) -> Rewritten = geminiSays("Set an alarm for 7:15 am"),
        heardBy: List<Step>? = null,
        geminiUsable: Boolean = true,
    ) = runBlocking { AnswerFlow(link, needle(), gemini, now = { NOW }, content = dev.abhay.assistant.tools.ContentMapTest.icu()).answer(said, enabled, configs, pipeline, heardBy, geminiUsable, linkStatus = link.status) }

    private fun Answer.chain() = Step.chain(path)

    /** The clock the answers are worked out at: Thursday 8 October 2026, 10:00 (an alarm at 7:15 rings tomorrow). */
    private val NOW = java.time.ZonedDateTime.of(2026, 10, 8, 10, 0, 0, 0, java.time.ZoneId.of("Asia/Kolkata"))
    private fun steps(rewrite: RewriteStep = RewriteStep.Off, tools: ToolStep = ToolStep.Off) = Pipeline(AudioStep.Whistle, rewrite, tools)

    @Test
    fun eachTextIsRoutedOnceAndEachTimedCallGatedOnce() {
        val routedTexts = mutableListOf<String>()
        val gatedTools = mutableListOf<String>()
        fun flow() = AnswerFlow(FakeLink(), needle(), geminiSays("Set an alarm for 7:15 am"), now = { NOW }, content = dev.abhay.assistant.tools.ContentMapTest.icu(),
            route = { text, tools, configs -> routedTexts += text; dev.abhay.assistant.tools.ToolRouter.route(text, tools, configs) },
            gate = { tool, args, said, command, now, kept -> gatedTools += tool; dev.abhay.assistant.tools.DateGate.apply(tool, args, said, command, now, kept) })
        // Typed, no rewrite: one text, routed once; one alarm, gated once.
        val typed = runBlocking { flow().answer("wake me up at 7:15", enabled, configs, steps(), linkStatus = LinkStatus.NotInstalled) }
        assertThat(typed.chain()).isEqualTo("Typed → Needle 3 (0.81) → Dates: Ferb (Fri 9 Oct, 7:15)")
        assertThat(routedTexts).containsExactly("wake me up at 7:15")
        assertThat(gatedTools).containsExactly(SetAlarm.name)
        // Rewritten: the command and the words as said, each routed once; the alarm still gated once.
        routedTexts.clear(); gatedTools.clear()
        runBlocking { flow().answer("wake me up at 7:15", enabled, configs, steps(RewriteStep.Gemini), linkStatus = LinkStatus.NotInstalled) }
        assertThat(routedTexts).containsExactly("Set an alarm for 7:15 am", "wake me up at 7:15").inOrder()
        assertThat(gatedTools).containsExactly(SetAlarm.name)
    }

    @Test
    fun aQuoteThatHoldsTheOnlyWordNamingAToolIsRoutedByTheWordsAsSaid() {
        // Smoke check, 2026-11-15: the rewrite quoted "Meeting …", so the masked command named no tool;
        // Needle 3 with every tool held back an alarm, and Ferb said it couldn't. The words as said name the calendar.
        val on = listOf(SetAlarm, Flashlight, dev.abhay.assistant.tools.AddEvent)
        val cfg = on.associate { it.name to ToolConfig.defaults(it) }
        val said = "Add a meeting with the design team on Tuesday from 3 to 4 pm"
        runBlocking {
            AnswerFlow(FakeLink(), needle(reply(null)), geminiSays("Add \"Meeting with the design team\" Tuesday from 3 to 4 pm."), now = { NOW },
                content = dev.abhay.assistant.tools.ContentMapTest.icu()).answer(said, on, cfg, steps(RewriteStep.Gemini), linkStatus = LinkStatus.NotInstalled)
        }
        assertThat(needleAsked.single().second).containsExactly(dev.abhay.assistant.tools.AddEvent.name)
        // A masked command that names a tool keeps its own routing: the quote's words don't add one.
        needleAsked.clear()
        runBlocking {
            AnswerFlow(FakeLink(), needle(reply(null)), geminiSays("Set an alarm for 3 pm \"meeting\""), now = { NOW },
                content = dev.abhay.assistant.tools.ContentMapTest.icu()).answer("alarm at 3 pm for the meeting", on, cfg, steps(RewriteStep.Gemini), linkStatus = LinkStatus.NotInstalled)
        }
        assertThat(needleAsked.single().second).containsExactly(SetAlarm.name)
    }

    @Test
    fun aRefusalSaysWhichStepRefusedInNoUsersWords() {
        val held = reply(0.09).copy(suppressed = listOf(ToolCall(SetAlarm.name, mapOf("time" to "4:00 PM"))))
        val got = runBlocking {
            AnswerFlow(FakeLink(), needle(held), geminiSays(null), now = { NOW }, content = dev.abhay.assistant.tools.ContentMapTest.icu())
                .answer("turn the lights on at 4", enabled, configs, steps(), linkStatus = LinkStatus.NotInstalled)
        }
        assertThat(got.verdict.decision).isEqualTo(Decision.Refuse)
        assertThat(got.refused).isEqualTo("Needle 3: no call (given set_flashlight; held back set_alarm)")
        val none = answer("thanks", pipeline = steps(RewriteStep.Gemini), gemini = geminiSays(null))
        assertThat(none.refused).isEqualTo("rewrite: nothing for the phone to do")
        assertThat(answer("wake me up at 7:15").refused).isNull()
    }

    @Test
    fun aRewriteWaitsForAComputerThatIsWaking() {
        // Asleep: the computer's model has to load first (about 30 s cold), so the rewrite waits as long as a waking transcription.
        val asleep = FakeLink(status = LinkStatus.Ready(model = "gemma-4-e2b", asleep = true))
        answer("wake me up at 7:15", pipeline = steps(RewriteStep.Link), link = asleep)
        val asleepSchema = FakeLink(status = LinkStatus.Ready(model = "gemma-4-e2b", asleep = true, jsonSchema = true),
            typed = RewriteReply(emptyList(), output = org.json.JSONObject("""{"command":"Set an alarm for 7:15 am","content":""}"""), instructed = true, schema = true))
        answer("wake me up at 7:15", pipeline = steps(RewriteStep.Link), link = asleepSchema)
        assertThat(asleep.rewriteTimeouts + asleepSchema.rewriteTimeouts).containsExactly(FerbLink.WAKING_TIMEOUT_MS, FerbLink.WAKING_TIMEOUT_MS)
        // Awake: the usual 10 s.
        val awake = FakeLink()
        answer("wake me up at 7:15", pipeline = steps(RewriteStep.Link), link = awake)
        assertThat(awake.rewriteTimeouts).containsExactly(FerbLink.REWRITE_TIMEOUT_MS)
    }

    @Test
    fun withEveryStepOffNeedle3AnswersTheWordsAsTheyAre() {
        val got = answer("wake me up at 7:15")
        assertThat(got.chain()).isEqualTo("Typed → Needle 3 (0.81) → Dates: Ferb (Fri 9 Oct, 7:15)")
        assertThat(got.verdict.decision).isEqualTo(Decision.Run)
        assertThat(got.command).isNull()
        assertThat(needleAsked.single().first).isEqualTo("wake me up at 7:15")
    }

    @Test
    fun aSpokenRequestStartsWithWhatHeardIt() {
        val got = answer("wake me up at 7:15", heardBy = listOf(Step("Voice: Gemini Nano")), pipeline = steps(RewriteStep.Gemini))
        assertThat(got.chain()).isEqualTo("Voice: Gemini Nano → Rewrite: Gemini Nano → Needle 3 (0.81) → Dates: Ferb (Fri 9 Oct, 7:15)")
    }

    @Test
    fun geminiNanosCommandIsWhatNeedle3Gets() {
        val got = answer("subah sava saat baje utha dena", pipeline = steps(RewriteStep.Gemini))
        assertThat(got.chain()).isEqualTo("Typed → Rewrite: Gemini Nano → Needle 3 (0.81) → Dates: Ferb (Fri 9 Oct, 7:15)")
        assertThat(got.command).isEqualTo("Set an alarm for 7:15 am")
        assertThat(needleAsked.single().first).isEqualTo("Set an alarm for 7:15 am")
        // Unchanged by the rewrite: no "Understood as".
        assertThat(answer("Set an alarm for 7:15 am", pipeline = steps(RewriteStep.Gemini)).command).isNull()
    }

    @Test
    fun aNumberTheRewriteMadeUpAsksFirst() {
        // Said in Hindi, the rewrite's 7:15 is the request's: it runs.
        assertThat(answer("subah sava saat baje utha dena", pipeline = steps(RewriteStep.Gemini)).verdict.decision).isEqualTo(Decision.Run)
        // No time said: the rewrite's 7:15 is made up, so the alarm asks first.
        val early = answer("wake me up early tomorrow", pipeline = steps(RewriteStep.Gemini))
        assertThat(early.verdict.decision).isEqualTo(Decision.Confirm)
        assertThat(early.verdict.ungrounded).isTrue()
        assertThat(SaidNumbers.invents("Set an alarm for 5:30", "saade paanch baje ka alarm")).isFalse()
        assertThat(SaidNumbers.invents("Set a timer for 1 hour 30 minutes", "dedh ghante ka timer")).isFalse()
        assertThat(SaidNumbers.invents("Set a timer for 10 minutes", "das minute ka timer")).isFalse()
        assertThat(SaidNumbers.invents("Remind me at 9 to call mum", "remind me to call mum")).isTrue()
        assertThat(SaidNumbers.invents("Set a timer for an hour", "ek ghante ka timer")).isFalse()
        assertThat(SaidNumbers.invents("Set a timer for an hour", "timer lagao")).isTrue()
    }

    @Test
    fun noneAsksNeedle3Nothing() {
        val got = answer("what's the capital of Peru", pipeline = steps(RewriteStep.Gemini), gemini = geminiSays(null))
        assertThat(got.nothingAsked).isTrue()
        assertThat(got.shown.calls).isEmpty()
        assertThat(got.chain()).isEqualTo("Typed → Rewrite: Gemini Nano → Nothing for the phone to do")
        assertThat(needleAsked).isEmpty()
    }

    @Test
    fun aRewriteWithAPlaceholderGoesOnWithTheWordsAsTheyAre() {
        // The voice bench (2026-10-29): R wrote "[contact]" for a name it didn't have. A blank isn't
        // a command: the request goes on with the words as said, and the details say why.
        val got = answer("wake me up at 7:15", pipeline = steps(RewriteStep.Gemini),
            gemini = { said -> dev.abhay.assistant.voice.GeminiRewrite.parse(said, "Text [contact] that I'm awake at 7:15") })
        assertThat(got.chain()).isEqualTo("Typed → Rewrite: off (Gemini Nano failed) → Needle 3 (0.81) → Dates: Ferb (Fri 9 Oct, 7:15)")
        assertThat(got.fallbacks).containsExactly(Fallback("Rewrite", "your words as they are", "Gemini Nano: it left a blank, [contact]"))
        assertThat(needleAsked.single().first).isEqualTo("wake me up at 7:15")
        // The rewrite's other parsers read it the same way; brackets in the words as said are the user's own.
        assertThrows(IllegalArgumentException::class.java) { dev.abhay.assistant.voice.ContentRewrite.parseLine("call him", "Call <name>") }
        assertThrows(IllegalArgumentException::class.java) { dev.abhay.assistant.voice.ContentRewrite.merged("text him", dev.abhay.assistant.voice.ContentRewrite.Typed("Text {name}", "hi")) }
        assertThat(dev.abhay.assistant.voice.GeminiRewrite.parse("note: [x] buy milk", "Make a note: \"[x] buy milk\"").command).contains("[x]")
    }

    @Test
    fun aFailedGeminiNanoRewriteGoesOnWithTheWordsAsTheyAre() {
        val got = answer("wake me up at 7:15", pipeline = steps(RewriteStep.Gemini), gemini = geminiSays(null, fails = true))
        assertThat(got.chain()).isEqualTo("Typed → Rewrite: off (Gemini Nano failed) → Needle 3 (0.81) → Dates: Ferb (Fri 9 Oct, 7:15)")
        assertThat(got.fallbacks).containsExactly(Fallback("Rewrite", "your words as they are", "Gemini Nano: BUSY"))
        assertThat(needleAsked.single().first).isEqualTo("wake me up at 7:15")
    }

    @Test
    fun ferbLinksRewriteUsesFerbsPromptAndRules() {
        val link = FakeLink()
        val got = answer("kal subah sava saat baje", pipeline = steps(RewriteStep.Link), link = link)
        // This Ferb Link takes no JSON schema: A, one line.
        assertThat(got.chain()).isEqualTo("Typed → Rewrite: Ferb Link (one line, 41 ms) → Needle 3 (0.81) → Dates: Ferb (Fri 9 Oct, 7:15)")
        assertThat(link.asked).containsExactly("rewrite: kal subah sava saat baje")
        assertThat(got.fallbacks).isEmpty()
        // NONE from the computer, read by Ferb's own rules.
        val none = answer("the alarm woke the baby", pipeline = steps(RewriteStep.Link), link = FakeLink(rewrite = RewriteReply(emptyList(), raw = "NONE", instructed = true)))
        assertThat(none.nothingAsked).isTrue()
    }

    @Test
    fun aFerbLinkThatTakesASchemaGetsH2AndOneThatIgnoresItTheLine() {
        val json = LinkStatus.Ready(model = "gemma-4-e2b", jsonSchema = true)
        val output = org.json.JSONObject("""{"command": "Set an alarm for 7:15 am tomorrow", "content": ""}""")
        val typed = FakeLink(status = json, typed = RewriteReply(emptyList(), raw = output.toString(), instructed = true, ms = 52, schema = true, output = output))
        val got = answer("kal subah sava saat baje", pipeline = steps(RewriteStep.Link), link = typed)
        assertThat(got.chain()).isEqualTo("Typed → Rewrite: Ferb Link (52 ms) → Needle 3 (0.81) → Dates: Ferb (Fri 9 Oct, 7:15)")
        assertThat(got.command).isEqualTo("Set an alarm for 7:15 am tomorrow")
        assertThat(typed.asked).containsExactly("rewrite (schema): kal subah sava saat baje")
        // A reply without schema true didn't use it (an older Ferb Link): the line prompt, then.
        val ignored = FakeLink(status = json, typed = RewriteReply(listOf("```json"), raw = "```json\n{}\n```", instructed = true))
        val line = answer("kal subah sava saat baje", pipeline = steps(RewriteStep.Link), link = ignored)
        assertThat(ignored.asked).containsExactly("rewrite (schema): kal subah sava saat baje", "rewrite: kal subah sava saat baje").inOrder()
        assertThat(line.chain()).startsWith("Typed → Rewrite: Ferb Link (one line, 41 ms)")
        assertThat(line.fallbacks).isEmpty()
        // The computer's server can't use the schema: the line prompt too.
        val unsupported = FakeLink(status = json, typed = RewriteReply(emptyList(), error = RewriteReply.SCHEMA_NOT_SUPPORTED, errorKind = "bad_request", instructed = true, schema = true))
        answer("kal subah sava saat baje", pipeline = steps(RewriteStep.Link), link = unsupported)
        assertThat(unsupported.asked).hasSize(2)
        // Cut off with the schema: a failure, Gemini Nano instead.
        val cut = FakeLink(status = json, typed = RewriteReply(emptyList(), error = "answer cut off", errorKind = "bad_reply", instructed = true, schema = true, truncated = true))
        val viaGemini = answer("kal subah sava saat baje", pipeline = steps(RewriteStep.Link), link = cut)
        assertThat(viaGemini.fallbacks.single().line).isEqualTo("Rewrite: Gemini Nano instead (Ferb Link: answer cut off)")
        assertThat(cut.asked).hasSize(1)
        // NONE, typed.
        val noneOut = org.json.JSONObject("""{"command": "NONE", "content": ""}""")
        val none = answer("the alarm woke the baby", pipeline = steps(RewriteStep.Link),
            link = FakeLink(status = json, typed = RewriteReply(emptyList(), raw = noneOut.toString(), instructed = true, schema = true, output = noneOut)))
        assertThat(none.nothingAsked).isTrue()
    }

    @Test
    fun aFailedFerbLinkRewriteFallsBackToGeminiNanoOrTheWords() {
        // An older Ferb Link (its own prompt, no echo): Gemini Nano instead.
        val old = FakeLink(rewrite = RewriteReply(listOf("Turn on the flashlight", "Turn the volume up")))
        val viaGemini = answer("torch on karo", pipeline = steps(RewriteStep.Link), link = old)
        // (Gemini Nano, scripted, wrote an alarm for the torch: the words as said name the flashlight, so Ferb asks.)
        assertThat(viaGemini.chain()).isEqualTo("Typed → Rewrite: Gemini Nano instead → Needle 3 (0.81) → Dates: Ferb (asks: your words don't say when; the rewrite says Fri 9 Oct, 7:15) → Asks first (what you said names another action)")
        assertThat(viaGemini.fallbacks.single().line).isEqualTo("Rewrite: Gemini Nano instead (Ferb Link: too old, update it)")
        // The computer away, and Gemini Nano not set up: the words as they are.
        val away = answer("torch on karo", pipeline = steps(RewriteStep.Link), link = FakeLink(status = LinkStatus.NotSetUp), geminiUsable = false)
        assertThat(away.chain()).isEqualTo("Typed → Rewrite: off (Ferb Link: not set up) → Needle 3 (0.81) → Dates: Ferb (asks: When should the alarm ring?)")
        assertThat(away.fallbacks.single()).isEqualTo(Fallback("Rewrite", "your words as they are", "Ferb Link: not set up"))
        // Timed out.
        val slow = answer("torch on karo", pipeline = steps(RewriteStep.Link), link = FakeLink(rewrite = RewriteReply.failed("timed out", "10 s")), geminiUsable = false)
        assertThat(slow.fallbacks.single().why).isEqualTo("Ferb Link: timed out")
        // Cut off at max_tokens: failed, so its half-written raw is never the command.
        val cut = RewriteReply(emptyList(), error = "answer cut off", raw = "Send a message to bhaiya: I", instructed = true)
        val words = answer("bhaiya ko message karo ki main late hoon", pipeline = steps(RewriteStep.Link), link = FakeLink(rewrite = cut), geminiUsable = false)
        assertThat(words.command).isNull()
        assertThat(needleAsked.last().first).isEqualTo("bhaiya ko message karo ki main late hoon")
        assertThat(words.fallbacks.single().why).isEqualTo("Ferb Link: answer cut off")
    }

    @Test
    fun jevNarrowsNeedle3sToolsToItsPick() {
        val link = FakeLink(picks = mapOf("Set an alarm for 7:15 am" to jev(SetAlarm.name, 0.93)))
        val got = answer("subah sava saat baje", pipeline = steps(RewriteStep.Gemini, ToolStep.Link), link = link)
        assertThat(got.chain()).isEqualTo("Typed → Rewrite: Gemini Nano → Tool selection: Jev (Alarms, 0.93) → Needle 3 (0.81) → Dates: Ferb (Fri 9 Oct, 7:15)")
        // Jev gets the command, not the Hinglish.
        assertThat(link.asked).containsExactly("decide: Set an alarm for 7:15 am")
        assertThat(needleAsked.single().second).containsExactly(SetAlarm.name)
        assertThat(got.checked).containsExactly(SetAlarm.name)
    }

    @Test
    fun jevsNoToolAsksNeedle3Nothing() {
        val link = FakeLink(picks = mapOf("tell me a joke" to jev(JevReply.NONE, 0.9)))
        val got = answer("tell me a joke", pipeline = steps(tools = ToolStep.Link), link = link)
        assertThat(got.shown.calls).isEmpty()
        assertThat(needleAsked).isEmpty()
        assertThat(got.chain()).isEqualTo("Typed → Tool selection: Jev (no tool, 0.90)")
    }

    @Test
    fun withoutJevNeedle3PicksFromTheRoutedTools() {
        // Jev off in Ferb Link.
        val off = answer("wake me up at 7:15", pipeline = steps(tools = ToolStep.Link), link = FakeLink(status = LinkStatus.Ready(jev = false)))
        assertThat(off.chain()).isEqualTo("Typed → Tool selection: off (Jev off) → Needle 3 (0.81) → Dates: Ferb (Fri 9 Oct, 7:15)")
        assertThat(off.fallbacks.single()).isEqualTo(Fallback("Tool selection", "Needle 3 alone", "Jev is off in Ferb Link"))
        // Jev timed out.
        val slow = answer("wake me up at 7:15", pipeline = steps(tools = ToolStep.Link))
        assertThat(slow.fallbacks.single().step).isEqualTo("Tool selection")
        assertThat(slow.chain()).startsWith("Typed → Tool selection: off (")
        // The computer away.
        val away = answer("wake me up at 7:15", pipeline = steps(tools = ToolStep.Link), link = FakeLink(status = LinkStatus.NotInstalled))
        assertThat(away.fallbacks.single().why).isEqualTo("Ferb Link: not installed")
    }
}
