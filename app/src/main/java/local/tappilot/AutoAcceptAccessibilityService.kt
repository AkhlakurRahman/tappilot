package local.tappilot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import local.tappilot.core.Calibration
import local.tappilot.core.Effect
import local.tappilot.core.Method
import local.tappilot.core.Observation
import local.tappilot.core.OfferController
import local.tappilot.core.Outcome
import local.tappilot.core.Selector
import local.tappilot.core.SetupRecorder
import local.tappilot.core.State
import local.tappilot.core.Token

/** In-process link between the service and the status screen. Main thread only. */
object Hub {
    var service: AutoAcceptAccessibilityService? = null
    val listeners = LinkedHashSet<() -> Unit>()
    fun changed() = listeners.toList().forEach { it() }
}

/**
 * Android adapter. Every controller call happens on the main thread, which serializes events, scheduled
 * refreshes, OFF and lifecycle changes. Events are only triggers: their text and source are never read.
 */
class AutoAcceptAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val controller = OfferController(VERIFY_MS)
    private lateinit var store: Store
    private lateinit var scanner: TargetScanner
    private val sound = SoundNotifier()
    private var profile: Calibration? = null
    private var refreshPending = false
    private var lastScanAt = 0L
    private var triggerAt = 0L
    private var incompleteRetries = 0

    var setup: SetupRecorder? = null; private set
    var pauseReason: String? = null; private set
    var lastOutcome: String? = null; private set
    var lastReason: String? = null; private set
    var targetVisible = false; private set
    var lastLatencyMs: Long? = null; private set
    var scanCount = 0L; private set
    private var armedAt = 0L
    /** Armed for a while with the target visible, but the waiting text has not been read yet. */
    val waitingTextMissing get() = state == State.WAITING_FOR_BASELINE && targetVisible &&
        SystemClock.uptimeMillis() - armedAt > WAITING_HINT_MS
    val waitingText get() = profile?.waitingText.orEmpty()
    var scanMaxMs = 0L; private set
    private var scanTotalMs = 0L
    val scanAvgMs get() = if (scanCount == 0L) 0 else scanTotalMs / scanCount
    val state get() = controller.state
    private val observing get() = setup != null || (state != State.DISARMED && state != State.PAUSED)

    private val refresh = Runnable { refreshPending = false; refreshNow() }
    private val resample = Runnable { requestRefresh() }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> pause("SCREEN_OFF")
                Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REPLACED, Intent.ACTION_PACKAGE_REMOVED ->
                    if (intent.data?.schemeSpecificPart == BuildConfig.TARGET_PACKAGE) {
                        pause("TARGET_APP_CHANGED"); if (setup != null) stopSetup()
                    }
            }
        }
    }

    override fun onServiceConnected() {
        store = Store.get(this)
        scanner = TargetScanner(this, BuildConfig.TARGET_PACKAGE)
        registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED); addDataScheme("package")
        })
        Hub.service = this
        store.log("SERVICE_CONNECTED")
        Hub.changed()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !observing) return
        if (!refreshPending) triggerAt = event.eventTime.takeIf { it > 0 } ?: SystemClock.uptimeMillis()
        requestRefresh()
    }

    override fun onInterrupt() = pause("INTERRUPTED")

    override fun onUnbind(intent: Intent?): Boolean { shutdown(); return super.onUnbind(intent) }
    override fun onDestroy() { shutdown(); super.onDestroy() }
    private fun shutdown() {
        if (Hub.service !== this) return
        controller.off(); setup = null; handler.removeCallbacksAndMessages(null); refreshPending = false
        try { unregisterReceiver(receiver) } catch (e: IllegalArgumentException) {}
        store.log("SERVICE_DISCONNECTED")
        Hub.service = null
        Hub.changed()
    }

    // ---- Commands from the status screen (main thread) ----

    /** Returns null when armed, else a short reason shown to the owner. */
    fun arm(): String? {
        if (setup != null) return "Finish or stop setup first."
        val installed = Store.installedVersion(this) ?: return "Target app is not installed."
        val cal = store.calibration(installed) ?: return "No screen profile in this build."
        if (!cal.ready(installed)) return "Target app changed from ${cal.version} to $installed. Reset the custom setup or run it again."
        if (!screenUsable()) return "Unlock the phone first."
        profile = cal
        pauseReason = null; lastReason = null
        controller.arm()
        armedAt = SystemClock.uptimeMillis()
        handler.postDelayed({ Hub.changed() }, WAITING_HINT_MS + 100)
        store.log("ARMED")
        triggerAt = SystemClock.uptimeMillis()
        requestRefresh()
        Hub.changed()
        return null
    }

    /** Synchronously closes the action gate. Cannot undo an action already delivered. */
    fun off() {
        controller.off()
        handler.removeCallbacksAndMessages(null); refreshPending = false
        pauseReason = null
        store.log("OFF")
        Hub.changed()
    }

    private fun pause(reason: String) {
        if (state == State.DISARMED || state == State.PAUSED) return
        controller.pause()
        handler.removeCallbacksAndMessages(null); refreshPending = false
        pauseReason = reason
        store.log("PAUSED $reason")
        Hub.changed()
    }

    fun startSetup() {
        if (state != State.DISARMED) off()
        setup = SetupRecorder()
        store.log("SETUP_STARTED")
        requestRefresh()
        Hub.changed()
    }

    fun stopSetup() {
        setup = null
        handler.removeCallbacksAndMessages(null); refreshPending = false
        store.log("SETUP_STOPPED")
        Hub.changed()
    }

    fun testSound(tone: SoundNotifier.Tone) {
        sound.play("test-${SystemClock.uptimeMillis()}", tone)
    }

    // ---- Observation pipeline ----

    private fun requestRefresh() {
        if (refreshPending) return
        refreshPending = true
        val wait = (lastScanAt + MIN_SCAN_INTERVAL_MS - SystemClock.uptimeMillis()).coerceAtLeast(0)
        handler.postDelayed(refresh, wait)
    }

    private fun screenUsable(): Boolean {
        val power = getSystemService(PowerManager::class.java)
        val keyguard = getSystemService(KeyguardManager::class.java)
        return power.isInteractive && !keyguard.isKeyguardLocked
    }

    private fun refreshNow() {
        if (!observing) return
        val now = SystemClock.uptimeMillis()
        lastScanAt = now
        if (!screenUsable()) {
            if (setup == null) pause("SCREEN_LOCKED")
            return
        }
        val recorder = setup
        val p = profile
        val labels = if (recorder == null && p != null)
            TargetScanner.Labels(p.waitingText, p.successText, p.rejectionText, p.shape) else null
        val scan = scanner.scan(labels, collect = recorder != null)
        targetVisible = scan.reason != "NO_TARGET_WINDOW"
        if (scan.nodes > 0) {
            scanCount++; scanTotalMs += scan.millis; scanMaxMs = maxOf(scanMaxMs, scan.millis)
            // Timings are on the status screen; only near-budget scans are worth a log line.
            if (scan.millis > 150) store.log("SCAN_SLOW")
        }
        // A truncated scan proves nothing; re-check a few times so a static screen is not missed.
        if (scan.reason == "SCAN_TRUNCATED" && incompleteRetries < 5) {
            incompleteRetries++; handler.removeCallbacks(resample); handler.postDelayed(resample, 150)
        } else if (scan.complete) incompleteRetries = 0
        if (scan.reason != lastReason) {
            lastReason = scan.reason
            scan.reason?.let { store.log(it) }
            Hub.changed()
        }

        if (recorder != null) {
            if (scan.complete) recorder.record(scan.labels, scan.offerVisible, scan.candidate?.shape)
            Hub.changed()
            return
        }

        val before = state
        val effect = controller.observe(Observation(now, complete = scan.complete, waiting = scan.waiting,
            offer = scan.candidate != null, success = scan.success, rejection = scan.rejection))
        when (effect) {
            is Effect.Attempt -> dispatch(effect.token, scan.candidate, labels)
            is Effect.Report -> report(effect.token, effect.outcome)
            null -> {}
        }
        // Waiting baseline needs a second complete observation >= 300 ms later, even with no new event.
        if (scan.waiting && (state == State.WAITING_FOR_BASELINE || state == State.LATCHED)) {
            handler.removeCallbacks(resample); handler.postDelayed(resample, 320)
        }
        if (state != before) { store.log("STATE ${state.name}"); Hub.changed() }
    }

    /** The attempt latch is already set (controller is VERIFYING): exactly one action method runs, never both. */
    private fun dispatch(token: Token, candidate: TargetScanner.Candidate?, labels: TargetScanner.Labels?) {
        if (candidate?.method == Method.GESTURE) return dispatchGesture(token, candidate, labels)
        // Fresh revalidation of the same scan's nodes immediately before the single action.
        val click = candidate?.click
        val ok = click != null && screenUsable() && controller.isCurrent(token) &&
            candidate.label.refresh() && click.refresh() && stillValid(candidate)
        if (!ok) return abort(token)
        val sent = try { click!!.performAction(AccessibilityNodeInfo.ACTION_CLICK) } catch (e: RuntimeException) { false }
        val latency = SystemClock.uptimeMillis() - triggerAt
        lastLatencyMs = latency
        store.log(if (sent) "TAP_SENT ${latency}ms ${candidate!!.shape}" else "TAP_FAILED")
        // A failed click is final for this offer: no gesture, no retry.
        if (!sent) { controller.dispatchFailed(token)?.let { report(it.token, it.outcome) }; return }
        scheduleVerification()
    }

    /**
     * Fallback when the one valid Start Tour match exposes no click action: reacquire the target root and text node,
     * read its current bounds and send one short tap at their center. Delivery is not acceptance; only the
     * verifier's observations can produce a result sound.
     */
    private fun dispatchGesture(token: Token, candidate: TargetScanner.Candidate, labels: TargetScanner.Labels?) {
        if (!screenUsable() || !controller.isCurrent(token)) return abort(token)
        val fresh = scanner.scan(labels, collect = false)
        val c = fresh.candidate
        if (!fresh.complete || c == null || c.method != Method.GESTURE || c.shape != candidate.shape ||
            c.windowId != candidate.windowId || !c.label.refresh() || !stillValid(c)) return abort(token)
        val bounds = TargetScanner.boundsOf(c.label)
        if (bounds.isEmpty) return abort(token)
        val path = Path().apply { moveTo(bounds.exactCenterX(), bounds.exactCenterY()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, GESTURE_MS)).build()
        val sent = try {
            dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(d: GestureDescription?) { store.log("GESTURE_DELIVERED") }
                override fun onCancelled(d: GestureDescription?) {
                    store.log("GESTURE_CANCELLED")
                    controller.dispatchFailed(token)?.let { report(it.token, it.outcome) }
                }
            }, handler)
        } catch (e: RuntimeException) { false }
        val latency = SystemClock.uptimeMillis() - triggerAt
        lastLatencyMs = latency
        store.log(if (sent) "GESTURE_SENT ${latency}ms ${c.shape}" else "GESTURE_FAILED")
        if (!sent) { controller.dispatchFailed(token)?.let { report(it.token, it.outcome) }; return }
        scheduleVerification()
    }

    private fun abort(token: Token) {
        controller.aborted(token)?.let { report(it.token, it.outcome) }
        pauseReason = "TARGET_CHANGED_BEFORE_TAP"
    }

    /** Finite verification refreshes so the verdict does not depend on another event arriving. */
    private fun scheduleVerification() {
        for (delay in longArrayOf(250, 750, 1500, VERIFY_MS + 30)) handler.postDelayed({ requestRefresh() }, delay)
    }

    private fun stillValid(c: TargetScanner.Candidate): Boolean {
        val label = if (c.source == "TEXT") c.label.text else c.label.contentDescription
        val click = c.click
        return c.label.packageName?.toString() == BuildConfig.TARGET_PACKAGE && c.label.isEnabled &&
            c.label.isVisibleToUser && Selector.matches(label?.toString(), Selector.START_TOUR) &&
            (click == null || (click.packageName?.toString() == BuildConfig.TARGET_PACKAGE && click.isEnabled && click.isVisibleToUser))
    }

    private fun report(token: Token, outcome: Outcome) {
        val key = "${token.generation}:${token.attempt}"
        lastOutcome = when (outcome) {
            Outcome.CONFIRMED_ACCEPTED -> "Tour acceptance confirmed"
            Outcome.REJECTED -> "Tour not accepted"
            Outcome.UNKNOWN -> "Tapped; acceptance not verified"
            Outcome.DISPATCH_FAILED -> "Tap could not be sent"
            Outcome.ABORTED -> "Offer changed before the tap; paused"
        }
        when (outcome) {
            Outcome.CONFIRMED_ACCEPTED -> { store.increment("confirmed"); sound.play(key, SoundNotifier.Tone.SUCCESS) }
            Outcome.REJECTED -> { store.increment("rejected"); sound.play(key, SoundNotifier.Tone.REJECTED) }
            Outcome.UNKNOWN -> { store.increment("unknown"); if (store.tickOnUnknown) sound.play(key, SoundNotifier.Tone.TICK) }
            Outcome.DISPATCH_FAILED, Outcome.ABORTED -> store.increment("failed")
        }
        store.log("RESULT ${outcome.name}")
        Hub.changed()
    }

    companion object {
        const val VERIFY_MS = 3000L
        const val MIN_SCAN_INTERVAL_MS = 40L
        const val GESTURE_MS = 50L
        const val WAITING_HINT_MS = 10_000L
    }
}
