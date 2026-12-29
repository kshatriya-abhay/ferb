# Changelog

## 0.3-beta.2

- Shruti is removed: it heard no better than Gemini Nano or Gemma 4 (through Ferb Link), which both hear English and Hindi. If you picked it, Whistle hears instead, your other choices stay, and its copied model (30 MB) is deleted.
- More ways to cancel or move an alarm or event reach Change alarms and Change events: "scrap my 7 am alarm", "kill the 6:30 alarm", "reschedule the dentist to Friday", "scrap the meeting". They no longer set a new alarm or offer a new event.
- A message or note that names another action is no longer run as that action: "text Priya to open Zomato" sends the text, and asks first if Needle 3 picked opening Zomato.
- Yearly events: "add Maa's birthday on 9 March every year" adds an all-day event that repeats every year (with a time, at that time). Other repeating events still ask first, as before.
- Dates: "12 March at 11" is 11:00 (it was 12:00); a time inside the message or reminder text is no longer taken as the request's ("remind me at 8 tonight that my train leaves at 9:15" is 8 pm); ordinal dates ("the fifth of December", "15th", "15 तारीख") are read.
- Spoken lists: items said with a pause between them ("milk… eggs… bread") are separate items, as Gemini Nano writes no commas.
- "saadhe chaar baje" is 4:30, as "saade" and "साढ़े" were (it was 4:00); "sawa" and "pone" too.
- A rewrite that leaves a blank, such as "[contact]", is no longer used: the request goes on with your words as said, and the details say why.

## 0.3-beta.1

