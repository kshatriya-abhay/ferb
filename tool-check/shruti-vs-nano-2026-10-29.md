# Shruti beside Gemini Nano on the 2026-10-29 voice-bench clips

**By eye, no reference transcripts: no WER here.** Development clips (the 81 entries of [voice-bench-2026-10-29.md](voice-bench-2026-10-29.md)); nothing was tuned on them, and nothing is tuned on this.

- **Shruti:** `shruti.cact` at Hugging Face commit 98e3084 (SHA-256 b189e954…7d065, re-checked), language left unset (NULL), as Ferb runs it.
- **Engine:** Ferb's `libneedle` at c7c415a, Linux x86_64 (`build/tool-check/libneedle.a`, matched mise.toml), through a small probe; one model at a time under the validate and bench locks, llama-server stopped, no emulator. Run 2026-12-12.
- **Gemini Nano:** the text the phone heard on 2026-10-29 (en-US, one-shot), from `entries.jsonl`.
- **Whistle:** rerun the same way with `en` (`whistle.jsonl` was empty), as a third column.
- Times are the laptop's, not the phone's. "Asked in" is the card's language; what was said sometimes differs.
- Names, places and personal details are replaced ([name], [place], [clinic], [city], [date], [health matter]) in every column. The raw output stays in `build/voice/` (`shruti-98e3084-laptop.tsv`, `whistle-b358dda-laptop.tsv`).

## Tally, by eye, for what Ferb needs

What counts: the command words (alarm, timer, call, message, remind…) in Latin letters, times and numbers, names, and no extra words.

