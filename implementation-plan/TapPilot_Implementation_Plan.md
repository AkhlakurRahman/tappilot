# TapPilot
## Private Fleetlary Tour Auto-Accept Helper - Detailed Android Implementation Plan v1.0

**Project name:** **TapPilot**

**Purpose:** Build a private, sideloaded Android helper that watches only the Fleetlary app and automatically activates the **Start Tour** control as soon as it appears. The helper must not inspect or interact with unrelated apps, must not use OCR/image recognition, and must give an audible confirmation so the rider does not need to keep checking the screen while cycling.

> **Safety goal:** the helper is intended to reduce the need to look at or tap the phone while riding. Testing, troubleshooting, configuration, and manual interaction must be done while stationary.

> **Naming note:** TapPilot is a private personal helper name and must not imply that it is an official Fleetlary product or endorsed by Fleetlary.

---

## 0. Product identity

**Name:** TapPilot

**Tagline:** *See the tour. Tap it. Ping you.*

The name is intentionally short, modern, and generic enough not to look like an official Fleetlary product. The app icon should be a simple abstract tap/radar mark, not Fleetlary branding.

## 1. Scope

### In scope for v1

- Android app written in **Kotlin**.
- Private APK; no Play Store publication required.
- Uses an `AccessibilityService` to observe Fleetlary UI changes.
- Watches **only the exact Fleetlary package name**.
- Primary detection: identify the actual **Start Tour** UI element and activate it.
- Fallback detection: identify visible accessibility text equal to **Start Tour**, find its clickable parent or tap the center of that text node.
- Works when Fleetlary is full-screen.
- Supports Fleetlary in Android split-screen/multi-window when its window remains visible.
- Local audible notification after acceptance/confirmation.
- Optional failure sound when a known rejection message appears.
- Local, minimal diagnostic counters only.
- Master ON/OFF control.

### Explicitly out of scope for v1

- OCR.
- Screenshot analysis.
- Black-button/color detection.
- Hard-coded screen coordinates.
- Reading notifications from Fleetlary.
- Root access.
- VPN/proxy/network interception.
- Overlay windows that cover other apps.
- Auto-unlocking a securely locked phone.
- Interacting with WhatsApp, Chrome, ChatGPT, or any app other than Fleetlary.
- Sending any order information to the internet.

---

## 2. Recommended operating mode

The most reliable operating configuration is:

```text
Phone unlocked
    +
Screen awake
    +
Low brightness (roughly 10-25%)
    +
Fleetlary visible full-screen
    +
Auto-Accept service enabled
    +
Earphones connected for the confirmation sound
```

Split-screen is also supported if Fleetlary remains visible. When Fleetlary is completely minimized behind another full-screen app, v1 should **not** attempt to interact with an invisible window unless Android still exposes that Fleetlary window as interactive. Do not build unsafe workarounds that switch apps unexpectedly.

Brightness does **not** affect the accessibility-based detector because the helper is reading Android UI metadata, not pixels from the screen.

---

## 3. Security model - non-negotiable requirements

The helper should be deliberately narrow.

### 3.1 Exact package allow-list

Create one compile-time/config constant:

```kotlin
const val TARGET_PACKAGE = "REPLACE_WITH_REAL_FLEETLARY_PACKAGE"
```

Every event, window, node, and gesture must pass an exact package-name check before any action is allowed.

### 3.2 Restrict the AccessibilityService itself

The accessibility-service XML should specify Fleetlary's package in `packageNames` once the real package name is known. This reduces events delivered from other apps.

Still perform a second package check in Kotlin. Do not rely only on XML configuration.

### 3.3 No network access

Do **not** request the `INTERNET` permission.

The APK should contain no analytics SDK, crash-reporting SDK, ad SDK, remote config, or telemetry.

### 3.4 No unnecessary permissions

Do not request:

- Contacts
- SMS
- Call logs
- Location
- Camera
- Microphone
- Storage/media access
- Draw-over-other-apps
- Device administrator
- VPN
- Root/Shizuku

Expected permissions/features are limited to the AccessibilityService binding and, on Android 13+, notification permission if local notifications are used.

### 3.5 No broad global actions

The service must never press Home, Back, Recents, unlock the phone, open WhatsApp, launch arbitrary apps, or perform gestures on windows whose package is not Fleetlary.

### 3.6 Minimal local logs

Store only information such as:

```text
2026-09-26 14:02:03 - Start Tour detected
2026-09-26 14:02:03 - Click method: ACTION_CLICK
2026-09-26 14:02:05 - Confirmation: likely accepted
```

