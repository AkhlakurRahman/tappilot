package local.tappilot.core

import org.junit.Assert.*
import org.junit.Test

class GuardTest {
    @Test fun calibrationRequiresAllEvidenceAndOwnerConfirmation() {
        val c = Calibration("10", "Waiting", "Accepted", "Lost")
        assertFalse(c.ready("10"))
        c.observe(waiting = true, offer = false, success = false)
        c.observe(waiting = false, offer = true, success = false)
        c.observe(waiting = false, offer = false, success = true)
        assertFalse(c.ready("10"))
        c.confirm()
        assertTrue(c.ready("10"))
        assertFalse(c.ready("11"))
    }
    @Test fun successBeforeOfferDoesNotCalibrate() {
        val c = Calibration("10", "Waiting", "Accepted", "")
        c.observe(true, false, true); c.observe(false, true, false); c.confirm()
        assertFalse(c.ready("10"))
    }
    @Test fun selectorsMustBeDistinctAndNonempty() {
        assertFalse(Calibration("10", "Start Tour", "Accepted", "").valid)
        assertFalse(Calibration("10", "", "Accepted", "").valid)
        assertTrue("accepted text is optional", Calibration("10", "Waiting", "", "").valid)
        assertFalse(Calibration("10", "Waiting", "Accepted", "Accepted").valid)
        val blankVersion = Calibration("", "Waiting", "Accepted", "")
        blankVersion.observe(true, false, false); blankVersion.observe(false, true, false); blankVersion.observe(false, false, true)
        blankVersion.confirm()
        assertFalse(blankVersion.ready(""))
    }
    @Test fun offerWithoutUsableTapActionNeverCalibrates() {
        val c = Calibration("10", "Waiting", "Accepted", "")
        c.observe(true, false, false); c.observe(false, true, false, offerShape = null); c.observe(false, false, true)
        assertTrue(c.offerUnusable); assertFalse(c.complete)
    }
    @Test fun lostOfferOrReturnToWaitingNeedsAFreshOffer() {
        val c = Calibration("10", "Waiting", "Accepted", "Lost")
        c.observe(true, false, false); c.observe(false, true, false)
        c.observe(false, false, false, rejection = true); c.observe(false, false, true)
        assertFalse(c.complete)
        c.observe(true, false, false); c.observe(false, true, false, offerShape = "DESC:1"); c.observe(false, false, true)
        assertTrue(c.complete); assertEquals("DESC:1", c.shape)
    }
    @Test fun setupReplayUsesChosenLabelsAndHintsOrdering() {
        val r = SetupRecorder()
        r.record(listOf("Waiting for offers", "Menu"), offer = false, shape = null)
        r.record(listOf("Menu", "New offer", "Anna Street 12"), offer = true, shape = "TEXT:0")
        r.record(listOf("Menu", "Loading"), offer = false, shape = null)
        r.record(listOf("Menu", "Tour accepted"), offer = false, shape = null)
        val hints = r.hints().associateBy { it.label }
        assertFalse("labels with digits are never offered", hints.containsKey("Anna Street 12"))
        assertTrue(hints.getValue("Waiting for offers").beforeOffer)
        assertTrue(hints.getValue("Tour accepted").afterOffer)
        assertFalse(hints.getValue("Tour accepted").beforeOffer)
        assertTrue(hints.getValue("Menu").withOffer)
        assertTrue(r.replay(Calibration("1", "waiting  FOR offers", "Tour accepted", "")).complete)
        assertFalse("a label present throughout is not success evidence",
            r.replay(Calibration("1", "Waiting for offers", "Menu", "")).complete)
    }
    @Test fun foreignDisabledHiddenAndObscuredCandidatesAreRejected() {
        val good = NodeFacts("target.app", "Start Tour", true, true, true, true)
        assertTrue(Selector.actionable(good, "target.app"))
        assertFalse(Selector.actionable(good.copy(packageName="other.app"), "target.app"))
        assertFalse(Selector.actionable(good.copy(enabled=false), "target.app"))
        assertFalse(Selector.actionable(good.copy(visible=false), "target.app"))
        assertFalse(Selector.actionable(good.copy(unobscured=false), "target.app"))
        assertFalse(Selector.actionable(good.copy(clickable=false), "target.app"))
    }
    @Test fun hundredLogsKeepOnlyLatestFifty() {
        val log = EventHistory()
        repeat(100) { log.add(it.toLong(), "NO_TARGET") }
        assertEquals(50, log.entries.size)
        assertEquals(50L, log.entries.first().time)
        log.clear(); assertTrue(log.entries.isEmpty())
    }
}
