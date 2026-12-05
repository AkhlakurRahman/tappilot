# TapPilot Implementation Plan

## Private Fleetlary tour helper — v1.1, reviewed 27 September 2026

**Goal:** Reduce phone checking and manual tapping while cycling by activating Fleetlary's visible `Start Tour` control once per offer and providing trustworthy local audio about the result.

**Architecture:** A narrowly scoped Android AccessibilityService observes Fleetlary, converts its accessible UI into minimal observations, and sends them through one serialized state machine. Detection, action dispatch, result verification, and audio are separate components. No network, OCR, screenshots, global navigation, or interaction with unrelated app content.

**Tech stack:** Kotlin, Android SDK, Gradle wrapper, JUnit for pure logic and Android instrumentation for service integration. Preserve the original JDK 17 requirement by selecting and pinning a compatible Android Gradle Plugin/Gradle/Kotlin combination in Milestone 1; do not request an unspecified “latest” toolchain.

**Owner-confirmed setup:** Google Pixel 8 Pro. Tapping `Start Tour` immediately accepts an offered tour; no second confirmation screen is needed. The owner has no Android-version preference. Use the phone's installed stable Android release as the first validation target, recording its exact version/API level before choosing SDK settings; no OS change is required by this plan.

**Status:** Improved implementation roadmap; real-device feasibility is **not yet demonstrated**. The repository currently contains planning documents only. Unknown Fleetlary behavior is a prerequisite to measure, not something an implementation agent may invent.

> **For implementation agents:** Execute milestones in dependency order with the `executing-plans` skill, using checkbox steps and focused test-first changes. Do not move past an unmet evidence gate. This review authorizes documentation improvements, not live acceptance of tours or a change to the user's requirements.

**Document precedence:** This Markdown replaces the original v1.0 implementation instructions and build prompt. `TapPilot_User_Guide.pdf` remains a historical v1.0 guide; its gesture fallback, likely-accepted chime, cooldown advice, and readiness claims are superseded here. Update the guide against measured behavior before delivering an APK for use.

## 1. Assessment and definition of success

The original plan is a good statement of purpose, but insufficient as a release-ready build specification. Its biggest unknown is whether the real Fleetlary UI exposes enough information to both activate the right control and distinguish acceptance from an expired/lost offer. No amount of Android scaffolding resolves that uncertainty.

Successful v1 means all of the following:

- The configured Fleetlary app/version exposes the correct offer control and a tested action path.
- Each observed offer episode causes at most one action attempt, including event storms and slow server responses.
- Only a validated, newly observed Fleetlary success state produces the success chime. Sending a click or seeing a button disappear is insufficient.
- OFF, screen lock, hidden/ambiguous windows, incomplete observations, and unsupported profiles prevent actions.
- The actual phone, Fleetlary version/language, screen-awake arrangement, and earphones pass the stationary validation matrix.
- Measured local response time is fast enough for the observed offer lifetime. TapPilot cannot guarantee winning a competing offer or control Fleetlary/network latency.

### Approaches and recommendation

| Approach | Benefit | Limitation / disposition |
|---|---|---|
| Validated accessibility node action | Action is addressed to a Fleetlary node; simplest route consistent with app isolation | **Recommended v1.** Requires a suitable node or verified clickable ancestor. |
| Live text-bounds screen gesture | May work if text exists without a click action | Screen injection has a window-change race. **Deferred and disabled**, pending an explicit requirement decision. |
| Detection-only prototype | Proves selectors/events without committing a tour | **First milestone.** Useful for feasibility, but does not deliver the final auto-accept goal. |

If only pixels are exposed, the current no-OCR/no-screenshot constraints mean this approach is not viable. If text is exposed but no node action works, record that outcome and resolve the gesture trade-off before building further. Do not silently broaden scope.

## 2. Global constraints