Do not store customer names, addresses, order contents, screenshots, or full accessibility-tree dumps in normal mode.

Use a small rolling history, for example the last 50 events.

---

## 4. Suggested project architecture

```text
app/
  src/main/
    java/.../
      MainActivity.kt
      AutoAcceptAccessibilityService.kt
      TargetProfile.kt
      StartTourDetector.kt
      ActionExecutor.kt
      AcceptanceVerifier.kt
      SoundNotifier.kt
      LocalEventLog.kt
      AppPreferences.kt
    res/
      xml/accessibility_service_config.xml
      values/strings.xml
      drawable/...
    AndroidManifest.xml
```

### Component responsibilities

**`MainActivity.kt`**
- Shows service state: Active / Inactive.
- Button to open Android Accessibility settings.
- Notification-permission status.
- Master Auto-Accept enabled toggle.
- Test confirmation sound button.
- Last action time and small action count.
- Does not need to stay open during a shift.

**`TargetProfile.kt`**
- Contains Fleetlary package name.
- Exact target text: `Start Tour`.
- Optional known Fleetlary view IDs discovered during testing.
- Optional rejection texts.
- Optional success texts if a reliable post-accept message/state is discovered.

**`AutoAcceptAccessibilityService.kt`**
- Receives accessibility events.
- Filters all events to Fleetlary.
- Retrieves the Fleetlary window/root.
- Calls the detector.
- Applies debounce/deduplication.
- Calls `ActionExecutor` when a valid target is found.
- Starts the short post-click verification window.

**`StartTourDetector.kt`**
- Implements the two allowed detection strategies only.

**`ActionExecutor.kt`**
- Executes `ACTION_CLICK` on the node when possible.
- If text exists but the node/parent is not clickable, dispatches an accessibility gesture to the center of the verified Fleetlary text node bounds.
- Never taps a static coordinate.

**`AcceptanceVerifier.kt`**
- Watches the Fleetlary UI for a short period after the click.
- Detects known rejection messages.
- Detects configured success state when available.
- Otherwise uses a conservative transition heuristic and clearly distinguishes it in logs.

**`SoundNotifier.kt`**
- Plays short local sounds through Android's notification/audio path.
- Must work with Bluetooth/wired earphones when connected.
- No speech/TTS required in v1.

---

## 5. Accessibility configuration

Create `res/xml/accessibility_service_config.xml` along these lines:

```xml
<?xml version="1.0" encoding="utf-8"?>
<accessibility-service
    xmlns:android="http://schemas.android.com/apk/res/android"
    android:accessibilityEventTypes="typeWindowContentChanged|typeWindowStateChanged|typeWindowsChanged"
    android:accessibilityFeedbackType="feedbackGeneric"
    android:canRetrieveWindowContent="true"
    android:notificationTimeout="0"
    android:accessibilityFlags="flagReportViewIds|flagRetrieveInteractiveWindows"
    android:packageNames="REPLACE_WITH_REAL_FLEETLARY_PACKAGE"
    android:description="@string/accessibility_service_description" />
```

Manifest service declaration:

```xml
<service
    android:name=".AutoAcceptAccessibilityService"
    android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE"
    android:exported="false">

    <intent-filter>
        <action android:name="android.accessibilityservice.AccessibilityService" />
    </intent-filter>

    <meta-data
        android:name="android.accessibilityservice"
        android:resource="@xml/accessibility_service_config" />
</service>
```

Do not make the service exported to other apps.

---

## 6. Detection pipeline

The app should respond to accessibility events instead of continuously polling the screen.

### Gate 0 - global safety checks

Before doing anything:

```text
Auto-Accept enabled?
    NO -> return

Event/window belongs to TARGET_PACKAGE?
    NO -> return

Screen/window accessible?
    NO -> return

Debounce lock active?
    YES -> return
```

### Method 1 - UI element detection

This is the preferred method.

Search in this order:

1. Known Fleetlary resource/view IDs, if discovered.
2. Nodes whose normalized visible text is exactly `Start Tour` and whose class/role looks like a button.
3. A `Start Tour` node with a clickable ancestor.

Normalization should be conservative:

```kotlin
fun normalize(text: CharSequence?): String =
    text?.toString()?.trim()?.replace(Regex("\\s+"), " ") ?: ""
```

Require:

```text
normalize(node.text).equals("Start Tour", ignoreCase = true)
```

Prefer exact equality over broad `contains()` matching.

