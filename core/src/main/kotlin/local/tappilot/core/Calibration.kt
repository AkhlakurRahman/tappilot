package local.tappilot.core

/**
 * Owner-chosen generic labels plus the observed Start Tour tap shape; exact package fixed at build time.
 * Only booleans and the shape ("TEXT:0", "DESC:1", ...) are derived from the screen.
 */
class Calibration(val version: String, val waitingText: String, val successText: String, val rejectionText: String,
    var shape: String? = null, var sawWaiting: Boolean = false, var sawOffer: Boolean = false,
    var sawSuccess: Boolean = false, var confirmed: Boolean = false) {
    /** Start Tour was visible but no unique, usable tap action was found for it. */
    var offerUnusable = false; private set

    val valid: Boolean get() {
        // Waiting text is required (it separates offers); accepted/lost texts are optional result evidence.
        val labels = listOf(Selector.START_TOUR, waitingText) + listOf(successText, rejectionText).filter { it.isNotBlank() }
        return labels.all { it.isNotBlank() && it.length <= 120 } &&
            labels.map { Selector.normalize(it).lowercase(java.util.Locale.ROOT) }.distinct().size == labels.size
    }
    val complete get() = valid && sawWaiting && sawOffer && sawSuccess

    /** Requires a clean waiting -> usable offer -> new success sequence. Frozen once success is seen. */
    fun observe(waiting: Boolean, offer: Boolean, success: Boolean, rejection: Boolean = false, offerShape: String? = "TEXT:0") {
        if (!valid || sawSuccess) return
        if (waiting && !offer && !success) { sawWaiting = true; sawOffer = false; shape = null }
        if (offer && offerShape == null) offerUnusable = true
        if (sawWaiting && offer && offerShape != null && !success) { sawOffer = true; shape = offerShape }
        if (sawOffer && rejection && !success) { sawOffer = false; shape = null }
        if (sawOffer && success && !offer) sawSuccess = true
    }
    fun confirm() { confirmed = complete && version.isNotBlank() }
    fun ready(installedVersion: String?) = confirmed && complete && version.isNotBlank() && version == installedVersion
}