| | Clips | Which (entry #) |
|---|---|---|
| Shruti clearly better | 12 | 6, 17, 18, 30, 35, 36, 41, 44, 50, 55, 56, 79 |
| Nano clearly better | 28 | 1, 5, 8, 11, 14, 16, 19, 20, 22, 26, 28, 29, 32, 34, 38, 40, 43, 48, 51, 53, 58, 60, 62, 64, 66, 72, 73, 80 |
| About the same | 41 | the rest |

**Where Shruti is better:**
- **English command words inside Hindi stay in Latin:** "सुबह सात बजे का alarm लगाना" (55; Nano "अलार्म"), "papa को call करो" (56), "mummy को message करो" (36), "seventy percent volume set कर दो" (41), "कल मेरे calendar में क्या है" (30). Nano writes these in Devanagari.
- **No stray clause before the request,** 4 of 4 where Nano added one: "She's at the bottom." (35), "Take a break." (18), "It's good. Um" (50); and on 69 Nano's "Yeah, Rick," is Shruti's "यह एक".
- **No ":00" on a Hindi hour:** "पौने नौ बजे" (6) where Nano wrote "पौने 9:00 बजे".
- **No wrong script:** the clip Nano wrote in Bengali comes out in Devanagari with "alarm set" in Latin (79).
- A content word Nano lost: "दूध बल रहा है" (17; Nano "दो-दो"). "pause the music" (44; Nano "Paws").

**Where Shruti is worse:**
- **The English opening words,** as Whistle also gets wrong: "said a timer" (11), "setter alarm" (64), "rebine me" (19), "sand [name]" (72), "broker ticket" (73), and **"call [name]" heard as "all [name]"** (32), which loses the action.
- **Short Hindi clips taken for English:** "6 सेकंड का टाइमर लगा दो" → "she is second to time and लगा दो" (14; Shruti reported `en`).
- **Hindi numbers lost or garbled:** "शाम 6:00 बजे" → "शाम से बजे" (16, the hour gone); "75 मिनट" (said in Hindi words) → "पीछेत्र मिनट" (60); "torch on करना" → "और चौदह करना" (40, "fourteen").
- **English numbers:** "friday to pm" for "Friday 2 pm" (8); "ten o five" for "10:05" (58, said "along for"); "5 a" for "5 a.m." (1, the "m" dropped).
- **Names, brands and places:** "ichea" for IKEA (38), the city dropped from "[place] by Metro" → "the junction biometro" (53), a name's case ending changed ([name] को → [name] का, 34), "नोड बनाओर" for "नोट बनाओ" (48).
- **A mid-sentence switch to Hindi in Latin:** "remind me to morrow morning he moved to utanajejaldi" (62; Nano kept it).
- Hindi-English loanwords Nano gets: "डॉक्टर सपोर्टमेंट" (26), "अपर्नमेंट स्काइक" (29), "कैमर ऑफन रन" (43).

**About the same:** most plain English requests (21, 39, 42, 47, 49, 59, 70) and most plain Hindi ones (2, 7, 10, 12, 52, 57). Every number comes out as words (the one exception is 1), in Devanagari for Hindi ("छह चालीस", "पंद्रह", "पाँच हज़ार") and Latin for English ("twenty seventh", "twenty twenty seven"). Unit 1 on the Shruti branch reads Hindi number words for times and timers; English number words and "छह चालीस" without "बजकर" weren't checked against DateResolver here.

**Whistle:** good on clean English, often slightly better than both on the English opening words (44 "Pause the music.", 65 "Set an alarm for four p.m.", 68 "Alarm for 3pm."), and unusable on Hindi and Hinglish, as expected.

## Failures and slow clips

- **No clip failed:** all 81 returned text, with no engine error.
- **Laptop time:** 5.4 s in all for 329.5 s of audio; median 58 ms; slowest 181 ms (entry 34, 7.6 s), 155 ms (26, 5.3 s), 148 ms (25, 14.1 s).
- **Clips over 8 s:** 25 (14.1 s, 148 ms), 69 (9.0 s, 116 ms), 16 (8.6 s, 116 ms), 28 (8.4 s, 131 ms), 66 (8.1 s, 85 ms). All were transcribed in full; none was cut off. On 16 the hour was lost ("शाम से बजे"), which is a hearing error, not a length one. Nano's one-shot failure at 8.1 s or more doesn't show here: this is a different engine.
- Phone times (Pixel 11, with Needle 3 loaded) are still to measure.

## Per clip

| # | Card | Asked in | Audio s | Gemini Nano | Shruti | Shruti ms | Whistle (en) |
|---|---|---|---|---|---|---|---|
| 1 | 1 | English | 3.8 | Certain alarm for tomorrow 5 a.m. | certain alarm for tomorrow 5 a | 35 | Certain alarm fought tomorrow five a.m. |
| 2 | 2 | Hinglish | 2.4 | कल सुबह जल्दी उठा देना | कल सुबह जल्दी उठा देना | 44 | Call Subaja Liutadana. |
| 3 | 3 | Hindi | 3.2 | कल सुबह 6:40 पे उठा देना। | कल सुबह छह चालीस पे उठा देना | 59 | Girls suit H. Alice Pearl Paganah. |
| 4 | 4 | English | 4.1 | Sudden alarm for 7 pm in the evening. | sedden alarm for seven p m in the evening | 73 | Certain alarms for seven PM in the evening. |
| 5 | 5 | English | 4.3 | Set an alarm for quarter to 9 pm tonight. | certain alarm for quarter to nine pm tonight | 57 | Certain alarm for quarter to nine BM tonight. |
| 6 | 6 | Hinglish | 3.5 | सुबह पौने 9:00 बजे उठा देना | सुबह पौने नौ बजे उठा देना | 62 | Subert Pornin, Obergil Tadena. |
| 7 | 6 | Hinglish | 3.6 | सवा तीन बजे उठा देना | सवा तीन बजे उठा देना | 49 | Savathi in Bajuthajana. |
| 8 | 7 | English | 3.7 | sudden Rampur Friday 2 pm | sudden ramp for friday to pm | 55 | Sirton Amper fried it to PM. |
| 9 | 8 | Hinglish | 2.4 | 4:30 baje utha dena | साढ़े चार बजे उठा देना | 47 | Sorry, Jaraba, you would have done it. |
| 10 | 8 | Hinglish | 2.2 | दो बजे उठा देना | दो बजे उठा देना | 32 | DO BAGE OF PADENA. |
| 11 | 9 | English | 2.7 | Set a timer for three minutes. | said a timer for three minutes | 55 | Sudden timer for three minutes. |
| 12 | 10 | Hinglish | 2.7 | ढाई मिनट का टाइमर लगा दो | ढाई मिनट का टाइमर लगा दो | 46 | The high-minute car timer lava though. |
| 13 | 11 | English | 4.5 | Saturday timer for two hours and 15 minutes | sudden timer falls two hours and fifteen minutes | 67 | Certain time were four, two hours and fifteen minutes. |
| 14 | 12 | Hindi | 2.7 | 6 सेकंड का टाइमर लगा दो। | she is second to time and लगा दो | 44 | She is second to Tymer Lagodo. |
| 15 | 13 | English | 7.5 | Remind me about my mobile date on the 27th of next month. | remind me about my mobile date on the twenty seventh of next month | 93 | Remind me about my mobile date on the twenty seventh of next month. |
| 16 | 14 | Hinglish | 8.6 | Mero Ko Roz  शाम 6:00 बजे मेडिसिन लेने का याद दिलाना | मेरे को रोज शाम से बजे मेडिसन लेने का याद दिलाना | 116 | Merco Rose Sham Chabaji Medicine Lineca Adelana. |
| 17 | 15 | Hindi | 4.3 | अभी से 15 मिनट बाद याद दिलाना कि दो-दो बल रहा है | अभी से पंद्रह minute बाद याद दिलाना की दूध बल रहा है | 130 | ABC Pantra married by the Adirana Kidudu Bulrahaja. |
| 18 | 16 | Hinglish | 3.8 | Take a break. परसों सुबह छुट्टी है याद दिलाना | परसों सुबह छुट्टी हैं याद दिलाना | 61 | Pursu Subachuti Hayadilana. |
| 19 | 17 | English | 5.0 | Remind me next week Tuesday that I have a class. | rebine me next week tuesday that i have a class | 58 | Remind me next week, Thursday, that I have a class. |
| 20 | 18 | Hinglish | 4.3 | mujhe har Thursday yaad hai na sabzi mandi jana hai | मुझे हर थर्सरी आद दिलाना सब्जी मंडी जाना है | 84 | Moshe Hurri Thurstri Adalana Subji Mandijana He. |
| 21 | 19 | English | 3.3 | Remind me to pay the bill tonight. | remind me to pay the bill tonight | 41 | Remind me to pay the bill tonight. |
| 22 | 20 | Hindi | 4.3 | अगले महीने की 15 तारीख को याद रखना कि दूध लेकर आना है | अगला महीने की पंद्रह तारीख को याद देवाना की दूध लेकर आना है | 106 | Aghila Maheneki Pandratariko Adderana Kidudle Kana. |
| 23 | 21 | English | 6.2 | Remind me to meet [name] on the fifth of November.  in [place] | remind me to meet [name] on the fifth of november in [place] | 91 | Remind me to meet [name] on the fifth of November in [place]. |
| 24 | 22 | Hinglish | 6.8 | शाम 8:00 बजे याद दिलाना  की मुझे नींद आ रही है | शाम आठ बजे याद दिलाना की मुझे नींद आ रही है | 97 | Sham Art Bajaya Delana, Ki Majani Naraya. |
| 25 | 23 | English | 14.1 | set turn  meeting for  28th December about an interview  And the time is 5:00 p.m. | certain meeting for twenty eight december about an interview and the time is five p m | 148 | Certain muting for 28th December about an interview and the time is 5 p.m. |
| 26 | 24 | Hinglish | 5.3 | 5 तारीख को मेरी डॉक्टर से अपॉइंटमेंट है इसका कैलेंडर में इवेंट नोट कर लो | पाँच तारीख को मेरी डॉक्टर सपोर्टमेंट है इसका कैलेंडर में इवेंट नोट कर लो | 155 | Pastari Kumari, doctor's appointment is a calendar me when notor though. |
| 27 | 25 | English | 6.1 | I don't have an event in the calendar that I have dinner with a friend.  on Thursday | addon event in the calendar that i have dinner with a french on thursday | 86 | Adam event in the calendar that I have dinner with a friend on Thursday. |
| 28 | 26 | English | 8.4 | Add an event in the calendar. I have a jog from tomorrow 7:15 a.m. To 8:45 p.m. | add an event in the calendar i have a job from tomorrow seven fifteen a m to eight forty five pm | 131 | At an event in the calendar, I have a jog from tomorrow's seven fifteen a.m. to eight forty five p.m. |
| 29 | 27 | Hindi | 5.4 | परसों मेरा डॉक्टर का अपॉइंटमेंट है इसका एक इवेंट बना दो कैलेंडर में | परसों मेरा डॉक्टर्स का अपर्नमेंट स्काइक इवेंट बना दो कैलेंडर में | 127 | For some era doctors, the appointment is Kaiki Wendabanatho Kalendarma. |
| 30 | 28 | Hinglish | 2.1 | कल मेरे कैलेंडर में क्या है | कल मेरे calendar में क्या है | 34 | Come here, gal ender me, gal ender me. |
| 31 | 30 | Hinglish | 1.5 | Kya main Kal free hoon? | क्या मैं कल free हूँ | 29 | Chemical free home. |
| 32 | 31 | English | 2.1 | call [name] | all [name] | 23 | [name]-misheard. |
| 33 | 32 | English | 5.3 | Send an SMS to [name] that we need to meet at 9 pm tomorrow. | send an SMS to [name] that we need to meet at nine p m tomorrow | 86 | Send an SMS to [name] that we need to meet at nine p.m. tomorrow. |
| 34 | 33 | Hinglish | 7.6 | [name] को मैसेज करो कि हमारा 5:00 बजे [clinic] पे अपॉइंटमेंट है। कीप इट वर्बिटम। | [name] का मैसेज करो कि हमारा पांच बजे [clinic] पे अपंडमेंट है कि पिट वर्बेटम | 181 | [name] Mesa's Koroki Hamara Patch Baja [clinic] pay appointment, I keep it verbed him. |
| 35 | 34 | Hindi | 4.1 | She's at the bottom. Mummy ko message Karo Ki main late ho jaunga ghar aane mein. | मम्मी को मैसेज करो की मैं लेट हो जाऊंगा घर आने में | 86 | Mammiko Messeskaroki Maledo Jama Karanime. |
| 36 | 35 | English | 3.4 | मम्मी को मैसेज करो कि ये 5000 का है | mummy को message करो कि ये पाँच हज़ार रुपये का है | 73 | Mammigo Messeskorochi e Panchasarupekaje |
| 37 | 36 | Hinglish | 2.8 | oh, Zomato open Karn | वो zomato open करना | 38 | Oh, Zomato, one guerra? |
| 38 | 37 | English | 2.4 | Can you open the IKEA app? | can you open the ichea app | 39 | Can you open the Ikea app? |
| 39 | 38 | English | 2.1 | Open the battery settings. | open the battery settings | 26 | Open the battery settings. |
| 40 | 39 | Hinglish | 1.5 | torch on Karna | और चौदह करना | 31 | God's ordinar. |
| 41 | 40 | Hindi | 2.8 | 70% वॉल्यूम सेट कर दो | seventy percent volume set कर दो | 41 | 70% volumes had occurred though. |
| 42 | 41 | English | 2.2 | Show me my alarms. | show me my alarms | 27 | Show me my alarms. |
| 43 | 42 | Hinglish | 2.1 | Camera open kar do jaldi se. | कैमर ऑफन रन जल्दी से | 48 | Camera opened on the schedule this year. |
| 44 | 43 | English | 1.7 | Paws the music. | pause the music | 21 | Pause the music. |
| 45 | 44 | Hinglish | 1.6 | music resume Karna | music resume करना | 33 | Music resume Carna. |
| 46 | 45 | Hindi | 1.9 | अगला गाना बजाओ | अगला गाना बजौ | 33 | I've got another job. |
| 47 | 46 | English | 2.9 | Yeah, go let's go back to the previous track. | yeah go let s go back to the previous track | 45 | Yeah, go let's go back to the previous track. |
| 48 | 47 | Hinglish | 3.9 | एक नोट बनाओ कि हमें [name] के लिए शॉपिंग करनी है | एक नोड बनाओर की हमें [name] के लिए शॉपिंग करनी है | 90 | Ignorant of an alchemic retir Galia shopping karmaihe. |
| 49 | 48 | English | 4.0 | Can you add cheese milk and bread to the shopping list? | can you add cheese milk and bread to the shopping list | 57 | Can you add cheese milk and bread to the shopping list? |
| 50 | 49 | Hinglish | 5.5 | It's good. Um shopping list say pyaaz tick off kar do. | shopping list से प्याज टिकॉफ कर दो | 74 | Shopping lists say Piazzi Kovgardo. |
| 51 | 50 | English | 3.8 | Shomi my goals list for 2027. | somey my goal s list for twenty twenty seven | 54 | Show me my goals list for 2027. |
| 52 | 51 | Hinglish | 2.1 | ताजमहल का रास्ता दिखाना | ताजमहल का रस्ता दिखाना | 41 | Doug Melgar is staticana. |
| 53 | 52 | English | 4.2 | How do I get to the [place] by Metro? | how do i get to the junction biometro | 67 | How do I get to the [place] by Metro? |
| 54 | 53 | Hindi | 4.1 | कल सुबह 6:00 बजे आरती करनी है मुझे याद दिलाना | कल सुबह छह बजे आरती करनी है मुझे याद दिलाना | 86 | Kalzube ceva già arti karnihamu già delana. |
| 55 | 54 | Hindi | 2.4 | सुबह 7:00 बजे का अलार्म लगाना | सुबह सात बजे का alarm लगाना | 47 | Super smart magic or alarm laguna. |
| 56 | 55 | Hindi | 1.6 | पापा को कॉल करो | papa को call करो | 31 | Pa, pa, go |
| 57 | 56 | Hindi | 3.5 | कल शाम को 7:00 बजे गरबा खेलने जाऊंगा मैं | कल शाम को सात बजे गरबा खेलने जाऊंगा मैं | 76 | Karl Shamkosadbaji Karbaki Lajangami. |
| 58 | 57 | English | 2.8 | Alarm for 10:05. | along for ten o five | 30 | Along for ten o'clock. |
| 59 | 58 | English | 6.2 | Add a new event of my anniversary on [date]. | add a new event of my anniversary on [date] | 93 | Add a new event of my anniversary on [date]. |
| 60 | 59 | Hindi | 2.6 | 75 मिनट का रिमाइंडर लगाओ | पीछेत्र मिनट का रिमांडर लगाओ | 59 | Each other minute the remainder luggage. |
| 61 | 60 | English | 3.9 | text [name] hello how are you | text [name] hello how are you | 48 | "Thanks to [name], Hello, how are you?" |
| 62 | 61 | mixed/any | 4.9 | remind me tomorrow morning ki mujhe uthna hai jaldi | remind me to morrow morning he moved to utanajejaldi | 81 | They remind me to morrow morning, Kimoja Otanai Jeldi. |
| 63 | 62 | Hinglish | 6.2 | yaar mujhe like kal shaam ko na 6 baje ka alarm laga dena | यह मुझे like कल शाम को न छ बजे का alarm लगा देना | 98 | Here Maji Lake Pal Sampona, she Baji Galamla Gatana. |
| 64 | 63 | English | 1.6 | Set an alarm for 3:00 p.m. | setter alarm for three pm | 24 | Set an alarm for Tribium. |
| 65 | 64 | English | 3.3 | Set an alarm for 4:00 p.m. | set and alarm for four pm | 58 | Set an alarm for four p.m. |
| 66 | 65 | mixed/any | 8.1 | can you remind me of  my dog tomorrow | क्योंकि reminds me of my dog tomorrow | 85 | Can you remind me of my dog tomorrow? |
| 67 | 66 | mixed/any | 6.2 | sms लिखो [name] को  For you. Kal Hotel Jayenge. | एसएमएस लिखो [name] को स्ट कल होटल जाएंगे | 99 | Assembly co-[name] co-scale hotel gang. |
| 68 | 67 | mixed/any | 5.0 | Alon for 3 p.m. | alan for three pm | 48 | Alarm for 3pm. |
| 69 | 68 | mixed/any | 9.0 | Yeah, Rick, event add kar do hamari anniversary ka. Ah, [date] KO recurring annually. | यह एक event art कर दो हमारी anniversary का [date] को recurring annually | 116 | Eric even tried to go Hamari and Eversrika, eight December, go recurring annually. |
| 70 | 69 | English | 3.4 | What is the meaning of the word encyclopedia? | what is the meaning of the word encyclopedia | 50 | What is the meaning of the word encyclopedia? |
| 71 | 70 | Hinglish | 2.8 | यार तोने मुझे बहुत जल्दी उठा दिया यार | यार तो न मुझे बहुत जल्दी उठा दिया यार | 66 | The Arthur Namibrocha Luta Diyar. |
| 72 | 71 | English | 3.3 | send [name] ₹5000 | sand [name] five thousand rupees | 53 | Send [name] five thousand rupees. |
| 73 | 71 | English | 2.7 | Book a ticket on BookMyShow.com. | broker ticket on book myshot dot com | 46 | Broker ticket on bookmush.com |
| 74 | 72 | Hindi | 3.1 | फिर मैं तो उसको पहले ही कॉल कर चुका था | फिर मैं तो उसको पहले ही call कर चुका था | 66 | Her matters could be like all kinds of gotta. |
| 75 | 73 | Hinglish | 2.3 | ये वेदर कैसा है [city] का | यह weather कैसा है [city] का | 49 | You better guess I had the legal. |
| 76 | 74 | English | 2.6 | Hey, hello, good morning. | है hello good morning | 40 | Hey, hello, good morning. |
| 77 | 75 | English | 4.0 | Reminder tomorrow about my [health matter]. | remind me to morrow about my [health matter] | 57 | Remind me tomorrow about my [health matter]. |
| 78 | 76 | Hinglish | 5.2 | Mujhe teen din baad yaad dilana ki mujhe exam ke liye padhai karni hai. | मुझे तीन दिन बाद यादलाना की मुझे exam के लिए पढ़ाई करनी है | 116 | Muchatin then bade the Adelana Ki Mujai exactly but echered me. |
| 79 | 77 | English | 4.5 | এতো আমার অ্যালার্ম সেট করে পডিয়াম ওপেন কর দোগে | इन मेरा alarm set करके बेडियम ओपन कर दोगे | 105 | Ermira Alam served Karke Bildiam up on Kardoke. |
| 80 | 78 | English | 6.4 | Sudden alarm for 5 p.m. No, it actually is just set it for 6 p.m. Instead. | certain alarm for five pm nobild actually suggested for six pm instead | 128 | Certain alarm for five p.m. Nobody actually just said it for six p.m. instead. |
| 81 | 1 | English | 5.0 | set an alarm for  3 a.m. Tomorrow morning. | certain alarm for three a m tomorrow morning | 60 | Certain alarm for three a.m. tomorrow morning. |