If the matching node itself is clickable:

```kotlin
node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
```

If not, walk up a small number of parents and click the first valid clickable ancestor whose root still belongs to Fleetlary.

### Method 2 - Start Tour text-bound fallback

If the text node exists but neither it nor its parents expose a clickable action:

1. Confirm the node text is exactly `Start Tour`.
2. Confirm the node/window/root package is Fleetlary.
3. Read the text node's bounds in screen coordinates.
4. Validate the bounds are non-empty and inside the current display.
5. Tap the center using `dispatchGesture()`.

Pseudo-code:

```kotlin
val rect = Rect()
node.getBoundsInScreen(rect)

if (rect.width() > 0 && rect.height() > 0 && belongsToFleetlary(node)) {
    val x = rect.centerX().toFloat()
    val y = rect.centerY().toFloat()
    dispatchSingleTap(x, y)
}
```

This is **not** a fixed-coordinate tap. The position is calculated from the actual `Start Tour` text node each time.

### What not to do

Do not add a third fallback silently. If both allowed methods fail, log `Target detected but not actionable` or `Start Tour not accessible`, then do nothing. This fail-closed behavior is safer than tapping random places.

---

## 7. Full-screen and split-screen handling

### Full-screen

Use `rootInActiveWindow` first when Fleetlary is the active app.

### Split-screen

Request `flagRetrieveInteractiveWindows` and examine `AccessibilityService.windows`.

For each window:

1. Get its root.
2. Read `root.packageName`.
3. Ignore immediately unless package name exactly matches `TARGET_PACKAGE`.
4. Run the two-method detector only on that Fleetlary root.

Never inspect or act on the WhatsApp half of the split-screen.

---

## 8. Deduplication and click safety

Android may emit several accessibility events for one UI update. The helper must avoid clicking the same control repeatedly.

Use a small action lock such as:

```text
CLICK_COOLDOWN_MS = 750 to 1200 ms
```

Recommended implementation:

- Store timestamp of last successful action dispatch.
- Store a small fingerprint based on target text + bounds + window ID if available.
- Ignore an identical fingerprint during the cooldown.
- Release immediately when the `Start Tour` node disappears and a new distinct target later appears.

Do not use an excessive multi-second cooldown that could block a legitimately new order.

---

## 9. Acceptance confirmation and sound design

A successful **Android click call** is not automatically proof that Fleetlary's server awarded the order. The helper must keep those concepts separate.

### State machine

```text
IDLE
  -> TARGET_FOUND
  -> ACTION_SENT
  -> CONFIRMED_ACCEPTED
     or REJECTED
     or UNKNOWN/TIMEOUT
```

### Recommended sound behavior

- **Confirmed accepted:** one short, pleasant chime.
- **Known rejected/already taken:** two short lower beeps.
- **Unknown:** optional quiet tick, disabled by default.

This avoids telling the rider "accepted" when Android merely sent a tap.

### Rejection detection

Configure exact/normalized text patterns observed in Fleetlary, for example:

```text
already taken by another rider
order already taken
not available anymore
```

Do not guess these strings permanently. During supervised testing, copy the actual wording Fleetlary displays and add it to `TargetProfile.kt`.

### Success detection

Best option: after one successful supervised order, identify a stable post-accept UI element/text and store it as a success selector.

If no explicit success text exists, v1 may use a conservative fallback:

1. `Start Tour` disappears after the click.
2. No configured rejection text appears during a short observation window (for example 1.0-2.0 seconds).
3. Fleetlary remains the target app/window and transitions away from the offer card.

Label this internally as `LIKELY_ACCEPTED`, not mathematically guaranteed.

The implementation should make it easy to replace the heuristic with an exact Fleetlary success selector later.

---

## 10. Notification/audio implementation

Create a dedicated Android notification channel for visible status notifications, and use a short local confirmation sound for immediate earphone feedback. For example:

```text
Channel ID: fleetlary_autoaccept_events
Name: TapPilot
Importance: HIGH or DEFAULT
Purpose: local acceptance/rejection sounds only
```

On Android 13+, request `POST_NOTIFICATIONS` at runtime if visible notifications are used.

Requirements:

- Notification text should contain no customer/order information.
- Example: `Tour accepted automatically`.
- Auto-cancel notification.
- No vibration by default while riding unless the user explicitly enables it.
- For the immediate confirmation ping, prefer a bundled local sound played with Android audio attributes appropriate for sonification/media so connected Bluetooth/wired earphones can receive it according to normal Android routing.
- The visible notification is secondary; it should not be the only feedback mechanism.
- Include a **Test Sound** button in the helper app and require the user to test with the exact earphones used during work.
- Respect system volume/DND behavior rather than trying to bypass it.

