package local.tappilot

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import local.tappilot.core.Calibration
import local.tappilot.core.State
import java.text.DateFormat
import java.util.Date

/** Status, master switch, observe-only setup, sound tests and technical log. Holds no automation state. */
class MainActivity : Activity() {
    private lateinit var store: Store
    private lateinit var stateText: TextView
    private lateinit var statusText: TextView
    private lateinit var toggle: Button
    private lateinit var toggleHint: TextView
    private lateinit var setupButton: Button
    private lateinit var setupText: TextView
    private lateinit var progressText: TextView
    private lateinit var confirmButton: Button
    private lateinit var profileText: TextView
    private lateinit var soundText: TextView
    private lateinit var logText: TextView
    private lateinit var waitingField: EditText
    private lateinit var successField: EditText
    private lateinit var rejectionField: EditText
    private lateinit var labelRows: LinearLayout
    private val listener = { render() }

    private val green = Color.parseColor("#176658")
    private val ink = Color.parseColor("#1B1F1D")
    private val muted = Color.parseColor("#5B635F")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store.get(this)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(20), dp(18), dp(32)) }
        column.addView(text("TapPilot", 28f, bold = true))
        column.addView(text("Target: ${getString(R.string.target_name)} (${BuildConfig.TARGET_PACKAGE})", 14f, color = muted))

        column.addView(card().apply {
            stateText = text("OFF", 24f, bold = true, color = ink); addView(stateText)
            statusText = text("", 14f, color = muted); addView(statusText)
            toggle = button("Turn Auto-Accept ON", primary = true) { onToggle() }; addView(toggle)
            toggleHint = text("", 13f, color = muted); addView(toggleHint)
        })

        column.addView(card().apply {
            addView(text("Turn on accessibility (once)", 18f, bold = true))
            addView(text("Enable TapPilot under Accessibility › Downloaded apps. If Android says the setting is restricted, " +
                "open App info › ⋮ › Allow restricted settings, then try again.", 14f, color = muted))
            addView(button("Accessibility settings") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
            addView(button("App info (restricted settings)") {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            })
        })

        column.addView(card().apply {
            addView(text("Sound", 18f, bold = true))
            soundText = text("", 14f, color = muted); addView(soundText)
            addView(button("Test success sound") { playTest(SoundNotifier.Tone.SUCCESS) })
            addView(button("Test failure sound") { playTest(SoundNotifier.Tone.REJECTED) })
            addView(button("Test “tap sent” beep") { playTest(SoundNotifier.Tone.TICK) })
            addView(CheckBox(this@MainActivity).apply {
                text = "Beep when a tap was sent but acceptance can't be confirmed"
                isChecked = store.tickOnUnknown
                setOnCheckedChangeListener { _, on -> store.tickOnUnknown = on }
            })
        })

        val advanced = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        column.addView(button("Advanced (optional): custom screen setup") {
            advanced.visibility = if (advanced.visibility == View.GONE) View.VISIBLE else View.GONE
        })
        column.addView(advanced)
        advanced.addView(card().apply {
            addView(text("Custom screen setup (optional)", 18f, bold = true))
            setupText = text("", 14f, color = muted); addView(setupText)
            setupButton = button("Start setup") { onSetupButton() }; addView(setupButton)
            labelRows = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            waitingField = labelRow(labelRows, "Waiting-screen label", Pick.WAITING)
            successField = labelRow(labelRows, "Accepted-screen label", Pick.SUCCESS)
            rejectionField = labelRow(labelRows, "Lost-offer label (optional)", Pick.REJECTION)
            addView(labelRows)
            progressText = text("", 15f, color = ink); addView(progressText)
            confirmButton = button("The tour was really accepted — save setup", primary = true) { onConfirm() }; addView(confirmButton)
            profileText = text("", 14f, color = muted); addView(profileText)
            addView(button("Reset to built-in profile") {
                Hub.service?.off(); store.clearCalibration(); store.log("SETUP_RESET"); render()
            })
        })

        advanced.addView(card().apply {
            addView(text("Technical log (last 50, no screen text)", 18f, bold = true))
            logText = text("", 12f, color = muted).apply { typeface = Typeface.MONOSPACE }; addView(logText)
            addView(button("Clear log") { store.clearLog(); render() })
        })

        setContentView(ScrollView(this).apply { addView(column); isFillViewport = true })
    }

    override fun onStart() { super.onStart(); Hub.listeners += listener; render() }
    override fun onStop() { Hub.listeners -= listener; super.onStop() }

    private fun onToggle() {
        val s = Hub.service ?: return render()
        if (s.state == State.DISARMED || s.state == State.PAUSED) {
            s.arm()?.let { toggleHint.text = it; return }
        } else s.off()
        render()
    }

    private fun onSetupButton() {
        val s = Hub.service ?: return
        if (s.setup == null) {
            s.startSetup()
            val saved = store.calibration(Store.installedVersion(this))
            if (saved != null && waitingField.text.isBlank()) {
                waitingField.setText(saved.waitingText); successField.setText(saved.successText); rejectionField.setText(saved.rejectionText)
            }
        } else s.stopSetup()
        render()
    }

    private fun draft(): Calibration? {
        val recorder = Hub.service?.setup ?: return null
        val c = Calibration(Store.installedVersion(this).orEmpty(), waitingField.text.toString().trim(),
            successField.text.toString().trim(), rejectionField.text.toString().trim())
        return recorder.replay(c)
    }

    private fun onConfirm() {
        val c = draft() ?: return
        if (!c.complete || c.version.isBlank()) return
        AlertDialog.Builder(this)
            .setTitle("Confirm the real result")
            .setMessage("Only continue if ${getString(R.string.target_name)} actually assigned you the tour you tapped. " +
                "TapPilot will treat \"${c.successText}\" appearing after a tap as a confirmed acceptance.")
            .setPositiveButton("Yes, it was accepted") { _, _ ->
                c.confirm()
                store.saveCalibration(c)
                store.log("SETUP_CONFIRMED ${c.shape}")
                Hub.service?.stopSetup()
                render()
            }
            .setNegativeButton("Cancel", null).show()
    }

    private enum class Pick { WAITING, SUCCESS, REJECTION }

    private fun pick(kind: Pick, field: EditText) {
        val hints = Hub.service?.setup?.hints().orEmpty()
        if (hints.isEmpty()) {
            AlertDialog.Builder(this).setMessage("No labels seen yet. Open ${getString(R.string.target_name)} with setup running first.")
                .setPositiveButton("OK", null).show(); return
        }
        val sorted = hints.sortedByDescending {
            when (kind) {
                Pick.WAITING -> (if (it.beforeOffer) 2 else 0) + (if (!it.withOffer) 1 else 0)
                Pick.SUCCESS, Pick.REJECTION -> (if (it.afterOffer) 2 else 0) + (if (!it.beforeOffer && !it.withOffer) 1 else 0)
            }
        }
        val items = sorted.map { h ->
            val tags = listOfNotNull("before offer".takeIf { h.beforeOffer }, "with offer".takeIf { h.withOffer },
                "after offer".takeIf { h.afterOffer })
            "${h.label}   · ${tags.joinToString(", ")}"
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Pick the exact label")
            .setItems(items) { _, i -> field.setText(sorted[i].label) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun playTest(tone: SoundNotifier.Tone) {
        val s = Hub.service
        if (s != null) s.testSound(tone) else SoundNotifier().play("test", tone)
        store.audioTested = true
        render()
    }

    private fun render() {
        val s = Hub.service
        val installed = Store.installedVersion(this)
        val cal = store.calibration(installed)
        val ready = cal?.ready(installed) == true
        val enabledInSettings = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().contains("$packageName/")

        stateText.text = when {
            s == null -> "OFF"
            s.setup != null -> "SETUP — watching only"
            s.state == State.DISARMED -> "OFF"
            s.state == State.WAITING_FOR_BASELINE && !s.targetVisible -> "ON — open ${getString(R.string.target_name)}"
            s.state == State.WAITING_FOR_BASELINE -> "ON — looking for the waiting screen"
            s.state == State.READY -> "READY — will tap Start Tour"
            s.state == State.VERIFYING -> "TAPPED — checking result"
            s.state == State.LATCHED -> "ON TOUR — ready again at the waiting screen"
            s.pauseReason == "SCREEN_OFF" || s.pauseReason == "SCREEN_LOCKED" -> "PAUSED — screen was off; turn ON again"
            else -> "PAUSED — ${s.pauseReason ?: "re-arm needed"}"
        }
        stateText.setTextColor(if (s != null && (s.state == State.READY || s.state == State.VERIFYING)) green else ink)
        statusText.text = buildString {
            appendLine("Service: " + when { s != null -> "connected"; enabledInSettings -> "enabled, not connected yet"; else -> "not enabled" })
            appendLine("Target app: " + (installed ?: "not installed"))
            appendLine("Screen profile: " + when {
                cal == null -> "missing"; !ready -> "custom setup is for another app version"
                store.hasCustomSetup -> "custom setup"; else -> "built-in" })
            if (s != null) {
                appendLine("Target window: " + if (s.targetVisible) "visible" else "not seen")
                s.lastReason?.let { appendLine("Last check: $it") }
                s.lastOutcome?.let { appendLine("Last result: $it") }
                s.lastLatencyMs?.let { appendLine("Last event→tap: $it ms") }
                if (s.scanCount > 0) appendLine("Screen checks: ${s.scanCount}, avg ${s.scanAvgMs} ms, max ${s.scanMaxMs} ms")
            }
            appendLine("Sound tested: " + if (store.audioTested) "yes" else "no")
            append("Today: ${store.count("confirmed")} confirmed · ${store.count("rejected")} not accepted · " +
                "${store.count("unknown")} unverified · ${store.count("failed")} failed")
        }
        val armed = s != null && s.state != State.DISARMED && s.state != State.PAUSED
        toggle.text = if (armed) "Turn Auto-Accept OFF" else "Turn Auto-Accept ON"
        toggle.isEnabled = s != null && (armed || (ready && s.setup == null))
        toggle.alpha = if (toggle.isEnabled) 1f else 0.4f
        if (armed || toggle.isEnabled) toggleHint.text = when {
            s?.waitingTextMissing == true -> "Can't read “${s.waitingText}” on screen yet. Keep ${getString(R.string.target_name)}'s " +
                "waiting screen open. If it is open and this stays, send the log."
            armed -> "Tap to stop immediately. An offer already on screen when you turned ON is not tapped."
            else -> "Then open ${getString(R.string.target_name)}. Each new Start Tour gets tapped once."
        }
        else toggleHint.text = when {
            s == null -> "Enable the accessibility service first (step 1)."
            s.setup != null -> "Finish setup first."
            installed == null -> "${getString(R.string.target_name)} is not installed."
            else -> "This app version has no usable screen profile."
        }

        val recorder = s?.setup
        setupButton.text = if (recorder == null) "Start setup" else "Stop setup"
        setupButton.isEnabled = s != null && !armed
        labelRows.visibility = if (recorder != null) View.VISIBLE else View.GONE
        setupText.text = if (recorder == null)
            "TapPilot watches without tapping while you accept one offer yourself. It learns which on-screen labels mean " +
                "“waiting” and “accepted”. Labels are held in memory only during setup."
        else "1. Open ${getString(R.string.target_name)} and stay on the waiting screen for a few seconds.\n" +
            "2. When an offer arrives, tap Start Tour yourself and wait for the accepted screen.\n" +
            "3. Come back here and pick the labels. All three ticks must be green."
        val d = draft()
        progressText.visibility = if (d != null) View.VISIBLE else View.GONE
        confirmButton.visibility = progressText.visibility
        if (d != null) {
            progressText.text = buildString {
                appendLine(mark(d.sawWaiting) + " Waiting label seen without an offer")
                appendLine(mark(d.sawOffer) + " Start Tour seen with a usable tap" +
                    (if (!d.sawOffer && d.offerUnusable) " — found, but not tappable (${s?.lastReason ?: "no click action"})" else "") +
                    (d.shape?.let { " (${shapeText(it)})" } ?: ""))
                appendLine(mark(d.sawSuccess) + " Accepted label appeared after the offer")
                if (!d.valid) appendLine("Labels must be filled in and all different from each other and from “Start Tour”.")
                if (recorder?.full == true) append("Setup memory is full; stop and start setup again.")
            }.trim()
            confirmButton.isEnabled = d.complete && installed != null
            confirmButton.alpha = if (confirmButton.isEnabled) 1f else 0.4f
        }
        soundText.text = "Plays on media volume; test with your earphones. " + if (cal?.successText.isNullOrBlank())
            "The success chime needs the accepted-screen text, which isn't known yet, so you'll hear the “tap sent” beep instead."
        else "Chime = tour confirmed, two low beeps = lost, beep = tapped but not confirmed."
        profileText.text = if (cal == null) "No profile." else
            (if (store.hasCustomSetup) "Custom:" else "Built-in:") + " waiting “${cal.waitingText}”" + (if (cal.successText.isNotBlank()) ", accepted “${cal.successText}”" else "") +
                (if (cal.rejectionText.isNotBlank()) ", lost “${cal.rejectionText}”" else "") +
                ", app ${cal.version}" + (cal.shape?.let { ", ${shapeText(it)}" } ?: "")

        val fmt = DateFormat.getTimeInstance(DateFormat.MEDIUM)
        logText.text = store.logEntries.asReversed().joinToString("\n") { "${fmt.format(Date(it.time))}  ${it.code}" }.ifEmpty { "Empty" }
    }

    private fun mark(ok: Boolean) = if (ok) "✅" else "⬜"

    /** "TEXT:0" → button tap; "TEXT:G" → fallback screen tap at the text's center. */
    private fun shapeText(shape: String) =
        if (shape.endsWith(":G")) "$shape: screen tap at the text" else "$shape: button tap"

    private fun labelRow(parent: LinearLayout, hint: String, kind: Pick): EditText {
        val field = EditText(this).apply {
            this.hint = hint; isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { render() }
            })
        }
        parent.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(field)
            addView(Button(this@MainActivity).apply { text = "Pick"; setOnClickListener { pick(kind, field) } })
        })
        return field
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(value: String, size: Float, bold: Boolean = false, color: Int = ink) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color); setPadding(0, dp(4), 0, dp(4))
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun button(label: String, primary: Boolean = false, onClick: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; setOnClickListener { onClick() }
        if (primary) {
            background = GradientDrawable().apply { setColor(green); cornerRadius = dp(10).toFloat() }
            setTextColor(Color.WHITE); textSize = 17f; setPadding(dp(12), dp(14), dp(12), dp(14))
        }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(6) }
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(14).toFloat() }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(14) }
    }
}
