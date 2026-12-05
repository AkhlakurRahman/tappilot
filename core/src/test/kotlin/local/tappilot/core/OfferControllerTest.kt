package local.tappilot.core

import org.junit.Assert.*
import org.junit.Test

class OfferControllerTest {
    private fun ready(): OfferController = OfferController().also {
        it.arm()
        it.observe(Observation(0, waiting = true))
        it.observe(Observation(350, waiting = true))
        assertEquals(State.READY, it.state)
    }
    @Test fun exactLabelOnly() {
        assertTrue(Selector.matches("  START\n Tour ", "Start Tour"))
        assertFalse(Selector.matches("Restart Tour", "Start Tour"))
        assertFalse(Selector.matches("Start Tour now", "Start Tour"))
        assertFalse(Selector.matches(null, "Start Tour"))
        assertFalse(Selector.matches("", ""))
    }
    @Test fun noActionWithoutArming() {
        assertNull(OfferController().observe(Observation(1000, offer = true)))
    }
    @Test fun armingRequiresTwoCompleteWaitingObservations() {
        val c = OfferController(); c.arm()
        assertNull(c.observe(Observation(1, offer = true)))
        c.observe(Observation(20, waiting = true))
        c.observe(Observation(350, waiting = true, complete = false))
        assertEquals(State.WAITING_FOR_BASELINE, c.state)
        c.observe(Observation(400, waiting = true))
        assertEquals(State.WAITING_FOR_BASELINE, c.state)
        c.observe(Observation(750, waiting = true))
        assertEquals(State.READY, c.state)
    }
    @Test fun longEventStormNeverRetries() {
        val c = ready()
        assertTrue(c.observe(Observation(400, offer = true)) is Effect.Attempt)
        for (t in 500L..10400L step 100) assertFalse(c.observe(Observation(t, offer = true)) is Effect.Attempt)
        assertEquals(State.LATCHED, c.state)
    }
    @Test fun disappearanceDoesNotProveAcceptanceOrNewOffer() {
        val c = ready(); c.observe(Observation(400, offer = true))
        c.observe(Observation(900))
        val result = c.observe(Observation(3400)) as Effect.Report
        assertEquals(Outcome.UNKNOWN, result.outcome)
        assertNull(c.observe(Observation(5000, offer = true)))
    }
    @Test fun confirmedEvidenceProducesOneResult() {
        val c = ready(); c.observe(Observation(400, offer = true))
        c.observe(Observation(500, success = true))
        val result = c.observe(Observation(3400, success = true)) as Effect.Report
        assertEquals(Outcome.CONFIRMED_ACCEPTED, result.outcome)
        assertNull(c.observe(Observation(3500, success = true)))
    }
    @Test fun oldSuccessNeverConfirms() {
        val c = ready(); c.observe(Observation(400, offer = true, success = true))
        assertEquals(Outcome.UNKNOWN, (c.observe(Observation(3400, success = true)) as Effect.Report).outcome)
    }
    @Test fun conflictingEvidenceCannotChimeSuccess() {
        val c = ready(); c.observe(Observation(400, offer = true))
        c.observe(Observation(600, success = true))
        assertEquals(Outcome.UNKNOWN, (c.observe(Observation(3400, rejection = true)) as Effect.Report).outcome)
    }
    @Test fun rejectionIsSeparateFromDispatchFailure() {
        val c = ready(); val attempt = c.observe(Observation(400, offer = true)) as Effect.Attempt
        assertEquals(Outcome.DISPATCH_FAILED, c.dispatchFailed(attempt.token)?.outcome)
        assertNull(c.observe(Observation(5000, offer = true)))
    }
    @Test fun offerOverStillVisibleWaitingLabelIsAttemptedOnce() {
        val c = ready()
        assertTrue(c.observe(Observation(400, waiting = true, offer = true)) is Effect.Attempt)
        assertNull(c.observe(Observation(500, waiting = true, offer = true)))
    }
    @Test fun abortBeforeDispatchPausesWithoutRetry() {
        val c = ready(); val attempt = c.observe(Observation(400, offer = true)) as Effect.Attempt
        assertEquals(Outcome.ABORTED, c.aborted(attempt.token)?.outcome)
        assertEquals(State.PAUSED, c.state)
        assertNull(c.observe(Observation(500, offer = true)))
        assertNull(c.aborted(attempt.token))
    }
    @Test fun offInvalidatesPendingActionAndResults() {
        val c = ready(); val attempt = c.observe(Observation(400, offer = true)) as Effect.Attempt
        c.off()
        assertFalse(c.isCurrent(attempt.token))
        assertNull(c.observe(Observation(4000, success = true)))
        assertNull(c.dispatchFailed(attempt.token))
    }
    @Test fun newOfferNeedsValidatedWaitingBoundary() {
        val c = ready(); c.observe(Observation(400, offer = true)); c.observe(Observation(3400))
        c.observe(Observation(4000, waiting = true)); c.observe(Observation(4350, waiting = true))
        assertTrue(c.observe(Observation(4500, offer = true)) is Effect.Attempt)
    }
    @Test fun contextLossPausesAndRejectsLateEvidence() {
        val c = ready(); val attempt = c.observe(Observation(400, offer = true)) as Effect.Attempt
        c.pause()
        assertFalse(c.isCurrent(attempt.token))
        assertNull(c.observe(Observation(3400, success = true)))
        assertEquals(State.PAUSED, c.state)
    }
    @Test fun incompleteSuccessIsNotEvidence() {
        val c = ready(); c.observe(Observation(400, offer = true))
        assertEquals(Outcome.UNKNOWN, (c.observe(Observation(3400, success = true, complete = false)) as Effect.Report).outcome)
    }
    /**
     * Real Fleetlery cycle from the owner's screenshots: offer → in-tour screen ("Slide when arrived", map or
     * expanded sheet) for a whole delivery, Fleetlery sometimes hidden behind navigation → waiting screen again.
     * Nothing during the tour may tap; only the waiting text on its own re-arms.
     */
    @Test fun deliveryCycleStaysLatchedUntilWaitingScreenReturns() {
        val c = ready()
        assertTrue(c.observe(Observation(400, offer = true)) is Effect.Attempt)
        c.observe(Observation(900, success = true))
        assertEquals(Outcome.CONFIRMED_ACCEPTED, (c.observe(Observation(3400, success = true)) as Effect.Report).outcome)
        var t = 4000L
        while (t < 30 * 60_000L) {                       // 30 minutes on tour
            assertNull(c.observe(Observation(t, success = true)))
            assertNull(c.observe(Observation(t + 100, complete = false)))   // navigation app in front
            assertNull("a Start tour seen mid-tour is not a new episode", c.observe(Observation(t + 200, offer = true)))
            t += 1000
        }
        assertEquals(State.LATCHED, c.state)
        c.observe(Observation(t, waiting = true))
        assertNull("one waiting frame is not a boundary", c.observe(Observation(t + 100, offer = true)))
        c.observe(Observation(t + 200, waiting = true)); c.observe(Observation(t + 550, waiting = true))
        assertEquals(State.READY, c.state)
        assertTrue(c.observe(Observation(t + 600, offer = true)) is Effect.Attempt)
    }
    @Test fun waitingTextTogetherWithTourScreenIsNotABoundary() {
        val c = ready(); c.observe(Observation(400, offer = true)); c.observe(Observation(3400))
        c.observe(Observation(4000, waiting = true, success = true)); c.observe(Observation(4400, waiting = true, success = true))
        assertEquals(State.LATCHED, c.state)
        assertNull(c.observe(Observation(4500, offer = true)))
    }
    @Test fun syntheticHundredOffersHaveOneAttemptEach() {
        val c = ready(); var time = 1000L
        repeat(100) {
            assertTrue(c.observe(Observation(time, offer = true)) is Effect.Attempt)
            repeat(50) { assertNull(c.observe(Observation(time + it + 1, offer = true))) }
            assertEquals(Outcome.CONFIRMED_ACCEPTED, (c.observe(Observation(time + 3000, success = true)) as Effect.Report).outcome)
            c.observe(Observation(time + 3100, waiting = true)); c.observe(Observation(time + 3450, waiting = true))
            time += 4000
        }
    }
}