- Private, sideloaded Android app named **TapPilot**; no Fleetlary branding or implied endorsement.
- One exact Fleetlary package allow-list, generated into service XML and runtime configuration from the same profile value.
- `Start Tour` comparison uses normalized whitespace and case-insensitive exact equality. Resource IDs and alternative accessible labels must be observed and validated on the real app.
- Full-screen visible Fleetlary is the first release gate. Split-screen is required for the full intended v1, but becomes supported only after its separate gate passes.
- Default display only for v1; external displays, picture-in-picture and cloned/work-profile targets are unsupported until separately designed and tested.
- No `INTERNET`, analytics, ads, remote config, cloud APIs, customer-data export, network SDKs, WebView, notification listener, or screenshots.
- No contacts, SMS, call-log, location, camera, microphone, storage/media, overlay, VPN, device-admin, root or Shizuku permissions.
- No Home/Back/Recents/unlock/global actions, app switching, hidden-window actions, fixed coordinates, or automatic retry taps.
- No wake-lock or write-system-settings permission. TapPilot does not promise to keep Fleetlary's display awake from the background.
- Local notification permission is optional. Its denial must not block accessibility operation or the separately tested local audio path.
- Accessibility service binding is protected by `android.permission.BIND_ACCESSIBILITY_SERVICE`; this is a service permission, not a permission requested from the user at runtime.
- Store no raw UI text, full trees, customer names, addresses, order details, or screenshots in normal diagnostics. Keep at most 50 technical log entries.
- Configuration, manual interaction, and live testing take place while stationary.

## 3. Gate A: prove the actual workflow before building the product

Create `implementation-plan/Device_Validation.md` during Milestone 0, recording the following evidence. No completed results are claimed by this review.

| Evidence | How to obtain it | Why it blocks readiness |
|---|---|---|
| Phone model, Android/API version, OEM software | Phone settings / ADB | Determines supported SDK floor, accessibility setup and lifecycle testing. |
| Exact Fleetlary package, installed version and UI language | ADB + app settings | Required for a narrow profile and compatibility checks. |
| Meaning of `Start Tour` | Owner confirms one tap immediately accepts an offer; verify in the stationary prototype | Activation flow is known; an accessible acceptance signal still needs measurement. |
| Waiting, offer, success, rejection and loading states | Supervised accessibility inspection | Defines valid transitions and prevents false success. |
| Label, resource ID if present, enabled/visible state, ancestors | Inspect only the necessary target metadata | Determines whether node action is viable. |
| Reliable success evidence | Compare actual accepted and lost/expired offers | Required before the “accepted” sound may be enabled. |
| Offer identity or validated reset transition | Compare consecutive offers and loading flicker | Prevents multiple actions on one offer. |
| Event delivery in full-screen and split-screen | Detection-only service on the phone | A UI dump alone does not prove real-time accessibility events. |
| Screen timeout and earphone behavior | Stationary waiting session | Prevents a nominally active but ineffective helper. |

### Discovery commands

Run locally with the owner's phone attached and Fleetlary open:

```bash
adb devices
adb shell getprop ro.product.model
adb shell getprop ro.build.version.release
adb shell getprop ro.build.version.sdk
adb shell pm list packages | rg -i fleet
adb shell dumpsys activity activities | rg 'mResumedActivity|topResumedActivity'
```

Use the observed package value when inspecting its version with `adb shell dumpsys package`. Never infer the package from its display name or from a guessed Play Store listing.

If a UI dump is necessary, close unrelated apps/panes and inspect Fleetlary while stationary:

```bash
adb shell uiautomator dump /sdcard/tappilot-inspection.xml
adb pull /sdcard/tappilot-inspection.xml /tmp/tappilot-inspection.xml
adb shell rm /sdcard/tappilot-inspection.xml
```

UI dumps can include private data. Extract only sanitized selector metadata into the validation record, delete the local dump after inspection, and never commit it. An empty or incomplete dump is inconclusive: verify what the actual AccessibilityService receives. No OCR or screenshot fallback.

### Go / no-go decisions

- **Go to node-action prototype:** exact package known, correct control identified, fresh target node or validated ancestor exposes a working click action.
- **Go to confirmed-audio prototype:** explicit, attempt-correlated success signal observed and distinguished from loading, expiration and rejection.
- **Limited detection experiment only:** selector or workflow remains uncertain; no automatic live action.
- **No-go under current scope:** inaccessible UI, unsupported activation workflow, or only gestures available while strict app isolation remains required.
- If there is a second confirmation screen, model and review that workflow before automating it. Do not add extra clicks or interpret the first click as acceptance.

