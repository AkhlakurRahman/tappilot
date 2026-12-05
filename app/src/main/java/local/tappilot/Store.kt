package local.tappilot

import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import local.tappilot.core.Calibration
import local.tappilot.core.EventHistory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Non-sensitive settings, confirmed setup labels, daily counters and a bounded technical log. Backup is disabled. */
class Store private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("tappilot", Context.MODE_PRIVATE)
    private val history = EventHistory()
    private var lastCode = ""
    private var lastCodeTime = 0L

    init {
        prefs.getString("log", "").orEmpty().lineSequence().forEach { line ->
            val cut = line.indexOf('|')
            if (cut > 0) line.substring(0, cut).toLongOrNull()?.let { history.add(it, line.substring(cut + 1)) }
        }
    }

    val hasCustomSetup get() = prefs.getBoolean("cal.confirmed", false)

    /**
     * Custom setup if the owner saved one, else the built-in profile (waiting text from the build, for the
     * installed target version; a target update while armed still pauses). Start Tour may be tapped either way.
     */
    fun calibration(installed: String?): Calibration? {
        if (!hasCustomSetup) {
            if (installed == null || BuildConfig.WAITING_TEXT.isBlank()) return null
            return Calibration(installed, BuildConfig.WAITING_TEXT, BuildConfig.SUCCESS_TEXT, BuildConfig.REJECTION_TEXT,
                shape = null, sawWaiting = true, sawOffer = true, sawSuccess = true, confirmed = true)
        }
        return Calibration(prefs.getString("cal.version", "").orEmpty(), prefs.getString("cal.waiting", "").orEmpty(),
            prefs.getString("cal.success", "").orEmpty(), prefs.getString("cal.rejection", "").orEmpty(),
            shape = prefs.getString("cal.shape", null), sawWaiting = true, sawOffer = true, sawSuccess = true, confirmed = true)
    }
    fun saveCalibration(c: Calibration) {
        prefs.edit().putBoolean("cal.confirmed", c.confirmed).putString("cal.version", c.version)
            .putString("cal.waiting", c.waitingText).putString("cal.success", c.successText)
            .putString("cal.rejection", c.rejectionText).putString("cal.shape", c.shape).apply()
    }
    fun clearCalibration() {
        prefs.edit().remove("cal.confirmed").remove("cal.version").remove("cal.waiting").remove("cal.success")
            .remove("cal.rejection").remove("cal.shape").apply()
    }

    var tickOnUnknown: Boolean
        get() = prefs.getBoolean("tickOnUnknown", true)
        set(v) { prefs.edit().putBoolean("tickOnUnknown", v).apply() }
    var audioTested: Boolean
        get() = prefs.getBoolean("audioTested", false)
        set(v) { prefs.edit().putBoolean("audioTested", v).apply() }

    private fun today() = SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())
    fun count(kind: String): Int = if (prefs.getString("day", "") == today()) prefs.getInt("n.$kind", 0) else 0
    fun increment(kind: String) {
        val e = prefs.edit()
        if (prefs.getString("day", "") != today()) {
            listOf("confirmed", "rejected", "unknown", "failed").forEach { e.remove("n.$it") }
            e.putString("day", today())
        }
        e.putInt("n.$kind", count(kind) + 1).apply()
    }

    /** Technical codes only, never screen text. Repeats of the same code within 15 s are dropped. */
    fun log(code: String) {
        val now = SystemClock.elapsedRealtime()
        if (code == lastCode && now - lastCodeTime < 15_000) return
        lastCode = code; lastCodeTime = now
        history.add(System.currentTimeMillis(), code)
        prefs.edit().putString("log", history.entries.joinToString("\n") { "${it.time}|${it.code}" }).apply()
    }
    val logEntries get() = history.entries
    fun clearLog() { history.clear(); lastCode = ""; prefs.edit().remove("log").apply() }

    companion object {
        private var instance: Store? = null
        /** One instance per process so the service and the status screen share the same log. */
        fun get(context: Context): Store = instance ?: Store(context).also { instance = it }

        /** "versionName (versionCode)" of the one build-time target package, or null if not installed. */
        fun installedVersion(context: Context): String? = try {
            val info = context.packageManager.getPackageInfo(BuildConfig.TARGET_PACKAGE, 0)
            "${info.versionName} (${info.longVersionCode})"
        } catch (e: PackageManager.NameNotFoundException) { null }
    }
}
