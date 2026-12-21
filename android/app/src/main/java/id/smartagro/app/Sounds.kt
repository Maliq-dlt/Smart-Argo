package id.smartagro.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.provider.Settings
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Short interface sounds made in code, so no audio file needs a licence: a soft glide up when something opens, down when
 * it closes, a dry tick for a press. Each is under 120 ms, quiet, and fades in and out so it never clicks. Silent when the
 * phone is on silent or vibrate, or when the system "touch sounds" switch is off.
 */
object UiSounds {
    enum class Cue(val from: Double, val to: Double, val ms: Int) {
        Open(587.33, 880.0, 110), Close(880.0, 587.33, 100), Press(1318.5, 1318.5, 28),
        Linked(349.23, 698.46, 120),
        /** A chart rising into blocks (a low glide up a sixth), and settling flat again. */
        Rise(392.0, 659.25, 118), Settle(659.25, 392.0, 110),
        /** Notch Island: glass cards coming up under the capsule (a soft fourth up), */
        Arrive(698.46, 932.33, 96),
        /** the pile opening into its list and folding back (a wide fifth), */
        Spread(523.25, 783.99, 104), Fold(783.99, 523.25, 92),
        /** and one card swiped away (a short airy fall). */
        Dismiss(1174.66, 880.0, 64),
        /** The crest running out through the page under the island: a low drop of water (a fifth up). */
        Ripple(329.63, 493.88, 118),
        /** A watering note saved, as its ring leaves the button: water poured, a low glide up a major sixth. */
        Watered(293.66, 493.88, 116),
        Confirm(440.0, 659.25, 92),
        /** Sinar landing on the wallet's balance: light, a short bright rise of a fifth. */
        Shine(783.99, 1174.66, 84),
    }

    private const val RATE = 44_100
    private val tracks = HashMap<Cue, AudioTrack>()

    fun play(context: Context, cue: Cue) {
        runCatching {
            val audio = context.getSystemService(AudioManager::class.java) ?: return
            if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            if (Settings.System.getInt(context.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 1) == 0) return
            val track = synchronized(tracks) { tracks.getOrPut(cue) { track(tone(cue)) } }
            track.stop(); track.reloadStaticData(); track.play()
        }
    }

    /** The samples of a cue: a sine gliding [Cue.from] to [Cue.to], 4 ms fade-in, decaying to exactly zero. */
    internal fun tone(cue: Cue): ShortArray {
        val n = RATE * cue.ms / 1000
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / n
            val f = cue.from + (cue.to - cue.from) * (1 - (1 - t) * (1 - t))
            phase += 2 * PI * f / RATE
            val envelope = (i / (RATE * .004)).coerceAtMost(1.0) * exp(-4.5 * t) * (1 - t)
            (sin(phase) * envelope * .16 * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun track(pcm: ShortArray): AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
        .also { it.write(pcm, 0, pcm.size) }
}