## 4. Proposed file structure and contracts

Paths below are planned files, not existing code. Use the application namespace `local.tappilot`; the external target package is a separate, measured value.

```text
app/src/main/java/local/tappilot/
  MainActivity.kt                  # Status, session toggle, settings, sound test
  AutoAcceptAccessibilityService.kt # Android event adapter and lifecycle
  profile/TargetProfile.kt         # Validated selectors and compatible versions
  engine/Observation.kt            # Minimal immutable observations; no raw trees
  engine/OfferController.kt        # Serialized transition logic and attempt latch
  engine/AcceptanceVerifier.kt     # Attempt-scoped evidence classification
  accessibility/TargetWindowReader.kt # Root ownership and bounded target traversal
  accessibility/StartTourDetector.kt  # Exact selector and candidate validation
  accessibility/ActionExecutor.kt     # Fresh node revalidation and one ACTION_CLICK
  feedback/SoundNotifier.kt        # Preloaded local tones and one-time playback
  feedback/StatusNotifier.kt       # Optional silent visible notifications
  storage/AppPreferences.kt       # Non-sensitive settings only
  storage/LocalEventLog.kt         # Bounded technical diagnostics
app/src/main/res/xml/accessibility_service_config.xml
app/src/main/res/raw/              # Bundled short success/rejection tones
app/src/main/AndroidManifest.xml
app/src/test/java/local/tappilot/  # Pure detector/controller/verifier tests
app/src/androidTest/java/local/tappilot/ # Android integration tests
fixture/                          # Separate synthetic target app; debug only
README.md
implementation-plan/Device_Validation.md
```

Proposed interface vocabulary for consistency across milestones:

- `TargetProfile`: exact package, validated app versions/language, selectors for waiting/offer/success/rejection, and validated ancestor relationship. Missing evidence leaves the relevant capability disabled.
- `Observation`: monotonic observation time, session generation, window ID, `COMPLETE` / `UNAVAILABLE` / `TRUNCATED` coverage, and minimal selector facts. Node objects never enter persistent state.
- `Candidate`: current window ID, matched selector, bounds and action relationship. This is a locator hint, **not** a durable node or an offer identity.
- `OfferController.onObservation(observation)` produces `Attempt`, `Report`, `Pause`, or no effect. OFF and lifecycle events go through the same serialized controller.
- `ActionExecutor.execute(attempt)` returns `ACTION_REQUEST_ACCEPTED`, `ACTION_REQUEST_FAILED`, or `ABORTED`. None means a tour was accepted.
- `AcceptanceVerifier` maps current-attempt observations to `CONFIRMED_ACCEPTED`, `REJECTED`, or `UNKNOWN` by the deadline.
- `SoundNotifier.play(attemptId, outcome)` is deduplicated by attempt and plays success only for `CONFIRMED_ACCEPTED`.

Use typed Kotlin models for these contracts in Milestone 2; keep Android types outside pure state-machine tests. Commit the actual signatures with those tests before dependent components are implemented.

## 5. Android configuration and package boundary

Follow Android's service declaration pattern: `android:exported="true"` **with** `android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE"`. The signature-level binding permission is the boundary protecting the exported accessibility service. The original `exported="false"` instruction is replaced with the documented configuration; validate service discovery and connection on the target device. [Android accessibility service guide](https://developer.android.com/guide/topics/ui/accessibility/service)

The generated service XML includes:

- `typeWindowContentChanged|typeWindowStateChanged|typeWindowsChanged`;
- `feedbackGeneric`, `canRetrieveWindowContent="true"`;
- `flagReportViewIds|flagRetrieveInteractiveWindows`;
- `notificationTimeout="0"` initially, with application-level work coalescing;
- one exact, non-empty `packageNames` value;
- a clear user-facing description of the automation.

