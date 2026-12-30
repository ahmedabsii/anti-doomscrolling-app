<p align="center">
  <img src="play/art/feature-1024x500.png" alt="Sip: less social media, a little at a time. A paper boat on a calm night sea, under a low moon." width="100%">
</p>

You open Instagram for a minute, and when you look up, the evening has gone.

That was me, most days. I was addicted to it, for about four hours a day. Sip is the Android app I made to find my way out. It gives social media short sessions, with a rest after each one, so I can pay attention to my own life again.

**With Sip, I went from about 4 hours of Instagram a day to around 1 hour, and often less. That's about 75% less.**

## The idea

I didn't delete the app, and I didn't count on willpower. I made one small decision and committed to it: social media comes in **sessions**, and every session is followed by a **rest**.

1. **Choose your apps.** Put the ones that pull you in into a group. They share one timer.
2. **Have your session.** Mine is 6 minutes. A soft chime plays when 2 minutes are left, and a quiet countdown fills the last 5 seconds.
3. **Let it rest.** A calm sea covers those apps. Mine rest for 40 minutes, and by then I'm usually doing something else.

That decision is what changed things for me. A feed has no end of its own, but a session does. When it ends, I look up, and I remember what I wanted to do with my day. It's never a "no", only a "later", so it's easy to keep to.

## What it looks like

These are from my own phone.

<table>
  <tr>
    <td width="33%"><img src="docs/images/home.png" alt="Sip's home screen: a paper sea, today's time, and three groups with the time left in each session"></td>
    <td width="33%"><img src="docs/images/idea.png" alt="A page of Sip's intro, saying: Sip, then rest. Short sessions, with a real rest after each one."></td>
    <td width="33%"><img src="docs/images/progress.png" alt="Progress for one week, with one day opened for all groups and one for Instagram"></td>
  </tr>
  <tr>
    <td align="center"><b>Your groups</b><br>Each with its own session and rest</td>
    <td align="center"><b>The idea</b><br>A session, then a rest, which the app calls a cooldown</td>
    <td align="center"><b>Your days</b><br>Tap any day, or any app, to see it closely</td>
  </tr>
</table>

Look at the last picture: a whole week of Instagram, not counting chats, took 4h 18m. That used to be about one day. (The "54% less" next to it compares that week with the one before.)

## Made for real life

- **Your chats stay open.** On Instagram, everything rests except your messages. You can still answer a friend.
- **Leaving early is fine.** The rest of your session waits for you.
- **Two emergency tokens a day.** Each one opens a resting group for 2 minutes, for when you really need it.
- **Calls come first.** If a session ends during a call, the rest waits until you hang up.
- **A paper boat for every calmer day.** They line up on your shore while your calmer days continue. On a harder day the shore starts again, and nothing scolds you.
- **A gentle nudge now and then.** Every few days, Sip asks if your limits still feel right. You decide.

## Your data stays with you

Sip has no account and no ads, and it doesn't ask Android for internet access. What it records stays on your phone.

It uses Android's Accessibility service to know which app is open, to time your sessions, and to cover an app while it rests. On Instagram, it also checks which screen is open, so your chats can stay available. It never reads or saves your messages.

## Where it is now

Sip works, and I use it every day. It isn't on Google Play yet. I'm getting it ready, because I'd like it to help other people the way it helped me. It needs Android 10 or newer.

## Build it yourself

You need the Android SDK and Java 21 or newer.

```bash
git clone https://github.com/ahmedabsii/anti-doomscrolling-app.git
cd anti-doomscrolling-app
./gradlew installDebug        # builds Sip and installs it on a connected phone
./gradlew testDebugUnitTest   # runs the tests
```

When you first open it, Sip shows you how to turn on the permissions it needs.

## Under the surface

Sip is written in Kotlin and Jetpack Compose.

- **The rules are plain Kotlin.** Sessions, rests and progress are worked out with no Android code, so they can be tested without a phone. Start with [`SessionEngine.kt`](app/src/main/java/app/sip/sessions/session/SessionEngine.kt).
- **Changing the clock doesn't end a rest.** Until the phone restarts, Sip follows its own [steady timeline](app/src/main/java/app/sip/sessions/session/StableClock.kt).
- **The sea is drawn in code.** Its paper waves, moon and boat are cut to fit your phone's screen, in [`PaperSea.kt`](app/src/main/java/app/sip/sessions/ui/PaperSea.kt).
- **The sound breathes with you.** In the Zen sound, the bowl and the hum follow the same ten-second breath as the words on the rest screen. They're made by [a small script](tools/sound/zen.py).

[`GLOSSARY.md`](GLOSSARY.md) explains the words used in the code, and [`docs/adr`](docs/adr) records the bigger decisions.

---

<p align="center"><i>Feeds never end. Your time does.</i></p>

<p align="center"><sub>Instagram and Threads are trademarks of their owner. Sip is not affiliated with them.</sub></p>
