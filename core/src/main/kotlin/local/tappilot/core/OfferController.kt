package local.tappilot.core

enum class State { DISARMED, WAITING_FOR_BASELINE, READY, VERIFYING, LATCHED, PAUSED }
enum class Outcome { CONFIRMED_ACCEPTED, REJECTED, UNKNOWN, DISPATCH_FAILED, ABORTED }
data class Observation(val time: Long, val complete: Boolean = true, val waiting: Boolean = false,
    val offer: Boolean = false, val success: Boolean = false, val rejection: Boolean = false)
data class Token(val generation: Long, val attempt: Long)
sealed class Effect {
    data class Attempt(val token: Token) : Effect()
    data class Report(val token: Token, val outcome: Outcome) : Effect()
}

/** Pure reducer. Call only from one serialized owner; timestamps must be monotonic. */
class OfferController(private val verifyMillis: Long = 3000) {
    var state = State.DISARMED; private set
    private var generation = 0L
    private var sequence = 0L
    private var token: Token? = null
    private var waitingSince: Long? = null
    private var deadline = 0L
    private var oldSuccess = false
    private var oldRejection = false
    private var sawSuccess = false
    private var sawRejection = false

    fun arm() { reset(State.WAITING_FOR_BASELINE) }
    fun off() { reset(State.DISARMED) }
    fun pause() { reset(State.PAUSED) }
    private fun reset(next: State) {
        generation++; token = null; waitingSince = null; state = next
    }
    fun isCurrent(t: Token) = t == token && t.generation == generation && state == State.VERIFYING
    val verifying get() = state == State.VERIFYING
    fun dispatchFailed(t: Token): Effect.Report? {
        if (!isCurrent(t)) return null
        state = State.LATCHED
        return Effect.Report(t, Outcome.DISPATCH_FAILED)
    }
    /** Preconditions failed before anything was sent: pause for a supervised re-arm. */
    fun aborted(t: Token): Effect.Report? {
        if (!isCurrent(t)) return null
        reset(State.PAUSED)
        return Effect.Report(t, Outcome.ABORTED)
    }
    fun observe(o: Observation): Effect? {
        if (state == State.DISARMED || state == State.PAUSED) return null
        if (state == State.VERIFYING) {
            if (o.complete) {
                sawSuccess = sawSuccess || (o.success && !oldSuccess)
                sawRejection = sawRejection || (o.rejection && !oldRejection)
            }
            if (o.time >= deadline) {
                state = State.LATCHED; waitingSince = null
                val result = when {
                    sawSuccess && sawRejection -> Outcome.UNKNOWN
                    sawRejection -> Outcome.REJECTED
                    sawSuccess -> Outcome.CONFIRMED_ACCEPTED
                    else -> Outcome.UNKNOWN
                }
                return Effect.Report(requireNotNull(token), result)
            }
            return null
        }
        if (!o.complete) { waitingSince = null; return null }
        if (state == State.WAITING_FOR_BASELINE || state == State.LATCHED) {
            if (o.waiting && !o.offer && !o.success && !o.rejection) {
                val start = waitingSince
                if (start == null) waitingSince = o.time
                else if (o.time - start >= 300) { state = State.READY; waitingSince = null }
            } else waitingSince = null
            return null
        }
        // The offer may appear over a still-visible waiting label; the baseline already required waiting alone.
        if (state == State.READY && o.offer) {
            // Latch before returning an effect: even Android returning false must not cause a retry.
            state = State.VERIFYING
            token = Token(generation, ++sequence)
            oldSuccess = o.success; oldRejection = o.rejection
            sawSuccess = false; sawRejection = false
            deadline = o.time + verifyMillis
            return Effect.Attempt(requireNotNull(token))
        }
        return null
    }
}