Strict v1 omits gesture capability and does not call `dispatchGesture`. If a future approved variant uses gestures, it must declare `canPerformGestures="true"`, handle callbacks/cancellation and display coordinates, and document the remaining race. The original plan omitted that required capability. Android screen gestures can also cancel gestures already in progress. [AccessibilityService API](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService)

Package filtering reduces event delivery; it is not a sandbox restricting all accessible roots. For ordinary events, reject non-target or unknown package names before reading their source or text. For system window-change triggers, do not consume event content: optionally re-evaluate window metadata and a separately verified target root. An unknown event package never authorizes an action.

Some root ownership checks necessarily read the root's package field before deciding whether to traverse it. Make the privacy promise precise: **minimal window/ownership metadata may be inspected to locate Fleetlary; unrelated app content is never traversed, logged or acted on.** Skip foreign roots immediately.

Generate runtime and XML target values from a single build configuration input. A production build with no real profile fails validation; do not ship a wildcard or a plausible invented package. A separate fixture flavor uses only the synthetic fixture package. Check the merged manifest and generated XML for both flavors.

## 6. Event handling, visibility and target selection

### Before every observation and immediately before dispatch

Require an armed session, connected service, validated profile/version, interactive screen, unlocked device, and an eligible Fleetlary application window on the default display. Fully hidden, unavailable or ambiguous windows are ineligible even when Android exposes a root.

In full-screen mode locate the target window, checking ownership before traversal. In split-screen enumerate interactive application windows, checking each root package and using only the Fleetlary tree. Input focus alone is not a visibility requirement: Fleetlary may be visible while the other pane has focus. Use window geometry/layer metadata to reject obscured or uncertain targets without reading other apps' contents. Do not treat `isVisibleToUser` alone as proof of being unobscured.

### Candidate selection

1. Find known validated resource IDs, then exact normalized label matches.
2. A view ID is a search hint, not enough by itself: validate its current role, label or approved label relationship, visible/enabled state, target package, window and offer-screen context.
3. Normalize with `trim()` and `Regex("\\s+")` to collapse whitespace; compare exact text case-insensitively. No substring/fuzzy matching. Accessible content descriptions are usable only if measured and explicitly part of the profile.
4. Deduplicate matches referring to the same actual control. If multiple distinct eligible controls remain, do nothing and log `AMBIGUOUS_TARGET`.
5. Prefer the node's click action. Otherwise inspect at most three ancestors, using a specifically validated relationship to the target control. Do not click an arbitrary large card/container merely because it is clickable.
6. Require bounds to intersect the eligible target window and lie in the visible viewport. Reacquire the root and candidate immediately before action; abort if any selector, ownership, visibility, window or session check changed.

Android supplies node visibility, enabled state and action APIs; the additional ambiguity/context rules above are TapPilot design requirements. [AccessibilityNodeInfo API](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo)

### Bounded work

Keep one observation/action pipeline. Coalesce bursts into at most one pending refresh; do not launch a coroutine for every event. Start with a 1,000-node traversal budget and a 50 ms cooperative processing budget, then measure on the phone. Budget exhaustion produces `TRUNCATED`, never “target absent.” Avoid main-thread blocking; Android binder calls may themselves outlast a cooperative budget, so measure callback and scan timings separately.

Take one fresh observation on service connection/arming, then use target events. During an active attempt, allow finite scheduled refreshes at approximately 250, 750, 1,500 and 3,000 ms so verification does not depend on another event arriving. Coalesce these with event-driven work and cancel them on OFF, profile change or disconnect. No continuous polling loop.

## 7. One action per offer: replace cooldown-based deduplication

Text + bounds + window ID is **not** an offer identity. The same button can stay present for seconds, or successive offers can reuse the same coordinates. A 900 ms cooldown alone can both double-tap one offer and suppress another.

Use an offer-episode latch and one serialized controller:

