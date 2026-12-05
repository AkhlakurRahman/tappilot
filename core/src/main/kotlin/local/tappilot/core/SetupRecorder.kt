package local.tappilot.core

import java.util.Locale

data class LabelHint(val label: String, val beforeOffer: Boolean, val withOffer: Boolean, val afterOffer: Boolean)

/**
 * In-memory record of one observe-only setup session: which short labels were visible, and whether
 * Start Tour was present. Never persisted or logged; discarded when setup ends.
 */
class SetupRecorder(private val maxLabels: Int = 150, private val maxSnapshots: Int = 3000) {
    private data class Snapshot(val ids: Set<Int>, val offer: Boolean, val shape: String?)
    private val labels = ArrayList<String>()
    private val index = HashMap<String, Int>()
    private val snapshots = ArrayList<Snapshot>()
    var full = false; private set
    val offersSeen get() = snapshots.count { it.offer }

    fun record(visibleLabels: Collection<String>, offer: Boolean, shape: String?) {
        val ids = visibleLabels.mapNotNull { intern(it) }.toSet()
        val s = Snapshot(ids, offer, shape)
        if (snapshots.lastOrNull() == s) return
        if (snapshots.size >= maxSnapshots) { full = true; return }
        snapshots += s
    }

    private fun intern(raw: String): Int? {
        val label = Selector.setupLabel(raw) ?: return null
        val key = label.lowercase(Locale.ROOT)
        index[key]?.let { return it }
        if (labels.size >= maxLabels) return null
        labels += label; index[key] = labels.size - 1
        return labels.size - 1
    }

    fun hints(): List<LabelHint> {
        val first = snapshots.indexOfFirst { it.offer }
        val last = snapshots.indexOfLast { it.offer }
        return labels.indices.map { id ->
            val seen = snapshots.withIndex().filter { id in it.value.ids }
            LabelHint(labels[id],
                beforeOffer = seen.any { !it.value.offer && (first < 0 || it.index < first) },
                withOffer = seen.any { it.value.offer },
                afterOffer = last >= 0 && seen.any { it.index > last && !it.value.offer })
        }
    }

    /** Replays the session against owner-chosen labels. */
    fun replay(c: Calibration): Calibration {
        fun has(s: Snapshot, label: String) = label.isNotBlank() &&
            index[Selector.normalize(label).lowercase(Locale.ROOT)]?.let { it in s.ids } == true
        for (s in snapshots) c.observe(waiting = has(s, c.waitingText), offer = s.offer,
            success = has(s, c.successText), rejection = has(s, c.rejectionText), offerShape = s.shape)
        return c
    }
}
