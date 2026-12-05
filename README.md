# TapPilot — supervised test build

Private Android helper that taps Fleetlary's `Start Tour` once per offer and plays a sound only when the accepted screen appears afterwards. Built to [the implementation plan](implementation-plan/TapPilot_Implementation_Plan.md); see [Device_Validation.md](implementation-plan/Device_Validation.md) for what is and isn't proven.

**This is a test build, not the validated release.** It has not yet been run against the real Fleetlery app.

## APKs (`dist/`, debug-signed on this Mac)

| File | Install on phone? | What it is |
|---|---|---|
| `TapPilot-fleetlary.apk` | **Yes** | Real helper. Only watches `com.fleetlery.driver`. No setup needed. |
| `TapPilot-demo.apk` | Optional | Same app, only watches the Test Offers app. Use it to rehearse. |
| `TestOffers-fixture.apk` | Optional (with demo) | Fake offer app: waiting → offer → accepted/lost, and it counts taps. |

Every APK can be installed alongside the others. None requests any permissions, including internet access.

## Install (Pixel 8 Pro)

1. Copy the APK(s) to the phone (USB, Drive or email) and open them. Allow "install unknown apps" for the app you opened them from. If Play Protect warns you, choose **Install anyway**.
   With USB debugging enabled you can install from this Mac instead:
   ```bash
   ~/Library/Android/sdk/platform-tools/adb install -r dist/TapPilot-fleetlary.apk
   ```
2. Open TapPilot and tap **Accessibility settings**. Go to **Downloaded apps › TapPilot** and turn it on.
   If Android says **Restricted setting**: go back to TapPilot, tap **App info (restricted settings)**, then **⋮ › Allow restricted settings**, and try again.
3. On the TapPilot screen, check that **Service** says `connected` and **Target app** shows a version. If it says `not installed`, the package `com.fleetlery.driver` is wrong; stop and tell me.

## No setup needed

The Fleetlery build already knows the waiting screen text **"Ready-to-start tours will appear here"** (from your screenshot). TapPilot uses it to tell one offer from the next.

- The accepted-screen text isn't known yet, so instead of a "confirmed" chime you hear a short **beep** when a tap was sent. Send a screenshot of the screen after accepting a tour and I'll add the chime.
- If TapPilot says it **can't read the waiting text**, Android can't see that text as real text. Send me the log.
- **Advanced (optional):** the old "watch one offer" setup is still in the app under *Advanced*, for when Fleetlery's screens change. **Reset to built-in profile** undoes it.

## Daily use

1. Stationary: test the sounds with your earphones (media volume).
2. Set the screen timeout long enough (or keep the phone charging), keep the phone unlocked, and keep Fleetlary visible.
3. Tap **Turn Auto-Accept ON**, then open Fleetlery. The status goes `ON — looking for the waiting screen` → **`READY — will tap Start Tour`**. An offer already on screen when you turn ON is not tapped; wait for the next.
4. What you'll hear, about 3 s after each tap:
   - rising two-note chime: the accepted label appeared after the tap (**confirmed**);
   - two low beeps: the lost-offer label appeared;
   - one short beep: tapped, but TapPilot can't confirm you got the tour (always the case until the accepted text is added).
5. After a tap, TapPilot won't tap again until Fleetlary shows the waiting screen again.
6. Screen off or locked, Fleetlary update, or service restart → **PAUSED/OFF**. Turn it back on while stationary.

**Two ways to tap, one tap per offer.** Normally TapPilot presses the Start Tour button directly. If Fleetlary's button offers no way to be pressed directly, it falls back to a single short screen tap at the center of the "Start Tour" text. First it re-checks the text is still there, inside Fleetlary, and not covered. It never tries both on the same offer. Setup shows which one Fleetlary needs: `TEXT:0` (button tap) or `TEXT:G` (screen tap at the text). A screen tap being delivered is not treated as success; only the accepted label is.

TapPilot never swipes, never uses fixed or remembered coordinates, never retries a tap, and never acts when Fleetlary is hidden or covered.

## Rehearse with the demo (optional)

Install `TapPilot-demo.apk` and `TestOffers-fixture.apk`, and enable **TapPilot Demo** in Accessibility. It needs no setup either. Turn it ON, open Test Offers, and tick **Repeat automatically**. The Test Offers counter shows taps and DUPLICATES; duplicates must stay 0. 

## Build

Requires JDK 17 (Android Studio's bundled one works) and the Android SDK (compile SDK 34). Toolchain: AGP 8.2.2, Gradle 8.2, Kotlin 1.9.22, minSdk 30.

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :core:test :app:lintFleetlaryDebug :app:assembleFleetlaryDebug :app:assembleDemoDebug :fixture:assembleDebug
```

The Fleetlary package comes from `fleetlary-profile.properties`; the build refuses a missing or invented package. Updates must be signed with the same key: keep `~/.android/debug.keystore` on this Mac, or move to a private release key before long-term use.
