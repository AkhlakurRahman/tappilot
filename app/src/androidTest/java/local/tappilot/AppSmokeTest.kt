package local.tappilot

import android.test.ActivityInstrumentationTestCase2
import android.widget.TextView
import android.view.View
import android.view.ViewGroup

@Suppress("DEPRECATION")
class AppSmokeTest : ActivityInstrumentationTestCase2<MainActivity>(MainActivity::class.java) {
    fun testStartsOffAndShowsSetup() {
        val activity = activity
        instrumentation.waitForIdleSync()
        val text = allText(activity.window.decorView)
        assertTrue(text.contains("TapPilot"))
        assertTrue(text.contains("OFF"))
        assertTrue(text.contains("Accessibility settings"))
        assertTrue(text.contains("Test success sound"))
    }
    private fun allText(v: View): String = when(v) {
        is TextView -> v.text.toString()
        is ViewGroup -> (0 until v.childCount).joinToString(" ") { allText(v.getChildAt(it)) }
        else -> ""
    }
}