Use a short bundled sound resource, ideally well under one second and clearly distinct from the failure tone.

---

## 11. Main screen UI

Keep the helper interface extremely small.

Suggested layout:

```text
TapPilot

Service             ACTIVE
Auto-Accept         [ ON ]
Fleetlary target    Configured
Notifications       Allowed

[ Open Accessibility Settings ]
[ Test Success Sound ]

Last action: 14:02:03
Accepted/likely accepted today: 8
Rejected detected today: 1

[ Clear local log ]
```

Important: the ON/OFF toggle should control whether the service is allowed to perform actions. Accessibility can remain enabled while Auto-Accept is disabled.

---

## 12. Discover the real Fleetlary package name

With Fleetlary open on the phone and USB debugging enabled, use ADB.

Possible commands:

```bash
adb shell pm list packages | grep -i fleet
```

or:

```bash
adb shell dumpsys activity activities | grep -i mResumedActivity
```

On Windows PowerShell/CMD, replace `grep` with `findstr` if necessary.

Then replace:

```text
REPLACE_WITH_REAL_FLEETLARY_PACKAGE
```

in both `TargetProfile.kt` and `accessibility_service_config.xml`.

Do not ship the build until this is exact.

---

## 13. Inspect whether Start Tour is exposed

While a `Start Tour` offer is visibly on screen and the bicycle is stationary, run:

```bash
adb shell uiautomator dump /sdcard/fleetlary-window.xml
adb pull /sdcard/fleetlary-window.xml
```

Search the pulled XML for:

```text
Start Tour
```

Useful findings:

- `text="Start Tour"`
- `resource-id="..."`
- `class="android.widget.Button"`
- `clickable="true"`
- node bounds

If a stable `resource-id` exists, place it in `TargetProfile.kt` and make it Method 1's first choice.

If only text/bounds are available, Method 2 remains viable.

---

## 14. Installation workflow

### Build

Recommended local toolchain:

- Android Studio or command-line Android SDK
- JDK 17
- Gradle wrapper committed to the project
- Kotlin

Build debug APK:

```bash
./gradlew assembleDebug
```

Expected APK location:

```text
app/build/outputs/apk/debug/app-debug.apk
```

### Install with ADB

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or copy the APK to the phone, open it, and allow installation from that trusted file source when Android asks.

### First-time phone setup

1. Install the APK.
2. Open **TapPilot**.
3. Grant notification permission when requested.
4. Press **Open Accessibility Settings**.
5. Enable the TapPilot accessibility service.
6. Return to the helper.
7. Confirm `Service: ACTIVE`.
8. Press **Test Success Sound** while earphones are connected.
9. Turn **Auto-Accept ON**.
10. Open Fleetlary.
11. Test the first real order while stationary and watching the screen.

---

## 15. Day-one supervised validation

Do not begin by trusting it while moving. Validate it stationary first.

### Test A - no order

- Fleetlary waiting screen visible.
- Leave for several minutes.
- Expected: zero taps, zero sounds.

### Test B - Start Tour appears

- Observe one offer while stationary.
- Expected: automatic click without touching the phone.
- Check local log shows which method was used.

### Test C - duplicate accessibility events

- Expected: one click only.

### Test D - rejection case

If possible, observe a case where Fleetlary says another rider already took the order.

- Copy the exact rejection wording into the configured rejection list.
- Expected: no success chime; failure double-beep.

### Test E - successful acceptance

- Observe the screen after a confirmed accepted order.
- Identify stable success text or screen state.
- Add it to the success selector if available.
- Re-test the sound.

### Test F - other app full-screen

- Open WhatsApp full-screen.
- Expected: helper performs **no tap at all** in WhatsApp.

### Test G - split-screen

- Put Fleetlary in one half and another app in the other half.
- Expected: the helper inspects/actions only the Fleetlary root/window.

### Test H - service disabled

- Auto-Accept OFF.
- Expected: no automatic action even when Start Tour appears.

---

## 16. Reliability acceptance criteria before riding with it

Do not consider v1 ready until all are true:

- At least 10 stationary offer tests with no unintended taps.
- No action on any non-Fleetlary window.
- Correct handling of duplicate UI events.
- Success/failure sound tested through the actual earphones used during work.
- Service can be disabled instantly from the helper app.
- No network permission in the final manifest.
- No OCR/image/screenshot code exists in the project.
- No static screen-coordinate taps exist in the project.
- App remains functional after screen rotation or split-screen resize because coordinates come from the live text node.

