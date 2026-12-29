package dev.abhay.assistant.tools

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ToolRouterTest {
    private val enabled = Tools.all
    private val configs = ToolSettings.defaults()

    private fun route(request: String) = ToolRouter.route(request, enabled, configs).map { it.name }

    @Test
    fun aRequestGetsTheToolsItMentions() {
        assertThat(route("Wake me up at 6:45")).containsExactly("set_alarm")
        assertThat(route("lights on")).containsExactly("set_flashlight")
        assertThat(route("open wifi settings")).containsExactly("open_app", "open_settings").inOrder()
    }

    @Test
    fun remindIsntATimerUnlessATimerIsSaid() {
        assertThat(route("remind me in 25 minutes to water the plants")).doesNotContain("set_timer")
        assertThat(route("can you give me a reminder in an hour")).doesNotContain("set_timer")
        assertThat(route("start a 5 minute timer to remind me about the tea")).contains("set_timer")
        assertThat(route("countdown 2 minutes and remind me")).contains("set_timer")
        assertThat(route("25 minute timer")).containsExactly("set_timer")
        // Whatever keywords the user gives timers.
        val mine = configs + ("set_timer" to configs.getValue("set_timer").copy(keywords = listOf("minute")))
        assertThat(ToolRouter.route("remind me in 25 minutes", enabled, mine).map { it.name }).doesNotContain("set_timer")
        val saved = ToolConfig.fromJson("""{"keywords": ["minute"]}""", SetTimer)
        assertThat(saved.mentionedIn("remind me in 25 minutes")).isFalse()
        assertThat(saved.mentionedIn("25 minutes please")).isTrue()
    }

    @Test
    fun aRequestMentioningNoToolGetsNone() {
        assertThat(route("what's the capital of France")).isEmpty()
        // "tell" goes to Messages since 2026-10-12 ("tell rohit I'm late"); Needle 3 calls nothing for a joke.
        assertThat(route("tell me a joke")).containsExactly("send_text")
    }

    @Test
    fun hinglishTellGoesToMessagesOnlyAfterAPerson() {
        assertThat(route("papa ko bolo khana ready hai")).containsExactly("send_text")
        assertThat(route("Rahul ko bol do meeting 5 baje hai")).contains("send_text") // and the calendar, for "meeting"
        assertThat(route("mummy ko bata do ki main late hoon")).containsExactly("send_text")
        assertThat(route("didi ko batao main pahunch gayi")).containsExactly("send_text")
        // Not telling anyone: no tool, or the tool meant.
        assertThat(route("kuch bolo")).isEmpty()
        assertThat(route("batao kya hua")).isEmpty()
        assertThat(route("mujhe batao time kya hai")).doesNotContain("send_text")
        assertThat(route("india gate ka rasta batao")).isEmpty()
        assertThat(route("kisi ko mat batana")).isEmpty()
        assertThat(route("usko mat batao")).isEmpty()
    }

    @Test
    fun onlyToolsTurnedOnAreRouted() {
        assertThat(ToolRouter.route("set an alarm and show my alarms", listOf(SetAlarm), configs).map { it.name }).containsExactly("set_alarm")
    }

    @Test
    fun theUsersKeywordsReplaceTheDefaults() {
        val lamp = configs + ("set_flashlight" to configs.getValue("set_flashlight").copy(keywords = listOf("lamp", "night light")))
        assertThat(ToolRouter.route("lamp on", enabled, lamp).map { it.name }).containsExactly("set_flashlight")
        assertThat(ToolRouter.route("torch on", enabled, lamp)).isEmpty()
    }

    @Test
    fun aToolThatsOffIsOfferedWhenTheRequestMentionsIt() {
        // The defaults: the tools that need setup are off, Calls among them.
        assertThat(ToolRouter.off("call mom", configs).map { it.name }).containsExactly("make_call")
        // Nothing to offer for a tool that's on, or for a request no tool's words match.
        assertThat(ToolRouter.off("turn on the flashlight", configs)).isEmpty()
        assertThat(ToolRouter.off("what's the capital of France", configs)).isEmpty()
        // Once turned on, it's no longer offered.
        val on = configs + ("make_call" to configs.getValue("make_call").copy(enabled = true))
        assertThat(ToolRouter.off("call mom", on)).isEmpty()
    }

    @Test
    fun aChangeSaidWithASplitVerbOrAnIdiomGoesToTheChangeToolsNotToAddingOne() {
        // Setting a new alarm or starting a timer, unasked, when a change was meant is the worst
        // outcome (2026-12-04): "turn my 7:30 alarm off" ran set_alarm at 0.64 on the second fresh set.
        for (request in listOf("turn my 7:30 alarm off", "switch the 6:15 alarm off", "get rid of my 6 am alarm", "move my 7 am alarm up to 6:40", "move the 7 am alarm back to 7:30")) {
            assertThat(route(request)).contains("change_alarm")
            assertThat(route(request)).doesNotContain("set_alarm")
        }
        for (request in listOf("bring the standup forward by 15 minutes", "move the meeting up to 3", "move the dinner back to 9", "call the lunch with Rahul off", "get rid of the 4 pm meeting")) {
            assertThat(route(request)).contains("change_event")
            assertThat(route(request)).containsNoneOf("set_timer", "make_call", "add_event")
        }
        // Adding stays adding; a light or the music turned off isn't an alarm.
        assertThat(route("set an alarm for 6:10")).contains("set_alarm")
        assertThat(route("set an alarm for 6:10")).doesNotContain("change_alarm")
        assertThat(route("timer for 15 minutes")).containsExactly("set_timer")
        assertThat(route("turn the torch off")).doesNotContain("change_alarm")
    }

    @Test
    fun otherWaysToCancelOrMoveGoToTheChangeToolsNotToAddingOne() {
        // 0.3-beta.2: "scrap my 7 am alarm" and "kill the 6:30 alarm" ran set_alarm (0.23, 0.67),
        // setting a new alarm, as these verbs ruled change_alarm out.
        for (request in listOf("scrap my 7 am alarm", "kill the 6:30 alarm", "trash the 5 am alarm", "bump the 7 am alarm to 7:15",
                "stop the 8 am alarm", "push the 7 am alarm to 7:20", "put the 6 am alarm back to 6:30", "drop the 5:15 alarm")) {
            assertThat(route(request)).contains("change_alarm")
            assertThat(route(request)).doesNotContain("set_alarm")
        }
        for (request in listOf("push the review to noon", "reschedule the dentist to Friday", "scrap the 3 pm meeting",
                "kill the standup tomorrow", "put off the meeting with the bank", "rearrange the call with Rahul for Monday")) {
            assertThat(route(request)).contains("change_event")
            assertThat(route(request)).containsNoneOf("add_event", "make_call")
        }
        // Calling, adding and the music stay theirs.
        assertThat(route("drop mum a call")).contains("make_call")
        assertThat(route("put the dentist on my calendar for Friday")).contains("add_event")
        assertThat(route("kill the music")).doesNotContain("change_alarm")
    }
}