- Shruti, an optional speech model for English and Hindi (and Hinglish) on the phone: Settings → Advanced → Audio processing → Shruti → Get it. Ferb has no internet, so Download opens the 30 MB file in your browser (or copy the link); then pick the file, and Ferb checks it and keeps its own copy, out of backups. It isn't bundled. Once picked, Shruti also hears in Whistle's place: while Gemini Nano downloads, and when your computer can't. If its file goes, Whistle hears instead and the reply says so. Hindi still needs a prompt rewrite (Gemini Nano or Ferb Link): Needle 3 picks the action in English.
- Times and timers in Hindi number words, as Shruti writes them: "छ बजे", "सात बजकर चालीस मिनट", "पच्चीस मिनट का timer".
- "40 सेकंड का टाइमर" now has its length: "से" inside "सेकंड" was read as the word "from".
- The chat is kept between launches, on the phone only: 7 days unless you change it in Settings → Chat history (Don't keep, 1 day, 7 days, 30 days, or until you clear it). Each request shows its time, and each day starts under its date. A reply from an earlier launch is a record: its buttons are gone, and anything it hadn't done shows as not done.
- Nothing of Ferb's goes into a backup or a transfer to a new phone; before, a phone-to-phone transfer could copy Ferb's data.
- TalkBack names the Reminders tab's "New reminder" button; it was an unnamed button before.
- Change events (off at first): "move the dentist to Friday", "cancel the lunch with Priya tomorrow", "kal ki meeting 4 baje kar do". Ferb finds the event, shows it before and after, and moves or deletes it in place, with Undo. Only your own events that don't repeat; ones with guests are deleted in your calendar app, so they're told.
- Change alarms: "cancel the 7 am alarm", "move the 7:15 am alarm to 7:45", with Google Clock. A one-off alarm is turned off (a repeating one skips its next ring); a move turns it off and sets the new time. Ferb can't see your alarms, so it says what it asked the Clock, with Show alarms.
- Change alarms and Change events understand more ways of asking: "turn off my 5 am alarm", "delete the alarm at 6", "postpone dinner with Priya to Saturday", "call off the meeting with the bank". "Push the review back by an hour" no longer starts a timer, and "call off the meeting" no longer offers a call. "Turn my 7:30 alarm off", "switch the 6 am alarm off" and "get rid of my 6 am alarm" no longer set a new alarm without asking; they go to Change alarms.
- "Change the alarm to 6" no longer sets a second alarm without asking, and "move the dentist to Friday" no longer offers a new event.
- Setup asks for the notes folder, on a page of its own: lists (and Markdown notes) are files in it. Not now skips it, and Lists then ask for it. It isn't asked again once a folder is picked.
- "Add milk and eggs to the shopping list" with no Shopping list yet makes one list with both, not "Shopping" and "Shopping 2".
- A quick second tap on a button that opens a screen (the chat's Notes icon, New reminder) no longer closes Ferb; it opened the screen twice.
- Settings → Providers: the app that does the work is chosen once for every tool that uses it: the clock for alarms, timers and the alarm list; your notes app or Markdown notes; the notes folder; the calendar new events go to. Your choices from 0.2 are kept. A tool whose app can't do something says why, in Settings and in the chat ("Simple Alarm Clock can't start timers"). With Markdown notes chosen but no notes folder picked, a note now asks for the folder; before, it opened your notes app instead.
- Easier to use: in Settings → Tools, TalkBack names each tool's switch (it said only "Switch"); a day's events, list items and Chat history's choices are full-size touch targets; setup's Start and Next keep their labels at the largest font; in landscape, the keyboard no longer hides the assistant sheet's text box; a kept reply's list looks the same as when it was new.
- Clearer screens: red text is kept for what stops a tool working; "Needs Obsidian to open its notes" and the Notes tab's "doesn't look like an Obsidian vault" are in the normal colour, as notes are still saved. Every card that asks first says "Not now" (Calendar, Calls, Messages and the alarm-or-reminder card said "Cancel"). "Tap a reply to see what Ferb understood" sits above the text box, not between messages. Settings' rows have their own icons. The chat's "On this phone · offline" stays on one line at the largest font, where it says just "Offline" (or "Computer helps") rather than cutting a word.
- Settings → Choose your preferred model: Advanced is now one of the choices, a radio row under the others, picked when you've set the steps yourself. Its line names the steps in use, such as "Whistle" or "Shruti + Gemini Nano + Jev" (Needle 3 always picks the action, so it isn't named). Tapping it opens Advanced, as the row below did; picking another choice goes back from your own steps.
- Opening Ferb shows your kept chat (or the start screen) at once, with a small "Getting ready…" above the text box while the model loads; before, a large loading shape hid the chat for up to half a minute. The box and the start screen's suggestions wait until Ferb is ready.
- "I can't do that yet." now says what to try: other words, or **What I can do**, which opens Settings → Tools.
- A tool's page, with the tool off, says so under Use this tool ("Off: Ferb won't use it. Turn it on to change when it asks first."), so its greyed settings don't look broken.

## 0.2

The focus of this release is code quality: a file-by-file review of the whole app, following the principles of [pstack](https://github.com/cursor/plugins/tree/main/pstack). What you'll notice:

### Your words and times

- With Gemini Nano, voice waits 2.2 s after its last words, not 2 s, so a pause mid-sentence doesn't send the request early.
- Messages, notes, reminders, events and list items keep your own words, in Hindi too (in Devanagari when it was written that way), instead of the rewrite's English. With Gemini Nano or Gemma 4. Ferb asks first when those words aren't in what you said, when what you said asks for another action, or when the rewrite dropped a time you gave. With Needle + Whistle nothing changes.
- Messages also understands Hinglish "tell" after a name: "papa ko bolo …", "Rahul ko bata do …". If the rewrite turns one into a call, Ferb asks first.
- A time inside the words you want kept is no longer taken as the time to set. In "remind me at 6 to tell Priya the bus comes at 8:40", the reminder is at 6. A text like "I'll be there by 6" no longer makes Ferb ask about the time. With Gemini Nano or Gemma 4.
- Times with the minutes in words: "seven thirty", "ten fifteen", "eight forty five", "six oh five".

### Reminders

- Reminders are never lost: if one entry in the reminders file can't be read, the rest are kept, and the file is saved safely.
- A monthly reminder on the 29th to 31st, or a yearly one on 29 February, keeps its day after a short month instead of moving earlier for good.
- A snoozed reminder shows again even if the phone was off when it was due, and a snoozed daily or weekly one no longer skips its next time.
- A repeating reminder shows once each time, not twice.
- The New reminder form offers Android's settings when notifications are turned off for good.

### Dates, the calendar and timers

- The agenda can look back: "what did I have yesterday" shows yesterday.
- An event with a day and no time is added as an all-day event. Alarms and reminders still default to 9:00.
- A night hour after a day ("kal raat 1") asks which night, naming both days, instead of guessing.
- An event said to repeat ("every Monday") asks first, as Ferb adds it once, and one at the same time as another of the same name no longer goes in without a word.
- Timers read "a quarter of an hour" and "1 hour 30" right, and ask when they can't read a length instead of guessing.

### Calls, texts, lists and more

- "Call 112" and other short numbers call the number instead of looking for a contact.
- A contact's default number is used, then a mobile, and a word like "bhaiya" alone no longer matches everyone with it in their name.
- A call without the call permission offers Allow, and opens the dialer meanwhile.
- "chawal aur dal" adds two items to a list; ticking off something that isn't there no longer ticks a blank line; and the list that matches best wins.
- "Directions to the bus stop" no longer opens public transport directions.
- "Turn the volume up a little" asks before setting a number you didn't say.
- A note's title starting with a dot, or a long one ending in an emoji, is saved whole.

### Replies

- A reply's card says every reason Ferb asks first, and Details names the real one.
- A failed action no longer leaves the rest spinning, and clearing the chat while actions run no longer closes Ferb.

### The assistant and the screens

- Holding the power button opens Ferb's sheet listening at once. Opened by another app, it waits for you to type or tap the mic.
- The sheet says why voice stopped (no microphone, nothing heard), and keeps your computer ready and wakes it when you speak.
- A notice shows once, not again after a trip to Settings.
- A quick double tap on back no longer closes Ferb or skips a screen, and back keeps your place in a list.
- Allow works after you grant a permission in Android's settings; a first refusal asks again before sending you to settings; and turning the phone during Android's dialog no longer loses your answer.
- Setup's tool switches show whether Ferb can do it now; a permission taken back says "Permission removed: Allow".
- A tool turned on from the chat shows as on in Settings, and saving another change keeps it on.
- "Try it" on a tool's page waits until your changes are saved.
- A link with no browser to open it says so instead of closing Ferb.
- The Notes screen reads your notes folder once each time it opens, not twice.
- Open-source licences lists everything Ferb ships.

### Gemini Nano

- A busy AICore says Gemini Nano "couldn't be checked", not that it can't run here, and no longer sets Ferb on the larger model for good.
- While it downloads, Ferb asks about it every so often, not every second, and a download that never ends no longer shows "Downloading…" forever.

### Ferb Link

- Ferb talks only to a Ferb Link signed with the same key, and sends nothing to any other app in its place.
- Its page says what to do when Ferb Link refuses Ferb or is another version, instead of pairing again; shows "Checking…", not "Turned off", while it looks; and checks your computer again when you come back to it. The check holds Wi-Fi out of power save, as requests do.
- Works with Ferb Link 0.1 too. With 0.1, Gemma 4 answers in one line instead of a structured answer, and your own words are kept either way.

## 0.1.1

- Voice waits for your pauses: a spoken request is sent after 1.8 s of silence (2.5 s while you're starting), not 1 s, and short words after a pause keep it listening. With Gemini Nano, 2 s after its last words.
- Gemini Nano listening stops at 30 s, as the other voice options do, and waits for Send.
- A warning while Battery Saver is on: Gemini Nano voice doesn't work until it's off. The warning links to Battery Saver's settings, and the error now says so plainly.

## 0.1

The first release.
