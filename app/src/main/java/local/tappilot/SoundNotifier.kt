package local.tappilot

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Preloaded, locally generated tones on the media stream. One sound per key. */
class SoundNotifier {
    enum class Tone { SUCCESS, REJECTED, TICK }
    private val rate = 44_100
    private val handler = Handler(Looper.getMainLooper())
    private val played = LinkedHashSet<String>()
    private val tones = mapOf(
        Tone.SUCCESS to render(listOf(880.0 to 110, 0.0 to 25, 1318.5 to 220)),
        Tone.REJECTED to render(listOf(294.0 to 170, 0.0 to 110, 294.0 to 170)),
        Tone.TICK to render(listOf(1046.5 to 140)),
    )

    private fun render(parts: List<Pair<Double, Int>>): ShortArray {
        val out = ArrayList<Short>()
        for ((freq, ms) in parts) {
            val n = rate * ms / 1000
            val fade = min(n / 4, rate / 100)
            for (i in 0 until n) {
                val env = min(1.0, min(i, n - 1 - i).toDouble() / fade.coerceAtLeast(1))
                val v = if (freq == 0.0) 0.0 else sin(2 * PI * freq * i / rate) * env * 0.6
                out += (v * Short.MAX_VALUE).toInt().toShort()
            }
        }
        return out.toShortArray()
    }

    /** Returns false if [key] was already played (deduplicates results per attempt). */
    fun play(key: String, tone: Tone): Boolean {
        if (!played.add(key)) return false
        while (played.size > 64) played.remove(played.first())
        val data = tones.getValue(tone)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(data.size * 2).build()
        } catch (e: Exception) { return false }
        track.write(data, 0, data.size)
        track.play()
        handler.postDelayed({ track.release() }, data.size * 1000L / rate + 300)
        return true
    }
}
