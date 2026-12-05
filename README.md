# TapPilot

A private Android accessibility helper for a delivery courier. It watches one app, the Fleetlery driver app. When a new tour offer appears, TapPilot presses that app's **Start tour** button once and plays a short local sound saying what it can prove about the result.

The goal is safety and less phone handling. A courier on a bike should not have to look at and tap the phone for every offer.

> **Status: supervised test build.** The logic is unit-tested and has been run against a synthetic test app on an Android 14 emulator. It has **not** yet been validated against real Fleetlery offers on the target phone (Pixel 8 Pro). See [Device_Validation.md](implementation-plan/Device_Validation.md) for exactly what is and is not proven.

## What it does

TapPilot follows the courier's real working cycle:

| Fleetlery screen | What TapPilot does |
|---|---|
| Waiting: *"Ready-to-start tours will appear here"* (map view or full sheet) | Shown as **READY**. It re-arms only after it sees this text alone on two complete screen reads at least 300 ms apart. |
| Offer: *"Available tours"* card with **Start tour** | Taps **Start tour** once, then checks the result for 3 s. |
| On tour: *"Slide when arrived"* (map view or expanded sheet) | Shown as **ON TOUR**. Taps nothing, however long the delivery takes. |
| Waiting screen again after the delivery | Returns to **READY** by itself and handles the next offer. |

Sounds after a tap:

- **Rising chime:** the in-tour screen newly appeared after the tap (acceptance confirmed).
- **Short beep:** a tap was sent, but acceptance could not be confirmed.
- **Two low beeps:** a lost-offer screen appeared. This needs a lost-offer label, and none has been observed yet.

## Design principles

The helper is only useful if it can be trusted. A missed offer is acceptable. A double tap, a tap in the wrong app, or a false "accepted" sound is not.

- **One action per offer.** A latch is set before Android is called. There are no retries and no cooldown timers. Only a validated waiting-screen boundary allows the next tap.
- **Truthful feedback.** Success requires a success label that newly appears after the tap. A delivered click, a vanished button or a timeout is reported as *unverified*, never as success. Conflicting evidence is also *unverified*.
- **Strict app isolation.** TapPilot reads and acts only inside the visible, unobscured Fleetlery window, using fresh accessibility nodes. It uses no fixed coordinates, swipes, global actions, overlays, OCR or screenshots. The target package is fixed at build time.
- **Private by construction.** There is no `INTERNET` permission, analytics or network code. TapPilot never stores or logs screen text, customer names, addresses or order details. Its log holds at most 50 technical codes.
- **Off by default.** A service restart, screen lock or Fleetlery update pauses or disarms TapPilot. Turning it back on is an explicit action, done while stationary.

## Architecture

```
core/     Pure Kotlin, no Android types, JUnit-tested
  OfferController   serialized state machine: DISARMED → WAITING_FOR_BASELINE → READY → VERIFYING → LATCHED / PAUSED
  TargetChooser     picks exactly one valid Start tour target or refuses (ambiguous, hidden, obscured, disabled)
  Selector          exact, whitespace- and case-normalized label matching (no substrings, no fuzzy matching)
  Calibration, SetupRecorder, EventHistory

app/      Android adapter
  AutoAcceptAccessibilityService   event coalescing, lifecycle, single dispatch, verification refreshes
  TargetScanner                    bounded traversal (1,500 nodes / 300 ms) of the target window only
  MainActivity, SoundNotifier, Store
  flavors: fleetlary (com.fleetlery.driver only) and demo (synthetic fixture only)

fixture/  "Test Offers" app: simulates waiting, offer, accepted and lost screens and counts taps and duplicates
```

Accessibility events are used only as triggers. Each trigger leads to one coalesced, bounded scan, and the scan result becomes a small boolean `Observation` for the pure state machine. The state machine returns effects (`Attempt`, `Report`) tagged with a session generation and an attempt ID, so late callbacks from an old session are ignored.

The Start tour action is a node `ACTION_CLICK`. If Fleetlery's button has no click action, TapPilot falls back to one short tap at the center of the text's current bounds. Those bounds are re-read just before the tap, and only one method is ever used for an offer.

## Testing

- **Unit tests (`core/`):** latch under 100-event storms, the baseline requirement, no retry after a failed dispatch, old or conflicting evidence, stale tokens after OFF or pause, 100 consecutive synthetic offers, and a full delivery cycle. In that cycle, 30 minutes on tour, background navigation and a stray *Start tour* never cause a tap, and only the waiting screen re-arms.
- **Emulator with the fixture app (Android 14):** 24 automatic offers with exactly one tap each and 0 duplicates. Event-to-tap latency was 78–169 ms. Locking the screen while armed paused TapPilot, and it sent no taps afterwards. See the validation notes.
- **Not yet done:** real Fleetlery offers, split-screen, real audio routing and a one-hour stationary session on the Pixel 8 Pro.

## Build

Requires JDK 17 and the Android SDK (platform 34). Toolchain: AGP 8.2.2, Gradle 8.2, Kotlin 1.9.22, minSdk 30, compile/target SDK 34.

```bash
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
export JAVA_HOME=/path/to/jdk-17
./gradlew :core:test :app:lintFleetlaryDebug :app:assembleFleetlaryDebug :app:assembleDemoDebug :fixture:assembleDebug
```

The APKs are written to `app/build/outputs/apk/{fleetlary,demo}/debug/` and `fixture/build/outputs/apk/debug/`. The Fleetlery screen labels come from [`fleetlary-profile.properties`](fleetlary-profile.properties). The build refuses to run with a missing package or a missing waiting label.

## Install and daily use (Pixel 8 Pro)

1. Install `app-fleetlary-debug.apk`, for example with `adb install -r`. Open TapPilot and tap **Accessibility settings**, then **Downloaded apps › TapPilot**, and turn it on. If Android says *Restricted setting*, open **App info › ⋮ › Allow restricted settings** and try again.
2. Check that **Service** shows `connected` and **Target app** shows a version.
3. Before the shift, while stationary, test the sounds with your earphones. Set a long screen timeout, keep the phone unlocked and keep Fleetlery visible.
4. Tap **Turn Auto-Accept ON**, then open Fleetlery. The status goes from *looking for the waiting screen* to **READY**. An offer that is already on screen when you turn TapPilot on is not tapped.
5. Between deliveries TapPilot shows **ON TOUR** and re-arms by itself on the waiting screen. If the screen turns off or locks, it shows **PAUSED**. Turn it on again only when you have stopped.

Never handle the phone while riding. All setup, testing and troubleshooting happen while stationary.

## Rehearse with the demo

Install `app-demo-debug.apk` and `fixture-debug.apk`, then enable **TapPilot Demo** in Accessibility. Turn it on, open **Test Offers** and tick **Repeat automatically**. The tap counter shows taps and duplicates; duplicates must stay at 0.

## Documents

- [Implementation plan v1.1](implementation-plan/TapPilot_Implementation_Plan.md): the specification and its evidence gates
- [Device validation](implementation-plan/Device_Validation.md): measured results, failures and open gates
- [Plan review](implementation-plan/REVIEW.md): why the v1.0 design was changed
- `TapPilot_User_Guide.pdf` is the superseded v1.0 guide and is kept for history only.

## Disclaimer

This is a personal project. It is not affiliated with or endorsed by Fleetlery. Fleetlery's terms of service on automated acceptance have not been verified, so anyone using this kind of tool takes on that account risk.
