package id.smartagro.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.provider.Settings
import java.util.concurrent.ConcurrentHashMap

object UiSounds {
    enum class Cue(val sound: Int, val volume: Float = .45f) {
        Press(R.raw.sfx_press, .25f), Step(R.raw.sfx_step, .25f),
        Open(R.raw.sfx_open, .35f), Spread(R.raw.sfx_open), Rise(R.raw.sfx_open), Arrive(R.raw.sfx_open),
        Close(R.raw.sfx_close, .35f), Fold(R.raw.sfx_close), Settle(R.raw.sfx_close), Dismiss(R.raw.sfx_close),
        Pull(R.raw.sfx_pull, .35f), Watered(R.raw.sfx_watered), Ripple(R.raw.sfx_ripple),
        Confirm(R.raw.sfx_confirm), Linked(R.raw.sfx_confirm),
        Happy(R.raw.sfx_happy), Shine(R.raw.sfx_happy), Worried(R.raw.sfx_worried),
        Streak(R.raw.sfx_streak, .55f),
    }

    private val ready = ConcurrentHashMap.newKeySet<Int>()
    private val pool by lazy {
        SoundPool.Builder().setMaxStreams(3)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .build().apply {
                setOnLoadCompleteListener { _, id, status -> if (status == 0) ready.add(id) }
            }
    }
    private var samples: Map<Int, Int>? = null

    /** Decodes every file once at launch, so the first press already has its sound (SoundPool loads asynchronously). */
    @Synchronized fun preload(context: Context): Map<Int, Int> = samples ?: Cue.entries.map { it.sound }.distinct()
        .associateWith { pool.load(context.applicationContext, it, 1) }.also { samples = it }

    @Synchronized fun play(context: Context, cue: Cue) {
        runCatching {
            val audio = context.getSystemService(AudioManager::class.java) ?: return
            if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            if (Settings.System.getInt(context.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 1) == 0) return
            val id = preload(context).getValue(cue.sound)
            if (id in ready) pool.play(id, cue.volume, cue.volume, 1, 0, 1f)
        }
    }
}
