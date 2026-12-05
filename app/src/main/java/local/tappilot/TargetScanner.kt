package local.tappilot

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityWindowInfo
import local.tappilot.core.Box
import local.tappilot.core.Method
import local.tappilot.core.Resolved
import local.tappilot.core.Selector
import local.tappilot.core.TargetChooser

/**
 * Reads only windows whose root belongs to the build-time target package. Foreign roots are skipped after the
 * ownership check; their content is never traversed. Results carry booleans and a click locator, never text,
 * except [Result.labels] which is collected only for the in-memory setup picker.
 */
class TargetScanner(private val service: AccessibilityService, private val target: String) {
    class Labels(val waiting: String, val success: String, val rejection: String, val shape: String?)
    /** [click] is null for the text-bounds gesture fallback, which taps the center of [label]'s current bounds. */
    class Candidate(val method: Method, val click: AccessibilityNodeInfo?, val label: AccessibilityNodeInfo,
        val source: String, val shape: String, val windowId: Int)
    class Result(val complete: Boolean, val reason: String?, val waiting: Boolean = false,
        val offerVisible: Boolean = false, val candidate: Candidate? = null, val success: Boolean = false,
        val rejection: Boolean = false, val labels: List<String> = emptyList(), val nodes: Int = 0, val millis: Long = 0)

    private class Match(val node: AccessibilityNodeInfo, val source: String, val window: AccessibilityWindowInfo)

    fun scan(labels: Labels?, collect: Boolean): Result {
        val start = SystemClock.uptimeMillis()
        val windows = try { service.windows } catch (e: RuntimeException) { emptyList() }
        val targets = ArrayList<Pair<AccessibilityWindowInfo, AccessibilityNodeInfo>>()
        for (w in windows) {
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = w.root ?: continue
            if (root.packageName?.toString() == target) targets += w to root
        }
        if (targets.isEmpty()) return Result(false, "NO_TARGET_WINDOW")

        var nodes = 0
        var truncated = false
        var waiting = false; var success = false; var rejection = false
        val starts = ArrayList<Match>()
        val seen = LinkedHashSet<String>()
        loop@ for ((window, root) in targets) {
            val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
            while (queue.isNotEmpty()) {
                if (++nodes > NODE_BUDGET || SystemClock.uptimeMillis() - start > TIME_BUDGET_MS) { truncated = true; break@loop }
                val node = queue.removeFirst()
                if (node.packageName?.toString() != target) continue
                if (node.isVisibleToUser) {
                    for ((source, value) in arrayOf("TEXT" to node.text, "DESC" to node.contentDescription)) {
                        if (value.isNullOrBlank()) continue
                        val text = value.toString()
                        if (Selector.matches(text, Selector.START_TOUR)) starts += Match(node, source, window)
                        if (labels != null) {
                            if (Selector.matches(text, labels.waiting)) waiting = true
                            if (Selector.matches(text, labels.success)) success = true
                            if (Selector.matches(text, labels.rejection)) rejection = true
                        }
                        if (collect && seen.size < 150) Selector.setupLabel(text)?.let(seen::add)
                    }
                }
                for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
            }
        }
        val millis = SystemClock.uptimeMillis() - start
        if (truncated) return Result(false, "SCAN_TRUNCATED", nodes = nodes, millis = millis)

        val resolved = starts.map { resolve(it, windows) }
        val choice = TargetChooser.choose(resolved.map { it.facts }, labels?.shape)
        val candidate = choice.index?.let { resolved[it].candidate }
        val reason = choice.reason
        return Result(true, reason, waiting = waiting && starts.isEmpty(), offerVisible = starts.isNotEmpty(),
            candidate = candidate, success = success, rejection = rejection, labels = seen.toList(), nodes = nodes, millis = millis)
    }

    private class Raw(val facts: Resolved, val candidate: Candidate)

    /**
     * Node's own click action, else at most three ancestors that tightly wrap the label. If neither exposes one,
     * the match becomes a gesture-fallback option, which additionally requires the label to lie inside the window.
     */
    private fun resolve(m: Match, windows: List<AccessibilityWindowInfo>): Raw {
        val labelBounds = boundsOf(m.node)
        val windowBounds = Rect().also { m.window.getBoundsInScreen(it) }
        var node: AccessibilityNodeInfo? = m.node
        var depth = 0
        while (node != null && depth <= 3) {
            if (node.isClickable && node.actionList.any { it.id == AccessibilityAction.ACTION_CLICK.id }) break
            node = node.parent; depth++
        }
        var click = node?.takeIf { depth <= 3 && it.packageName?.toString() == target }
        if (click != null && depth > 0) {
            val b = boundsOf(click)
            val area = b.width().toLong() * b.height()
            val windowArea = windowBounds.width().toLong() * windowBounds.height()
            // Not a validated ancestor: never clicked directly, so only the text-bounds fallback remains.
            if (!b.contains(labelBounds) || area * 100 > windowArea * 35) click = null
        }
        val cx = labelBounds.centerX(); val cy = labelBounds.centerY()
        val blocked = when {
            !m.node.isEnabled || click?.isEnabled == false -> "TARGET_DISABLED"
            !m.node.isVisibleToUser || click?.isVisibleToUser == false -> "TARGET_HIDDEN"
            !windowBounds.contains(cx, cy) -> "TARGET_OUTSIDE_WINDOW"
            click == null && (labelBounds.isEmpty || !windowBounds.contains(labelBounds)) -> "TARGET_OUTSIDE_WINDOW"
            else -> windows.firstOrNull { w ->
                w.id != m.window.id && w.layer > m.window.layer && Rect().also { w.getBoundsInScreen(it) }.contains(cx, cy)
            }?.let { "TARGET_OBSCURED_T${it.type}" }
        }
        val facts = Resolved(m.source, if (click != null) depth else null, click?.let { box(boundsOf(it)) },
            box(labelBounds), m.window.id, blocked)
        return Raw(facts, Candidate(facts.method, click, m.node, m.source, facts.shape, m.window.id))
    }

    companion object {
        const val NODE_BUDGET = 1500
        const val TIME_BUDGET_MS = 300L
        fun boundsOf(n: AccessibilityNodeInfo) = Rect().also { n.getBoundsInScreen(it) }
        private fun box(r: Rect) = Box(r.left, r.top, r.right, r.bottom)
    }
}
