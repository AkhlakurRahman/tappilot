package local.tappilot.core

data class NodeFacts(val packageName: String?, val label: String?, val enabled: Boolean,
    val visible: Boolean, val clickable: Boolean, val unobscured: Boolean)
object Selector {
    const val START_TOUR = "Start Tour"
    private val spaces = Regex("\\s+")
    private val digits = Regex("\\d")
    fun normalize(text: String?) = text?.trim()?.replace(spaces, " ").orEmpty()
    fun matches(text: String?, expected: String): Boolean =
        expected.isNotBlank() && normalize(text).equals(normalize(expected), ignoreCase = true)
    fun actionable(n: NodeFacts, target: String) = n.packageName == target &&
        matches(n.label, START_TOUR) && n.enabled && n.visible && n.clickable && n.unobscured
    /** Setup only offers short static labels; digits usually mean names, addresses, times or prices. */
    fun setupLabel(text: String?): String? {
        val n = normalize(text)
        return n.takeIf { it.length in 2..40 && !digits.containsMatchIn(it) && !matches(it, START_TOUR) }
    }
}
