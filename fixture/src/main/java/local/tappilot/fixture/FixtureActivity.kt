package local.tappilot.fixture

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Synthetic target for rehearsing TapPilot. Screens: waiting → offer (Start Tour) → loading → accepted or lost.
 * Counts taps per offer so duplicate actions are visible.
 */
@android.annotation.SuppressLint("ClickableViewAccessibility", "SetTextI18n")
class FixtureActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var headline: TextView
    private lateinit var detail: TextView
    private lateinit var slot: FrameLayout
    private lateinit var controls: LinearLayout
    private lateinit var loseNext: CheckBox
    private lateinit var nested: CheckBox
    private lateinit var touchOnly: CheckBox
    private lateinit var repeat: CheckBox
    private lateinit var counter: TextView
    private var offers = 0
    private var tapsThisOffer = 0
    private var totalTaps = 0
    private var duplicates = 0
    private var accepted = 0
    private var lost = 0
    private var expired = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(28), dp(20), dp(20)) }
        column.addView(TextView(this).apply { text = "Test Offers (synthetic)"; textSize = 14f; setTextColor(Color.GRAY) })
        headline = TextView(this).apply { textSize = 26f; typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(12), 0, dp(4)) }
        detail = TextView(this).apply { textSize = 16f; setTextColor(Color.DKGRAY) }
        slot = FrameLayout(this).apply { minimumHeight = dp(90); setPadding(0, dp(16), 0, dp(16)) }
        counter = TextView(this).apply { textSize = 14f; typeface = Typeface.MONOSPACE }
        controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        controls.addView(Button(this).apply { text = "Send offer in 3 s"; isAllCaps = false; setOnClickListener { scheduleOffer(3000) } })
        loseNext = CheckBox(this).apply { text = "Next offer is lost to another rider" }
        nested = CheckBox(this).apply { text = "Nested button (text inside a tappable card)" }
        touchOnly = CheckBox(this).apply { text = "Touch-only button (no tap action; tests screen-tap fallback)" }
        repeat = CheckBox(this).apply {
            text = "Repeat automatically (offer every ~8 s, every 4th lost)"
            setOnCheckedChangeListener { _, on -> if (on) scheduleOffer(4000) else handler.removeCallbacksAndMessages(null) }
        }
        controls.addView(loseNext); controls.addView(nested); controls.addView(touchOnly); controls.addView(repeat)
        listOf(headline, detail, slot, counter, controls).forEach(column::addView)
        setContentView(column)
        showWaiting()
    }

    private fun scheduleOffer(delay: Long) { handler.removeCallbacksAndMessages(null); handler.postDelayed({ showOffer() }, delay) }

    private fun showWaiting() {
        headline.text = "Waiting for offers"
        detail.text = "Keep this screen open."
        slot.removeAllViews()
        controls.visibility = View.VISIBLE
        updateCounter()
    }

    private fun showOffer() {
        offers++; tapsThisOffer = 0
        headline.text = "New tour offer"
        detail.text = "Pickup in 4 min · 2 stops"
        controls.visibility = View.GONE
        slot.removeAllViews()
        val black = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = dp(12).toFloat() }
        val onTap = View.OnClickListener { onStartTour() }
        if (touchOnly.isChecked) {
            // Reacts to a real touch but exposes no accessibility click action, like some custom-drawn buttons.
            slot.addView(TextView(this).apply {
                text = "Start Tour"; textSize = 20f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; background = black
                setPadding(0, dp(18), 0, dp(18))
                setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_UP) onStartTour(); true }
            })
        } else if (nested.isChecked) {
            slot.addView(FrameLayout(this).apply {
                background = black; isClickable = true; setOnClickListener(onTap)
                addView(TextView(this@FixtureActivity).apply {
                    text = "Start Tour"; textSize = 20f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                    setPadding(0, dp(18), 0, dp(18))
                })
            })
        } else {
            slot.addView(Button(this).apply {
                text = "Start Tour"; isAllCaps = false; textSize = 20f; setTextColor(Color.WHITE); background = black
                setPadding(0, dp(18), 0, dp(18)); setOnClickListener(onTap)
            })
        }
        updateCounter()
        handler.postDelayed({ expired++; showWaiting(); if (repeat.isChecked) scheduleOffer(4000) }, 15_000)
    }

    private fun onStartTour() {
        tapsThisOffer++; totalTaps++
        if (tapsThisOffer > 1) { duplicates++; updateCounter(); return }
        handler.removeCallbacksAndMessages(null)
        val lose = loseNext.isChecked || (repeat.isChecked && offers % 4 == 0)
        loseNext.isChecked = false
        // Start Tour stays visible while loading, like a slow server: a second tap here is counted as a duplicate.
        headline.text = "Loading…"; detail.text = ""
        updateCounter()
        handler.postDelayed({
            if (lose) { lost++; headline.text = "Offer already taken"; detail.text = "Another rider accepted first." }
            else { accepted++; headline.text = "Tour acceptance confirmed"; detail.text = "Head to the pickup." }
            slot.removeAllViews()
            slot.addView(Button(this).apply { text = "Back to waiting"; isAllCaps = false; setOnClickListener { handler.removeCallbacksAndMessages(null); showWaiting() } })
            updateCounter()
            if (repeat.isChecked) handler.postDelayed({ showWaiting(); scheduleOffer(4000) }, 3000)
        }, 700)
    }

    private fun updateCounter() {
        counter.text = "Offers $offers · accepted $accepted · lost $lost · expired $expired\n" +
            "Taps: total $totalTaps · this offer $tapsThisOffer · DUPLICATES $duplicates"
        counter.setTextColor(if (duplicates > 0) Color.RED else Color.DKGRAY)
    }

    override fun onDestroy() { handler.removeCallbacksAndMessages(null); super.onDestroy() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