| State | Allowed transition and effect |
|---|---|
| `DISARMED` | No observation can dispatch an action. Explicit ON starts a new session in `WAITING_FOR_BASELINE`. |
| `WAITING_FOR_BASELINE` | Observe a validated waiting screen or trustworthy offer identity before entering `READY`. An existing ambiguous offer is not auto-clicked. |
| `READY` | A unique eligible new offer starts an attempt. Set the attempt latch **before** calling Android. |
| `VERIFYING` | At most one action request; repeated events cannot resend it. Observe success/rejection until the deadline. |
| `LATCHED` | Outcome reported once; still no new action for the same episode. Only a validated new-offer boundary may return to `READY`. |
| `PAUSED` | Context/lifecycle/profile failure. Require stationary review and explicit re-arm; collect no further action effects. |

For a profile without an exposed non-sensitive offer identifier, the acceptable boundary is a **validated waiting-screen selector** observed on two complete target observations at least 300 ms apart, followed by a fresh offer. Schedule one bounded resample for that waiting-state check. A blank/loading tree, missing root, hidden app, window-ID change, rotation, resize or raw button disappearance is not a boundary. If this cannot distinguish new offers in the real UI, pause and improve the profile; do not invent identity by hashing customer data.

An explicit user re-arm is a new supervised session, not proof of a different offer. Keep the baseline requirement to prevent casual OFF/ON from retrying a still-visible offer.

A false `performAction` result or stale-node error yields a failed attempt and remains latched. Do not immediately switch action methods or retry because the server/UI outcome is uncertain. If dispatch has not been attempted and preconditions fail, abort and pause without claiming an accepted tour.

Use monotonic time for deadlines and durations. Each effect carries a session generation and attempt ID; stale callbacks are discarded. OFF increments the generation, clears pending work, and prevents every not-yet-dispatched action and tone. It cannot undo an action already delivered to Fleetlary.

## 8. Verification and truthful audio

Use a 3,000 ms initial verification deadline, configurable only through the measured profile; tune it from device evidence rather than assuming 1.8 seconds is enough. Keep the action latch after the deadline. Missing the deadline produces `UNKNOWN`, not a retry.

For each attempt capture pre-action selector facts, then evaluate fresh complete target observations:

- **CONFIRMED_ACCEPTED:** a profile-validated success transition appears after this attempt and correlates with it. A generic success page already present before dispatch does not qualify.
- **REJECTED:** a validated new rejection transition applies to this attempt. Do not ship guessed rejection strings such as “already taken by another rider.”
- **UNKNOWN:** timeout, conflicting evidence, inaccessible/loading state, lost context, or only button disappearance. The original `LIKELY_ACCEPTED` success claim is removed from recommended v1.

If success and rejection conflict, never play success. Without reliable per-offer identity, collect evidence until the deadline and emit one terminal outcome; this trades a short delay for a more trustworthy chime. A future earlier chime requires evidence that the success selector is terminal and unambiguous. Late signals from a completed/invalidated attempt do not attach to a new one.

No UI observation proves more than Fleetlary exposes. The signal must be validated against the actual tour-assigned state during supervised testing.

| Outcome | Sound | Notification/counter |
|---|---|---|
| Confirmed accepted | One short success chime | “Tour acceptance confirmed”; confirmed counter +1 |
| Known rejected | Two short low beeps | “Tour not accepted”; rejected counter +1 |
| Unknown | No success sound; optional distinct tick OFF by default | “Acceptance not verified”; unknown counter +1 |
| Dispatch failed / aborted | No success sound | Technical failure/paused status, separate from rejection |

