package id.smartagro.app

import android.content.Context
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import java.util.concurrent.ConcurrentHashMap

object UiSounds {
    enum class Cue(val sound: Int, val volume: Float = .45f) {
        Press(R.raw.sfx_press, .25f), Step(R.raw.sfx_step, .25f),
        Open(R.raw.sfx_open, .35f), Spread(R.raw.sfx_open), Rise(R.raw.sfx_open), Arrive(R.raw.sfx_open),
        Close(R.raw.sfx_close, .35f), Fold(R.raw.sfx_close), Settle(R.raw.sfx_close), Dismiss(R.raw.sfx_close),
        Pull(R.raw.sfx_pull, .35f), Watered(R.raw.sfx_watered), Ripple(R.raw.sfx_ripple),
        Pour(R.raw.sfx_pour, .6f), PourShort(R.raw.sfx_pour_short, .55f),
        Confirm(R.raw.sfx_confirm), Linked(R.raw.sfx_confirm),
        Happy(R.raw.sfx_happy), Shine(R.raw.sfx_happy), Worried(R.raw.sfx_worried),
        Streak(R.raw.sfx_streak, .55f), Rain(R.raw.sfx_rain, .35f), Thunder(R.raw.sfx_thunder, .35f),
    }

    private val ready = ConcurrentHashMap.newKeySet<Int>()
    private val pool by lazy {
        SoundPool.Builder().setMaxStreams(3)
            // Media volume, not the system stream: on many phones (HyperOS) that one follows "touch sounds" and stays low,
            // so on a real phone the sounds never played. Silent, vibrate and Do Not Disturb still mute them (soundAllowed).
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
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
            if (!Appearance.sounds) return
            val audio = context.getSystemService(AudioManager::class.java)
            val filter = context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter
            if (!soundAllowed(audio?.ringerMode, filter)) return
            val id = preload(context).getValue(cue.sound)
            if (id in ready) pool.play(id, cue.volume, cue.volume, 1, 0, 1f)
        }
    }
}

/** Quiet like the phone: silent or vibrate, or Do Not Disturb on, means no interface sounds (media volume decides the rest). */
internal fun soundAllowed(ringerMode: Int?, interruptionFilter: Int?) =
    (ringerMode == null || ringerMode == AudioManager.RINGER_MODE_NORMAL) &&
        (interruptionFilter == null || interruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL ||
            interruptionFilter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN)
