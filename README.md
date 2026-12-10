# SpellsCast

Put a screen up, scan the QR with your phone, and the phone becomes a **wand**.
Point it and a glowing tip moves across the screen. Hold the cast button, **draw
a rune in the air**, and let go — draw the right one and the spell fires.

No app to install, no account, no name to type. Scan and cast.

Start the Java server as described below. Open its address on the shared screen and scan the room QR with 2–10 phones.

**Sound:** click once anywhere on the big screen when it opens. Browsers keep a page silent until someone clicks on it, and all the sound plays on the big screen while you play from the phone, so a prompt at the top asks for that click.

```
Up to 10 phones      →  Java room (recognize, claim, score)  →  shared screen
                                └── personal scores over WebSocket → phones
```

## iPhone app

The native Expo controller lives in [`mobile/`](mobile/README.md). It scans the
same game QR, supports motion and touch casting, and includes offline spell
practice. Set EXPO_PUBLIC_GAME_URL to the same server URL shown on the big screen. From `mobile/`, run `npm install` then `npx expo start --go --tunnel`
to display the Expo Go preview QR. Scan that to open the app, then use the
app's scanner to scan the separate game QR on your big screen.

[App help](https://emirhan777.github.io/SpellsCast/support.html) ·
[Privacy](https://emirhan777.github.io/SpellsCast/privacy.html) ·
[App Store release preparation](mobile/APP-STORE.md)

## Invite players

Open the game on the shared screen. Everyone scans the same room QR. Choose **Invite players** to share a controller link, or select **Join room** during a round to show the QR again. Players can join until all ten wand slots are occupied.

## The spells

Things fly in wearing the rune of the spell that stops them. Draw it.

| Spell | Draw | Stops | |
|-------|------|-------|--|
| **Expel** | Drive down and snap back up — a narrow **V** | Rogue Mages | their wand spins away |
| **Levitate** | Swish across, then flick straight up | Feathers | they drift up and out |
| **Banish** | Sweep a full **circle** | Ghosts | they recoil and flee |
| **Shatter** | Tear a lightning **zigzag** | Serpents | they come apart |

A feather falls at less than half gravity and drifts sideways the whole way down,
so the Levitation Charm gets the gentlest target on the board. A translucent ghost glides.
A Rogue Mage and a serpent drop like anything else.

Draw the wrong rune and the target shrugs it off. Let one fall off the bottom and
it costs a life. Three lives, then the wand goes down.

The runes are on your phone the whole time, and on the big screen whenever nobody
is playing — there is nothing to memorise before you start.

---

## Run the Java server

Install JDK 21 and run the Maven wrapper from the repository root. The first build downloads its dependencies.

```sh
./server/mvnw -f server/pom.xml compile exec:java
```

Open http://localhost:3000/ on the server computer. For a classroom demo, open the computer’s LAN address on the display (for example, `http://192.168.1.4:3000/`). The QR uses the address open on the display. Phones must be able to reach that address. Touch works over LAN HTTP. For browser motion controls, use HTTPS with WebSocket forwarding, for example `npm run tunnel`, and open the resulting HTTPS address on the display. The Java process serves the QR image locally.

Set `PORT` to change the listener. With Node installed, `npm start` runs the same Java entry point. The optional `/?mouse=1` page runs the original offline practice engine. The online mode defaults to a timed free-for-all for 2–10 players and also supports Classic.

For a self-contained server and web assets, run `./server/mvnw -f server/pom.xml package`. Start it with `java -jar server/target/spellscast.jar` on any computer with Java 21.

### Server concurrency

Jetty handles independent WebSocket connections on worker threads. The room registry is a ConcurrentHashMap. Each Room has its own Java monitor. Joining, recognizing a released stroke, selecting and removing a target, and awarding a point all run under that room's monitor. Competing casts follow the order the server processes them. A slow client cannot hold the scoring lock while its scoreboard is being sent.

A scheduled thread pool advances rooms independently using a monotonic clock. Both input processing and scheduled ticks check the deadline. The display renders snapshots and reconnects to the same room when its tab refreshes. Each room admits up to ten controllers under its monitor and assigns the lowest available wizard number. A competitive round returns to the lobby if fewer than two players remain. Empty rooms expire after ten minutes. The server keeps matches in memory.

### Tests

```sh
./server/mvnw -f server/pom.xml test
node tools/net-test.mjs                 # with the Java server running, Node 22+
npm test                               # offline game tests and Java unit tests
```

The Java tests use competing workers for admissions and same-target releases, with a controlled clock for deadline and rematch checks. The network test uses ten WebSocket controllers, a live timer and the four-rune browser spellbook. Set `GAME_URL` when testing a server on another port.

## How the offline engine works

Three problems sit between a waving phone and a spell. All three are solved here,
and the tests exist because all three are easy to break.

### 1. Where does a gesture start?

A wand that is always being waved has no idea where one gesture ends and the next
begins. So it does not guess: **the thumb delimits the stroke.** Holding the cast
pad opens a stroke, releasing closes it, and only what happened in between is
matched. That single boolean is the difference between a gesture recogniser that
works and one that fires spells while you are scratching your nose.

Both edges of the hold jump the network throttles in `net.js` — drop the opening
edge and the stroke never starts; drop the closing one and it never ends.

### 2. What did they draw?

`game/spells.js` is the $1 Unistroke Recogniser with two deliberate departures:

- **Rotation invariance is bounded** to ±18° instead of total. $1 normally rotates
  a stroke until it best fits, which makes an upward flick and a downward flick
  the same gesture — fatal when the flick direction is most of what separates a
  Levitation Charm from a lazy swipe.
- **Scaling is uniform**, not $1's stretch-to-a-square, which would flatten a tall
  narrow zigzag onto a wide flat one.

Banish needed one more idea. A circle has no starting corner, so two
people drawing the same ring from different points produce sequences that line up
nowhere — it is registered at **eight start points in both directions** to fix
that. But sixteen chances to be the nearest template made it greedy: it pulled a
clean Expel V to within 0.235 of itself and raised false casts from 7% to
11.5%. The fix was structural rather than numerical — a ring **returns to where
it began** and a V does not, so a `closed` flag rejects any stroke whose ends are
too far apart before a single distance is compared. Margin restored to 0.163,
false casts back to 8.3%.

And one rule governs the open shapes: **no spell is a straight line.** The first draft
made Expel a straight thrust; `npm run test:spell` reported that 64% of
random scribbles landed on it, because a line is the lowest-entropy stroke there
is. Every open rune now has at least one hard corner and that fell to 7%.

The glyph drawn on screen and the template being matched are the **same array**,
so the shape you are taught cannot drift from the shape being scored.

### 3. Does it survive the wand?

The recogniser scores perfectly against clean geometry, which proves nothing: a
real stroke has been sampled, eased and clamped on the way to the screen,
and smoothing **rounds corners** — which is all these gestures are made of.
`npm run test:engine` runs the actual engine against a stub canvas and draws each
rune the way a hand does, at four speeds and three sizes, on and off centre. All
four survive at 100%.

---

## How the wand works

The phone-to-screen pointer is PenDrawOnline's, ported as-is. It is deliberately
simple, because every clever addition made it less steady in a real hand.

**On the phone** (`game/tilt.js`): two numbers straight off the
`deviceorientation` event and nothing else. Alpha (turning left and right)
drives x; beta (tipping up and down) drives y. Wherever the phone points when you
press PLAY or Center becomes the middle of the screen. The gains are PenDraw's: a
112-degree turn sweeps the screen edge to edge, a 60-degree tip sweeps it top to
bottom. No accelerometer, no velocity, no filter, no rebuilt rotation matrix.

**On the wire** (`game/net.js`): PenDraw's cadence. It sends at most every 30ms,
and only when the point has moved at least half a percent of the screen, because
anything smaller is the sensor dithering rather than your hand moving. The two
edges of a cast always go through, so a stroke never loses its start or its end.

**On the big screen** (`game/blade.js`): each point is drawn where it lands. No
prediction. A short 16ms ease between packets makes the tip glide instead of
stepping every 30ms, and it never goes past the last real point.

### What this replaced, and why

Earlier versions tried to be cleverer. Each step looked better in simulation and
worse in the hand:

- A **high gain** (5.5) made aiming a twitch of the wrist, and multiplied the
  sensor's own dither just as much. Holding still, the tip jumped up to 4.8% of
  the screen in a single frame.
- **Prediction** drew the tip up to 70ms ahead along a velocity the phone
  estimated from its own readings, to hide the network delay. Every wobble in
  that estimate became a jump of the tip.
- A **rebuilt rotation matrix**, aiming along the back of the phone, is steadier
  if you hold the phone straight up like a microphone. Nobody does here: the cast
  pad and the rune card are on the phone screen, so you tip it back to look at
  them. That is PenDraw's pose, and in it the matrix version was the shaky one.

The price of simple is lag. The tip sits about **116ms** behind your hand, and
80ms of that is the network trip. PenDraw makes the same trade: a tip that is a
little behind is much easier to aim than one that guesses and overshoots.

| Measured over a simulated 80ms wire | Now |
|---|---|
| Worst single-frame move while holding still | **0.18%** of the screen |
| Behind the hand while moving | **116ms** |
| Runes recognised over the wire | **12 / 12** |

### The one pose to avoid

`npm run test:tilt` swings the phone through every angle from flat to upright:

| Held... | Worst step | Visible jumps |
|---|---|---|
| Flat on your palm | 0.005 | 0 |
| Tipped back 45 degrees, looking at the pad | 0.005 | 0 |
| Tipped back 75 degrees | 0.012 | 0 |
| **Dead upright, like a microphone** | **0.35** | **304** |

Standing the phone straight up is where alpha and gamma describe the same
rotation, and alpha stops meaning anything. You would have to turn the phone's
screen away from yourself to get there, so in practice you won't. But if a
future version ever asks players to hold the phone upright, this is where it
breaks, and the test prints it on every run so it can't be forgotten.

**There is no sensitivity slider.** There was one; it only ever let a player
pick a worse number than the measured one.

---

## Music

Open **Music** on the big screen to choose between eight classical recordings,
adjust music volume, or select **No music** while keeping spell effects.
Your track and volume are saved in this browser. Use the arrows to compare tracks,
or open [the listening room and credits](https://emirhan777.github.io/SpellsCast/credits.html).

All included recordings are by Kevin MacLeod (incompetech.com), licensed under
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). This permits commercial
use, including monetized games, with attribution. Keep `credits.html`,
`MUSIC-LICENSES.md`, and the `licenses/` notices with distributions. These are
licensed recordings, not a claim that all recordings of these compositions are
public domain. See [MUSIC-LICENSES.md](MUSIC-LICENSES.md) for exact sources.

## The files

| File | What it does |
|------|--------------|
| `game/net.js` | WebSocket client for the Java multiplayer server. |
| `game/audio.js` | Sound: spell effects synthesised in code, plus eight selectable classical recordings. |
| `game/tilt.js` | Phone orientation → a point on screen: PenDraw's mapping and gains. |
| `game/blade.js` | Easing, the trailing ribbon, and stroke capture. |
| `game/spells.js` | The spellbook and the gesture recogniser. Runes live here. |
| `game/targets.js` | What flies at you, how it falls, and what each spell does to it. |
| `game/engine.js` | The game loop: spawning, physics, cast resolution, scoring, states. |
| `play.html` | The phone: permissions, calibration, the cast pad, the rune card. |
| `index.html` | The big screen: HUD, lobby, QR. |
| `tools/` | Dev server and four test suites. |

### Adding a spell

One edit to `game/spells.js` (a `glyph`, a colour, a score) and one to
`game/targets.js` (something that answers to it). Both screens' rune cards, the
on-target hint and the recogniser all read from the same array, so nothing else
needs touching.

Then run `npm run test:spell`. It prints a cross-talk table; the new rune needs to
sit at least `0.1` past `ACCEPT_DIST` from every existing one, or the two will
trade casts. `createRecognizer()` exists so you can hold several candidate
spellbooks at once and measure them against each other before committing.

### Online game implementation

- `server/src/main/java/spellscast/Server.java` serves the game, accepts rooms and connections, and publishes match snapshots.
- `Room.java` owns players, targets, match time and the scoring critical section.
- `Runes.java` classifies the ordered coordinates between press and release using 64 points, uniform scaling and a bounded rotation search. Update the Java templates alongside the browser spellbook when adding a rune.
- `game/net.js` is the WebSocket client shared by the browser and Expo controller. `game/remote-display.js` renders server snapshots on the shared screen.

## Multiplayer rules

Choose **Wizard free-for-all** and a round length of 60, 90, 120 or 180 seconds. **Start match** becomes available at two connected players. Up to ten can play at once, each with a numbered wand, a distinct color and an individual score.

Everyone races for the same targets. The first matching cast the server processes claims the target and earns one point. At the deadline, the highest score wins. Players tied at the top share first place. The display shows the standings and each phone shows its own rank.

Joining mid-round starts a wizard at zero, with the remaining time on the clock. Leaving forfeits that wizard's standing and frees the slot. Other players keep their scores and time while at least two remain. **Rematch** resets scores for everyone currently connected.

**Classic** keeps the shared score and three-life rules and can start with one player.

## Deploy

Run the Java process on a host that supports long-lived WebSocket connections. Route the website, /api and /ws to that same process through an HTTPS reverse proxy. GitHub Pages can host static files, but the online game needs the running JVM.

---

Built on the engine from
[FruitNinjaOnline](https://github.com/Emirhan777/FruitNinjaOnline).
