# Device validation — test build

- Owner: Pixel 8 Pro; exact installed Android version not yet measured.
- Owner-confirmed workflow: one tap on Start Tour immediately accepts an offer.
- Verified package: `com.fleetlery.driver`, from the owner-provided [Google Play listing](https://play.google.com/store/apps/details?id=com.fleetlery.driver).
- No real phone attached. No live Fleetlery action performed.
- Accessible button, waiting state, acceptance state, rejection state and app version: require on-phone validation.

## Test-build adjustment to the roadmap

The owner requested an APK now and cannot connect the phone until tomorrow. This build moves selector/version calibration onto the phone, without making the target package editable. It starts OFF. During observe-only setup the service holds short on-screen labels **in memory only**: 2–40 characters, no digits, at most 150, never persisted or logged. The owner picks the waiting, accepted and optional lost labels from them. Setup completes only after a replayed waiting → usable Start Tour → new accepted-label sequence, plus explicit owner confirmation. Changing labels or a target-app update invalidates setup. The persisted log holds technical codes only.

The demo flavor is isolated to `local.tappilot.fixture`; it cannot target Fleetlery. The Fleetlery flavor is isolated to `com.fleetlery.driver`; it cannot target the demo or arbitrary apps.

**Owner decision (27 Sep 2026): text-bounds gesture fallback enabled.** Node `ACTION_CLICK` stays primary. A gesture is used only when exactly one valid exact `Start Tour` match exists inside the visible, unobscured target window, and neither the node nor a validated ancestor exposes a click action. Immediately before acting, TapPilot re-scans the target root, re-finds the same match (same shape, same window), refreshes the text node and reads its current `boundsInScreen`. It then sends one 50 ms tap at their center. The attempt latch is set first. There is no gesture after any click attempt, no retry, and no cached coordinates. A delivered gesture is logged only; result sounds still come only from the verifier. A cancelled gesture counts as a failed dispatch. `canPerformGestures` is declared for this fallback alone. Setup records the fallback as shape `TEXT:G`/`DESC:G`; a later change between click and gesture shapes blocks automation until setup is repeated. Residual risk the plan warned about: the screen can change between the final re-check and gesture delivery, and the gesture goes to whatever is under that point.

Deviations from the plan's defaults, to be measured on the Pixel:

- Scan budget is 1,500 nodes / 300 ms (plan starting point: 1,000 / 50 ms), to avoid permanently truncated scans on first contact. A truncated scan never acts or counts as evidence; it is retried up to 5 times, 150 ms apart. The status screen shows average and maximum scan time.
- An offer may appear while the waiting label is still visible (e.g. a dialog over the waiting screen). The baseline still requires the waiting label on its own.
- Start Tour may match text or content description. The click target may be the node or one of its three nearest ancestors, if that ancestor tightly wraps the label and covers at most 35% of the window. The matched shape (e.g. `TEXT:0`) is recorded in setup; a different shape later blocks the tap.
- The target counts as obscured if another window with a higher layer covers the center of the label.

This is a supervised test build, not the plan's fully validated release. Full-screen, split-screen, headset routing, real offer timing and one-hour stationary operation on the Pixel remain acceptance gates. If waiting/success labels are not uniquely accessible, automatic mode stays unavailable.

## Emulator results, 27 Sep 2026 (Pixel 6 AVD, Android 14, x86_64)

Demo + fixture only; this says nothing about Fleetlery.

- Service binds from Accessibility settings, starts OFF, and returns to OFF on every reconnect. UiAutomation (`uiautomator dump`) unbinds other accessibility services: don't use it while testing TapPilot.
- 24 automatic fixture offers over two runs, one with the pre-seeded profile and one with the owner-style setup flow: exactly one tap each, 0 duplicates. The Start Tour button stays visible and enabled during loading.
- TapPilot's counters matched the fixture (e.g. 11 accepted / 4 lost = 15 taps). Lost offers were reported as "not accepted" when a lost label was configured, and "unverified" when it wasn't.
- Event → tap latency: 78–139 ms on a slow emulator whose scans averaged 115–140 ms.
- Setup mode never tapped. A truncated scan caused a missed offer snapshot; fixed with bounded retries and re-verified.
- Screen lock while armed → `PAUSED SCREEN_OFF`; no taps in the next 50 s while the fixture kept sending offers.
- Gesture fallback (Test Offers "touch-only" button, no accessibility click action): with a `TEXT:0` setup it was refused (`TARGET_SHAPE_CHANGED`, 0 taps). Setup then recorded `TEXT:G`, and the following 10 automatic offers each got exactly one delivered gesture, 0 duplicates, even though Start Tour stays visible while loading. Results: confirmed or rejected via the labels, never from the gesture callback. Event → gesture 109–169 ms.
- Not tested: OFF during VERIFYING, cancelled gestures, split-screen, the nested-button shape, real audio output.

## Built-in profile, 28 Sep 2026

The owner found the observe-only setup confusing, so the Fleetlery build now ships the waiting text from the owner's screenshot: `Ready-to-start tours will appear here`. There is no required setup; ON is available once the service is connected and the target is installed. The installed target version is taken at arm time, and a target update while armed still pauses. The accepted/lost texts are optional and currently blank, so every tap reports "unverified": a beep, never the success chime. Start Tour may be a click or a gesture (no recorded shape). The custom setup remains under *Advanced*. Whether the waiting text is accessible on the phone is unverified; if it isn't, TapPilot stays in "looking for the waiting screen" and shows a hint after 10 s. It never taps in that state.

Emulator, fresh demo install with no setup: 6 automatic offers, 6 taps, 0 duplicates, 0 missed.

## Accepted-screen label and delivery cycle, 5 Dec 2026

Source: five owner screenshots taken 26 and 28 Sep 2026 on the Pixel 8 Pro. The Android and Fleetlery versions are not visible in the screenshots and were not recorded. The screenshots contain customer data and are not committed.

- Waiting screen: two versions (map with bottom sheet, and full sheet). Both show `Ready-to-start tours will appear here`, which matches the existing built-in label.
- Offer screen: an `Available tours` header with a black `Start tour` button (lower-case "tour"). This still matches, because matching is case-insensitive.
- In-tour screen after accepting: two versions (map with sheet, and expanded sheet). Both show the `Slide when arrived` slider. This text is now the built-in `successText`. It counts as success only if it newly appears after the tap, on a complete scan, within 3 s and without conflicting evidence. No lost-offer screen has been seen, so `rejectionText` stays blank.
- The core already re-armed after a tour: in LATCHED, only the waiting text alone on complete scans ≥300 ms apart returns to READY. Two characterization tests now pin this to the real cycle: 30 minutes on tour with navigation in front and a stray `Start tour`, and the waiting text seen together with the tour screen. Both passed on first run against unchanged controller code. They are regression guards, not new behavior.
- The status line now reads `ON TOUR — ready again at the waiting screen` in LATCHED, and `PAUSED — screen was off; turn ON again` after a screen-off or lock pause.
- The likely reason for the owner's manual re-activation is the screen-off/lock pause during a delivery. This is inferred from the code, not confirmed by device output. Auto-resume after unlock would change a release-blocking rule and is waiting for an owner decision.

Stage reached: unit-tested and built. **Not verified on the Pixel 8 Pro:** whether `Slide when arrived` is exposed to accessibility as text, whether it appears within 3 s of the tap, and whether a lost offer can ever show it. Until a real offer confirms it, a chime is only as good as that label.