---

## 17. Failure behavior

The app should **fail closed**.

If it cannot confidently find `Start Tour` using one of the two approved methods:

```text
Do nothing.
Log the failure locally.
Do not guess.
Do not tap a fallback coordinate.
```

If Fleetlary changes its UI in a future update, this behavior prevents the helper from tapping unrelated controls.

---

## 18. Recommended coding details

### Event handling

Listen primarily for:

- `TYPE_WINDOW_CONTENT_CHANGED`
- `TYPE_WINDOW_STATE_CHANGED`
- `TYPE_WINDOWS_CHANGED`

Keep the event callback fast. Do not sleep/block the accessibility thread.

### Node lifecycle

Accessibility nodes can become stale quickly. Read, validate, act, and release references promptly. Re-fetch the current root when needed instead of caching UI nodes for long periods.

### Concurrency

Use a single serialized action pipeline (for example a `Mutex`, atomic flag, or single-thread coroutine dispatcher) so two simultaneous events cannot send two taps.

### Preferences

Store only:

- Auto-Accept enabled boolean
- sound enabled boolean
- optional vibration boolean
- counters/timestamps

No sensitive order details.

### Build variants

A debug build can expose extra logs during development. The release/private build should disable verbose tree logging.

---

## 19. Suggested constants

```kotlin
object TargetProfile {
    const val TARGET_PACKAGE = "REPLACE_WITH_REAL_FLEETLARY_PACKAGE"
    const val START_TOUR_TEXT = "Start Tour"

    val START_TOUR_VIEW_IDS = listOf<String>(
        // Fill only after inspecting the real UI.
    )

    val REJECTION_TEXTS = listOf(
        // Replace/add exact Fleetlary wording after supervised testing.
        "already taken by another rider"
    )

    val SUCCESS_TEXTS = listOf<String>(
        // Add exact stable post-accept wording if Fleetlary exposes one.
    )

    const val CLICK_COOLDOWN_MS = 900L
    const val CONFIRMATION_WINDOW_MS = 1800L
}
```

---

## 20. Ready-to-paste Codex build prompt

Paste the following into Codex from the root of an empty Android project/workspace:

