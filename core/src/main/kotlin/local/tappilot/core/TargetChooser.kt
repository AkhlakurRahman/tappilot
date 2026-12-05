package local.tappilot.core

enum class Method { CLICK, GESTURE }

data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2
    val empty get() = right <= left || bottom <= top
    fun contains(x: Int, y: Int) = x in left until right && y in top until bottom
}

/**
 * One exact Start Tour match after click-target resolution. [depth] is the node (0) or validated ancestor (1..3)
 * exposing a click action; null means none does, so only the text-bounds gesture fallback applies.
 */
data class Resolved(val source: String, val depth: Int?, val click: Box?, val label: Box, val window: Int, val blocked: String?) {
    val method get() = if (depth != null) Method.CLICK else Method.GESTURE
    val shape get() = "$source:${depth ?: "G"}"
}

data class Choice(val index: Int?, val reason: String?)

object TargetChooser {
    /** Node click is primary; a gesture is chosen only if exactly one valid match exists and none is clickable. */
    fun choose(options: List<Resolved>, expectedShape: String?): Choice {
        if (options.isEmpty()) return Choice(null, null)
        val usable = options.withIndex().filter { it.value.blocked == null }
        val clicks = usable.filter { it.value.depth != null }.sortedBy { it.value.depth }
            .distinctBy { it.value.window to it.value.click }
        // A description/text match that lies inside an already clickable control is the same control.
        val gestures = usable.filter { it.value.depth == null }
            .filter { g -> clicks.none { c -> c.value.window == g.value.window &&
                c.value.click!!.contains(g.value.label.centerX, g.value.label.centerY) } }
            .distinctBy { it.value.window to it.value.label }
        val all = clicks + gestures
        return when {
            all.size > 1 -> Choice(null, "AMBIGUOUS_TARGET")
            all.isEmpty() -> Choice(null, options.firstNotNullOfOrNull { it.blocked } ?: "NO_CLICK_ACTION")
            expectedShape != null && all[0].value.shape != expectedShape -> Choice(null, "TARGET_SHAPE_CHANGED")
            else -> Choice(all[0].index, null)
        }
    }
}
