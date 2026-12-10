# SpellsCast mobile controller

A native Expo / React Native wand controller for the [SpellsCast Java server](../README.md#run-the-java-server). Expo SDK 58, iOS 16.4 or later.

## Play with the Android APK

Install the classroom APK on each phone. Start the Java game on the computer and open its Wi-Fi address on the shared display. In the Android app choose **Join an existing game → Scan the game QR** and scan the QR on that display. Choose **Use touch controls** or **Use motion wand**. Start the match after at least two wands connect.

The QR includes both the room code and the server address. To join without a camera in Android 1.2.5, open the server’s `/join.html` page on the phone, enter the displayed room code and tap **Open in SpellsCast**. The page hands the server address to the installed app. If the computer changes networks, open its new Wi-Fi address on the display. On separate networks, the APK accepts a room link from a publicly reachable HTTPS Java host. **Play on this device** also works offline.

In classroom APK 1.2.6, open **Join an existing game** and paste the room link in **Game server**, or enter the computer’s Wi-Fi address and six-digit code separately. Tap **Connect**. The app remembers the server after a successful join. Update the address when the computer changes networks.

To produce another signed Android installer, run `npx eas-cli@latest build --platform android --profile classroom` from the mobile directory. The classroom profile permits local HTTP traffic. Scanning a room QR uses the address printed in the QR.

## Play on this device

Choose **Play on this device** on the home screen or under **Start a game**.
The Classic game fills the landscape screen. There is no separate drawing pad.
Menus and the online wand controller remain portrait.

- **Tilt mode** is selected by default. Hold anywhere on the game screen, allow
  motion if asked, tilt through one of the displayed runes, then release. A valid
  spell starts the round; a tap or incomplete rune does not. There is no start
  button or dedicated cast button. During play, hold anywhere to cast. Use
  **Center wand** to recenter; menu controls remain tappable.
- **Finger mode** draws directly on the game screen. Lift to cast; a recognized spell starts the round. Selecting a
  different mode during a round asks to end the run and reset the score.
- **Tilt best** and **Finger best** are independent. Best scores save as you earn
  points, including when leaving or switching mid-run. Cast another spell after
  game over to play again. The iOS app persists them
  in local device storage; the web preview uses browser storage. Existing Classic
  and online scores are not imported into either mode.

Tap **Mirror** for AirPlay and HDMI instructions. On iOS, open Control Center ?
Screen Mirroring and choose a compatible screen. Return to SpellsCast and tap
**Resume game**. Tilt recenters on resume. The TV mirrors the landscape game;
its borders depend on the TV aspect ratio and mirroring settings. Wireless
mirroring may add display delay. Local play pauses while opening the guide or
leaving the foreground, and interrupted strokes do not cast.

No QR, room, second device or internet is needed for local play. The multiplayer free-for-all
remains a separate-screen mode. Local play is available in App Store version
**1.2.0 (9)**; version 1.1.0 (6) predates it. Expo Go supports the
required modules. Test both landscape motion and mirroring on a physical iPhone.

After changing game code, run `npm run build:device-game`;
`npm run check:device-game` verifies the generated bundle. Production builds
regenerate the offline bundle automatically.

## Invite players online

Connect your wand to an open game and tap **Invite players** before a round. The share sheet sends the room's controller link. Players can use their browser or choose **Open in SpellsCast** in a build configured for this Java server. Start a match with any 2–10 wizards. During play, additional players can scan the QR under **Join room** on the shared screen.

Sharing keeps your wand connected while the share sheet is open. A real network
disconnect still requires reconnecting. Full rooms disable invitations, and
invitations are hidden during a round. If sharing is unavailable, the app offers
a selectable link and **Copy invite link**. The offline on-device game has no
online room to invite players into.

The invite button is included in **1.2.1 (10)**, submitted to Apple on October 26,
2026 and waiting for review with automatic release after approval. Published
version **1.2.0 (9)** predates it.

## Try it in Expo Go

Set `EXPO_PUBLIC_GAME_URL` in `mobile/.env.local` to the running server’s complete URL, preferably HTTPS on physical devices. Restart Expo after changing this value. The loopback default is for local development. The controllers, invitations and screen reservation flow all use this address.

From this directory:

```powershell
npm install
npx expo start --go --tunnel
```

1. Update Expo Go from the iPhone App Store. This project uses SDK 58: https://expo.dev/go.
2. Sign in to Expo Go with the same Expo account used by the CLI (`npx expo whoami`).
3. Scan the **terminal QR** with the iPhone Camera to open SpellsCast in Expo Go.
4. Choose **Play on this device** to play locally. For connected play, open the browser game on a **different screen**.
5. Inside SpellsCast, choose **Join an existing game**, then **Scan the game QR** and scan that screen's QR. Or enter the six-digit room code.
6. Choose motion or touch controls. Hold the cast pad, draw a rune, and release.

The Expo QR opens the app. The game QR pairs your wand. The tunnel URL is temporary and works only while Metro is running. `npx expo start --go --lan` is an alternative when the phone and computer share a reachable Wi-Fi network.

Sound and music play on the big screen. Click the big screen once to enable its audio.

For a timed free-for-all, choose the round length on the big screen. Each controller shows its wizard number, score, rank and remaining time. Tap **Start match** once at least two wizards connect, or **Rematch** after the result.

## Start a game from the app

Choose **Start a game** on the home screen:

- **Create a game link**, then **Send game link** opens the iOS share sheet for Messages, Mail, AirDrop to a Mac, and other installed sharing apps. **Copy game link** is also available.
- Open that link on a computer or TV and select **Open game on this screen**. Return to the iPhone app; it pairs automatically and offers motion or touch controls. Tap **Start game** after choosing controls.
- **Copy website address** and **Share website address** send the ordinary game homepage. Open it on the other screen, then choose **The game is open — join it** for QR/code pairing.
- Expand the TV browser, computer-to-TV HDMI, or Mac AirPlay guides for device-specific steps. The current website address is displayed; no custom short domain is configured.

The automatic link is valid for ten minutes and one screen. Going back or replacing it cancels an unused link; cancelling after a screen claims it does not delete the running game. Returning from the share sheet resumes pairing. Links that have expired or already been used cannot open a second host.

The Java server reserves a six-digit code and a display token. It checks and consumes the token under the room membership lock. The native app polls for a successful screen claim. Empty rooms expire on the server after ten minutes.

## Included

- Native camera QR scanner and manual code entry.
- Native Core Motion via Expo DeviceMotion, with the browser game's calibration and gains.
- Hold-to-cast, immediate release packets, haptic feedback, and touch controls.
- Shared spell glyphs and recognition from `../game/spells.js`; no duplicated spellbook.
- Score, lives, spell feedback, Center wand, Start, and Play again.
- Offline practice for all four runes, without a room or camera.
- Room validation, capacity handling, cancelled joins, connection loss, and cleanup on background/leave.
- Original vector app icon, camera/motion permission messages, support and privacy pages.

The app is a native controller. It does not embed the browser player in a WebView.

## Deep links

Standalone and development builds register:

```
spellscast://join?room=123456
```

The browser controller has an **Open in SpellsCast** link for an installed build. Expo Go does not register this custom scheme; use the in-app scanner or manual code there. HTTPS universal links are not configured: those require a verified domain and Apple association file.

## Development

```powershell
npm run typecheck
npm run lint
npm test
npm run test:relay
npx expo-doctor
npx expo export --platform ios --output-dir dist-ios
```

`test:relay` explicitly uses the running Java server and checks native pairing, slot capacity and start commands. The other tests run locally. `expo export` validates the iOS JavaScript/Hermes bundle; it is not a signed iOS binary or a substitute for testing the device camera and motion sensors.

Metro watches the parent directory to share the WebSocket client and game code. Keep `mobile/` inside this repository. Run EAS builds here so the repository's shared files are included.

## App Store

See [APP-STORE.md](APP-STORE.md) for signing, TestFlight, store metadata, review instructions, and remaining device checks.

App identity: `com.emirhansimsek.spellscast` (change before the first store submission if needed).
EAS project: https://expo.dev/accounts/emirhansimsek_lightning/projects/spellscast

No Apple signing credentials are stored in this repository.
