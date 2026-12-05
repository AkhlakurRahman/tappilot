package local.tappilot.core

data class TechnicalEvent(val time: Long, val code: String)
class EventHistory {
    private val buffer = ArrayDeque<TechnicalEvent>()
    val entries get() = buffer.toList()
    fun add(time: Long, code: String) {
        buffer.addLast(TechnicalEvent(time, code))
        while (buffer.size > 50) buffer.removeFirst()
    }
    fun clear() = buffer.clear()
}