```text
Build a private Android Kotlin app called "TapPilot".

Goal:
The app is a local helper for one specific app, Fleetlary. When Fleetlary is visibly showing a control whose exact text is "Start Tour", automatically activate it as quickly as possible using Android Accessibility APIs. The helper must be narrow and secure and must never interact with unrelated apps.

Non-negotiable security rules:
1. The code must have one exact TARGET_PACKAGE constant for Fleetlary. Use a placeholder until I give you the real package name.
2. Configure the AccessibilityService XML packageNames to that package and ALSO validate the package in Kotlin before reading or acting on any root/window/node.
3. Do not request INTERNET permission.
4. Do not add analytics, crash reporting, telemetry, remote config, ads, WebView, cloud APIs, or network libraries.
5. Do not request location, contacts, SMS, phone, camera, microphone, storage, overlay, VPN, device-admin, root, or Shizuku permissions.
6. Never perform Home/Back/Recents/unlock/global navigation actions.
7. Never tap any window whose root package is not TARGET_PACKAGE.
8. Do not implement OCR, screenshots, image recognition, black-button detection, or fixed screen coordinates.
9. Fail closed: if the two approved detection methods cannot confidently find the target, do nothing.

Detection methods, in priority order:
METHOD 1 - UI element:
- On Fleetlary accessibility events, search the Fleetlary root for known configured resource IDs first.
- Then find nodes whose normalized text equals "Start Tour" case-insensitively.
- If a matching node is clickable, call ACTION_CLICK.
- If not clickable, walk up a limited parent chain and click the first clickable ancestor, but only after re-validating the target package.

METHOD 2 - text bounds:
- If an accessibility text node exactly matching "Start Tour" exists but there is no clickable node/ancestor, get that live node's boundsInScreen and dispatch a single tap gesture at the center.
- This must use the current node's bounds, not a hard-coded coordinate.
- Validate package name and non-empty bounds immediately before dispatching.

Accessibility events:
- Handle TYPE_WINDOW_CONTENT_CHANGED, TYPE_WINDOW_STATE_CHANGED, and TYPE_WINDOWS_CHANGED.
- Set canRetrieveWindowContent=true.
- Request flagReportViewIds and flagRetrieveInteractiveWindows.
- Support normal full-screen Fleetlary and split-screen by iterating interactive windows and processing only a root whose packageName exactly equals TARGET_PACKAGE.

Deduplication:
- Accessibility may send several events for one offer. Implement a serialized action pipeline and around a 900 ms cooldown/fingerprint so one Start Tour control is clicked once.
- Do not use a long cooldown that unnecessarily blocks a new offer.

Acceptance verification and sound:
- Keep Android click success separate from server/order success.
- After ACTION_CLICK/gesture dispatch, watch Fleetlary for up to about 1.8 seconds.
- Add configurable lists of rejection texts and success texts in TargetProfile.kt.
- If a configured rejection text appears, classify REJECTED and play a short two-beep failure sound.
- If a configured success selector appears, classify CONFIRMED_ACCEPTED and play one short success chime.
- If no explicit success selector has been configured yet, allow a conservative LIKELY_ACCEPTED state only when Start Tour disappears, no rejection text appears during the observation window, and Fleetlary has transitioned away from the offer control. Make the log label clear that this is heuristic.
- Post a local notification such as "Tour accepted automatically" only for CONFIRMED_ACCEPTED or the explicitly enabled LIKELY_ACCEPTED mode.
- Ask for POST_NOTIFICATIONS on Android versions that require it.
- Add a Test Success Sound button. Notification text must contain no customer/order information.

MainActivity:
Create a simple, clean screen showing:
- Accessibility service Active/Inactive
- Auto-Accept master toggle
- Target configured/not configured
- Notification permission status
- Button to open Accessibility settings
- Button to test success sound
- Last action timestamp
- small accepted/rejected counters
- clear local log button

Logging/privacy:
- Keep a rolling local log of at most 50 technical events.
- Never store screenshots, full accessibility trees, customer names, addresses, order items, or other order details.
- Debug-only logs may include node class/resource ID for the matched Start Tour node, but release/private mode should be minimal.

Project quality:
- Kotlin.
- Use a current Android Gradle Plugin and JDK 17-compatible project.
- Keep architecture simple: MainActivity, AutoAcceptAccessibilityService, TargetProfile, StartTourDetector, ActionExecutor, AcceptanceVerifier, SoundNotifier, LocalEventLog, AppPreferences.
- Add unit tests for text normalization, exact-match logic, cooldown logic, and confirmation-state transitions.
- Add comments explaining security boundaries.
- Include a README with exact build, ADB install, package-name discovery, uiautomator inspection, accessibility enablement, notification permission, stationary test plan, and uninstall/disable steps.

Do not invent the Fleetlary package name or resource ID. Put obvious TODO placeholders and tell me exactly what value I need to collect from my phone.

When finished, run the Gradle tests/build, fix errors, and give me:
1. the project tree,
2. the exact files created,
3. build command,
4. APK output path,
5. the two TODO values I need to collect first (real package name and, if available, Start Tour resource ID),
6. a short stationary test checklist.
```

---

## 21. Daily use checklist

Before starting a shift:

```text
[ ] Phone sufficiently charged / power source available
[ ] Fleetlary helper service Active
[ ] Auto-Accept ON
[ ] Earphones connected
[ ] Test sound heard in earphones
[ ] Fleetlary visible
[ ] Screen awake
[ ] Brightness low enough to save battery but readable when stopped
```

While riding:

- Let the sound tell you the result.
- Do not troubleshoot, read logs, or manually race the button while the bicycle is moving.
- If the expected sound does not occur, stop somewhere safe before checking the phone.

After the shift:

```text
[ ] Auto-Accept OFF
[ ] Optionally disable AccessibilityService if not needed
[ ] Restore normal brightness/screen timeout
```

---

## 22. Final design decision

For v1, keep it intentionally simple:

```text
Fleetlary accessibility event
        |
        v
Exact target-package gate
        |
        v
Method 1: clickable UI element
        |
      fail
        v
Method 2: exact "Start Tour" text bounds
        |
        v
One action only + deduplication
        |
        v
Short acceptance/rejection observation
        |
        v
Earphone sound + local minimal log
```

This design gives the best combination of speed, low complexity, privacy, and protection against accidental interaction with other apps.


---

## 23. One-rule operational principle

TapPilot exists to remove a reason to touch or stare at the phone while cycling. If TapPilot ever behaves unexpectedly, the correct response is **not** to troubleshoot while moving: stop safely, switch Auto-Accept OFF, and inspect the log only when stationary.