Preload bundled sub-second tones. Use one direct local audio path configured for media/sonification and test its actual routing/volume behavior. If visible notifications are enabled, their channel is silent so it cannot create a second chime. Respect volume and DND; make no universal promise about Bluetooth, call, silent-mode or OEM routing. Notification permission denial must not disable the independent sound test. [Android notification permission](https://developer.android.com/develop/ui/views/notifications/notification-permission)

Test both tones, music playing, an incoming call, Bluetooth reconnect and earphone disconnection. Silence is never evidence of rejection or acceptance. If success evidence cannot be found, the original trustworthy-confirmation purpose remains unmet even if clicking works.

## 9. Lifecycle, UI and local storage

Show separate status fields for service connected, auto-accept armed, supported profile, eligible target window, last attempt/outcome and audio tested. “Accessibility enabled” is not equivalent to “actively observing Fleetlary.” Suggested main states are OFF, WAITING FOR FLEETLARY, WAITING FOR BASELINE, READY, VERIFYING and PAUSED with a short reason.

The default session is OFF. App/service process restart, service reconnect, reboot or profile change starts disarmed; do not persist an armed session. `onInterrupt` cancels feedback and pauses pending work. Screen-off/lock invalidates action work and requires re-arming while stationary. Activity recreation alone must not create a second controller or reset an active service session.

Persist only sound preferences, optional unknown tick, daily counters and bounded technical log entries. Disable backup of settings/logs. Log timestamp, reason code, action method, attempt number and duration; never copy arbitrary `event.text`, exception payloads or node text. Rate-limit repeated no-target/error messages so the 50-entry history stays useful.

Inspect profile compatibility on arming and re-check after a target app update before the next action. A Fleetlary version outside the validated set pauses automation until stationary revalidation. Declare only a targeted package-visibility query if version lookup requires it; no `QUERY_ALL_PACKAGES`.

Settings screen provides Android Accessibility Settings, optional notification setup, Test Success/Failure Sound, clear log and a master toggle. Toggling OFF must synchronously close the action gate. Optional local notification actions may provide OFF, but notification availability is not required for correctness.

TapPilot's background activity cannot use `FLAG_KEEP_SCREEN_ON` to keep Fleetlary awake. Establish and test a user-selected screen-timeout/charging arrangement; if the phone cannot stay unlocked and awake for the needed session, that blocks unattended operation. Do not add an overlay or wake-lock workaround. [Android screen-on behavior](https://developer.android.com/develop/background-work/background-tasks/awake/screen-on)

## 10. Implementation milestones and exit gates

Each behavior task follows: write a focused failing test, verify it fails for the intended reason, implement the smallest change, rerun the relevant tests, and review the diff. Commit coherent milestones when implementation is requested. Setup and docs belong with the behavior they enable.

### Milestone 0 — device evidence and detection-only feasibility

**Files:** create `implementation-plan/Device_Validation.md`; diagnostic service/profile files only as needed in a later explicitly requested prototype.

- [ ] Record phone, package/version/language and manually observed tour workflow.
- [ ] Record sanitized waiting/offer/success/rejection selectors; identify which observations are still unproven.
- [ ] Prove target events and actionable nodes on the real phone with dispatch disabled.
- [ ] Determine how a new offer is distinguished from loading/re-rendering.
- [ ] Record full-screen and split-screen feasibility separately.

**Exit:** Gate A result is explicit. No unverified selector is presented as working; unresolved acceptance evidence blocks confirmed-audio readiness.

### Milestone 1 — reproducible Android build and restricted service

**Files:** root Gradle settings/build files, Gradle wrapper, version catalog, `app/build.gradle.kts`, manifest, generated service XML, `TargetProfile.kt`, minimal activity/service, `README.md`.

- [ ] Choose SDK floor based on the actual phone; pin compile/target SDK, JDK-compatible AGP, Gradle and Kotlin versions and record them in README.
- [ ] Add build validation that rejects a missing/invalid real profile for the production flavor and checks XML/runtime package equality.
- [ ] Create separate production/fixture configurations; production cannot target the fixture or accept runtime arbitrary package edits.
- [ ] Build and install a disabled-by-default service; prove Settings can enable it and system binding succeeds.
- [ ] Inspect merged manifests for no internet or forbidden permissions and no unprotected exported helper components.

**Exit:** reproducible clean build; discoverable service; no automatic actions; production and test targets cannot be confused.

### Milestone 2 — deterministic controller and verifier

**Files:** `engine/Observation.kt`, `OfferController.kt`, `AcceptanceVerifier.kt`, corresponding JVM test files.

**Consumes:** validated profile state predicates. **Produces:** typed observation/effect contracts from section 4, fake monotonic clock and pure deterministic state transitions.

- [ ] Test exact normalization, episode latch, baseline requirement, no retry, attempt-scoped results, session invalidation and deadline behavior.
- [ ] Implement one serialized state reducer without Android dependencies.
- [ ] Test event storms beyond 900 ms and beyond the verification deadline; still only one attempted action.
- [ ] Test incomplete observations, transient disappearance, geometry changes and stale callbacks; none may create a new offer or a success claim.

**Exit:** all state-transition cases in section 11 pass deterministically without wall-clock sleeps.

### Milestone 3 — window reader, detector and node executor

**Files:** `accessibility/TargetWindowReader.kt`, `StartTourDetector.kt`, `ActionExecutor.kt`, service adapter, `fixture/`, Android integration tests.

**Consumes:** controller `Attempt` effects and profile selectors. **Produces:** complete/bounded observations and dispatch-result events tagged with attempt/session IDs.

- [ ] Build the synthetic fixture with waiting/offer/accepted/rejected/loading screens, hidden/disabled/duplicate controls and a validated clickable-parent example.
- [ ] Test foreign-package roots/events, obscured nodes, stale nodes, three-parent limit and ambiguous candidates.
- [ ] Implement bounded scans and fresh action-time validation; no cached node crosses a scheduled wait.
- [ ] Prove a fixture offer gets exactly one node action; switch apps/lock/turn OFF before dispatch and prove zero new actions.
- [ ] Run the observed Fleetlary node path only during an explicitly authorized stationary test.

**Exit:** full-screen integration passes; no gestures/global actions; service callbacks remain responsive under event bursts.

### Milestone 4 — feedback, settings and lifecycle

**Files:** `feedback/`, `storage/`, `MainActivity.kt`, resources, service lifecycle tests.

**Consumes:** one terminal result per attempt. **Produces:** deduplicated sound, optional silent notification, separate counters and truthful state UI.

- [ ] Test that dispatch acceptance, disappearance, timeout and old success state produce no success chime.
- [ ] Implement preloaded audio and permission-independent Test Sound; verify one sound per result.
- [ ] Test restart/reconnect/OFF/lock invalidation and activity recreation behavior.
- [ ] Test log bounds/privacy, backup exclusion, notification denial and counter separation.

**Exit:** feedback claims match evidence; device restart is disarmed; old work never plays a late success tone after OFF.

### Milestone 5 — split-screen and on-device reliability

**Files:** window reader adjustments, instrumentation tests, `Device_Validation.md` results.

- [ ] Verify Fleetlary actually supports split-screen on the phone.
- [ ] Test each pane, focus on the other pane, divider movement, rotation, keyboard, notifications and dialogs.
- [ ] Test at least 100 synthetic offer episodes, including sustained duplicate events and rapid consecutive offers separated by a validated boundary.
- [ ] Run at least 10 stationary real-offer trials; record dispatch, actual Fleetlary outcome and reported outcome separately.
- [ ] Measure at least a 60-minute stationary waiting session for missed events, battery/thermal behavior, service survival and screen timeout.

**Exit:** zero unintended actions, duplicate attempts or false success chimes in the test set. Every missed eligible offer is explained. If split-screen fails, describe the result as a full-screen prototype, not the complete v1.

### Milestone 6 — private release and guide alignment

**Files:** release build/signing configuration, `README.md`, validation report, revised user-guide source and generated PDF.

- [ ] Run unit tests, lint, debug build and connected-device tests. After flavors exist, document and use the exact variant task names.
- [ ] Build the signed private release with a stable signing key kept outside the repository; exclude credentials and diagnostic dumps from git.
- [ ] Inspect the final APK manifest and dependencies, not just source declarations. Confirm target XML matches the runtime profile; no INTERNET/OCR/screenshots/gesture/global-action paths.
- [ ] Install an update signed with the same key and verify service/profile/OFF behavior.
- [ ] Update the v1.0 PDF to remove superseded gesture, heuristic-audio and cooldown guidance; render and visually inspect it.
- [ ] Record exact build/install commands, actual APK path/hash, disable/uninstall steps, supported device/app versions and known limitations.

**Exit:** the artifact tested is the artifact delivered, and documentation describes its measured behavior.

## 11. Required test matrix and release measurements

| Scenario | Required result |
|---|---|
| `Start Tour`, whitespace variants, case variants | Exact normalized match |
| `Restart Tour`, `Start Tour now`, arbitrary matching substrings | No match |
| Valid ID but wrong label/context; hidden/disabled node; two distinct controls | No action |
| Foreign full-screen app or foreign split-screen root | No content traversal/action beyond minimal ownership/window metadata |
| Null root or traversal budget exhausted | Unknown coverage; no success or offer reset |
| Same offer emits 100 events over 10 seconds | At most one action attempt |
| Button disappears during loading then returns | No retry and no success claim |
| Consecutive offers reuse identical bounds | New action only after validated identity/boundary; no cooldown suppression |
| Click returns false / action throws / node becomes stale | Failure/abort without alternate tap or automatic retry |
| Old success page, vanished button, slow network, expired offer | No false success chime |
| Fresh validated success / rejection | Correct single outcome and tone |
| Both success and rejection predicates | Unknown/conflict; no success tone |
| OFF, screen lock or disconnect with pending work | Zero later dispatches; stale callbacks ignored |
| Process restart or reboot | Disarmed until explicit re-arm |
| Fleetlary version changes | Pause until profile revalidated |
| Rotation / split-screen resize / other pane focused | No duplicate or cross-window action; fresh valid node only |
| Notification denied / DND / headset reconnect | Honest status, no false promise; audio results recorded on phone |

Record monotonic timings for event-received → candidate-found → action-request and action-request → verified result. A **provisional engineering target** is p95 event-to-action ≤250 ms over at least 100 synthetic episodes on the actual phone; this is not a measured guarantee or a requirement from the user. Report sample count, median, p95, maximum and missed eligible offers. Compare against real observed offer lifetimes before setting the final target. Event-to-action timing excludes any delay before Android delivers an event.

Ten real trials are an initial smoke test, not statistical proof. Keep the one-hour session and adversarial fixture tests as separate gates. Record unknown-result frequency and compare with the actual workflow: a helper that usually cannot confirm acceptance does not fulfill the intended feedback purpose.

## 12. Installation and daily operation

Build instructions must be generated from the implemented project. Expected initial checks are `./gradlew test lint assembleDebug` and `./gradlew connectedAndroidTest`; exact flavored test/install paths are recorded after Milestone 1. There is no Gradle project or APK in this repository yet.

Sideload from the trusted local build. Enable the service manually in Android Settings. If Android blocks a sideloaded app's accessibility access, follow the device's supported “Allow restricted settings” flow where available; do not promise identical menus or bypass restrictions. [Android restricted settings help](https://support.google.com/android/answer/12623953?hl=en)

Before a shift, while stationary:

- [ ] Confirm the tested Fleetlary version/language and phone configuration.
- [ ] Connect earphones and test both tones with the actual audio setup.
- [ ] Check battery, screen-timeout arrangement, unlocked screen and Fleetlary visibility.
- [ ] Arm TapPilot, establish its waiting baseline and verify READY.

During use, sound means only the outcome defined in section 8. If feedback is missing or unexpected, stop safely before inspecting the phone. After the shift, turn Auto-Accept OFF and restore normal screen settings. Revalidate after Fleetlary/Android updates or a changed earphone setup.

## 13. Questions that still need the owner or phone evidence

1. On the confirmed Pixel 8 Pro, what are the installed Android version, Fleetlary version and UI language? Use the installed stable OS for initial testing.
2. The owner confirms `Start Tour` immediately accepts an offer. Which accessible post-tap state reliably distinguishes that success from an offer lost to another rider?
3. What exact package and accessible control/success/waiting selectors does the real app expose? A resource ID is optional; a working action path and reliable result evidence are not.
4. Is strict app isolation the priority if it means node-only operation? This plan recommends that choice and defers screen gestures. If only gestures work, an explicit trade-off decision is required.
5. Can Fleetlary stay visible, unlocked and awake for the intended shift? Is split-screen essential from the first usable prototype?

These are concrete feasibility/design inputs. Until they are resolved, an agent may improve documentation or build a non-acting synthetic prototype when requested, but must not claim the real helper is ready or fabricate missing Fleetlary behavior.
