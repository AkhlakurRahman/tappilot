package local.tappilot.core

import org.junit.Assert.*
import org.junit.Test

class TargetChooserTest {
    private val button = Box(100, 1000, 900, 1150)
    private val text = Box(400, 1050, 600, 1100)
    private fun click(depth: Int = 0, box: Box = button, source: String = "TEXT") = Resolved(source, depth, box, text, 1, null)
    private fun gesture(label: Box = text, source: String = "TEXT", window: Int = 1) = Resolved(source, null, null, label, window, null)

    @Test fun nodeClickIsPrimary() {
        val c = TargetChooser.choose(listOf(click()), null)
        assertEquals(0, c.index); assertNull(c.reason)
        assertEquals(Method.CLICK, click().method); assertEquals("TEXT:0", click().shape)
    }
    @Test fun gestureOnlyWhenNoClickActionExists() {
        assertEquals(0, TargetChooser.choose(listOf(gesture()), null).index)
        assertEquals(Method.GESTURE, gesture().method); assertEquals("TEXT:G", gesture().shape)
    }
    @Test fun textInsideClickableControlUsesClickNotGesture() {
        val options = listOf(gesture(source = "TEXT"), click(depth = 0, source = "DESC"))
        assertEquals(1, TargetChooser.choose(options, null).index)
    }
    @Test fun twoDistinctMatchesAreAmbiguous() {
        val other = Box(400, 1500, 600, 1550)
        assertEquals("AMBIGUOUS_TARGET", TargetChooser.choose(listOf(gesture(), gesture(other)), null).reason)
        assertEquals("AMBIGUOUS_TARGET", TargetChooser.choose(listOf(click(), gesture(other)), null).reason)
        assertEquals("AMBIGUOUS_TARGET", TargetChooser.choose(listOf(gesture(), gesture(window = 2)), null).reason)
    }
    @Test fun sameControlSeenTwiceIsOneMatch() {
        assertEquals(0, TargetChooser.choose(listOf(click(), click(depth = 1)), null).index)
        assertEquals(0, TargetChooser.choose(listOf(gesture(), gesture()), null).index)
    }
    @Test fun blockedMatchesNeverFallBackToGesture() {
        val obscured = gesture().copy(blocked = "TARGET_OBSCURED_T3")
        val c = TargetChooser.choose(listOf(obscured), null)
        assertNull(c.index); assertEquals("TARGET_OBSCURED_T3", c.reason)
        assertNull(TargetChooser.choose(listOf(click().copy(blocked = "TARGET_DISABLED")), null).index)
    }
    @Test fun calibratedShapeMustMatch() {
        assertEquals("TARGET_SHAPE_CHANGED", TargetChooser.choose(listOf(gesture()), "TEXT:0").reason)
        assertEquals("TARGET_SHAPE_CHANGED", TargetChooser.choose(listOf(click()), "TEXT:G").reason)
        assertEquals(0, TargetChooser.choose(listOf(gesture()), "TEXT:G").index)
    }
    @Test fun noMatchesIsNotAnError() {
        assertEquals(Choice(null, null), TargetChooser.choose(emptyList(), null))
    }
}
