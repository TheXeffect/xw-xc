// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.dolphinemu.dolphinemu.features.settings.model.IntSetting
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * X-Wii / X-Cube library UI sound effects.
 *
 * Xue asked for a sound when moving the D-pad / changing the
 * selected game in the library, and a different sound when
 * clicking / selecting (confirming) something - plus a small pack
 * of Pepper-made sounds to choose from in Settings -> Interface
 * ("Move Sound" and "Confirm Sound" pickers, each with an Off
 * entry; the stored ids are IntSetting.MAIN_UI_MOVE_SOUND /
 * MAIN_UI_CONFIRM_SOUND). Playback loudness is scaled by the
 * "Sound Effects Volume" slider (IntSetting.MAIN_UI_SOUND_VOLUME,
 * 0-100%).
 *
 * Stage 9.5 (item 2): the Stage 9.4 pack is DELETED wholesale,
 * again. Xue's v21 feedback was that the confirm sound did not
 * feel new enough and that he wants the sounds improved. This
 * pack is built around one hard rule from Xue: THE MOVE SOUND
 * AND THE CONFIRM SOUND MUST BE CLEARLY DIFFERENT FROM EACH
 * OTHER - so the pack has two families that never blur together:
 *
 * - NAVIGATION family (short, dry, low, percussive - for moving):
 *   - PEBBLE TAP (the move default): a tiny stone click - a
 *     60 ms noise tick over a fast-decaying low ping. No melody,
 *     no shimmer.
 *   - BAMBOO TICK: a crisp woody tick, pitch dropping
 *     950 -> 470 Hz in 75 ms.
 *   - SOFT THUMP: a muted low bump (175 -> 62 Hz) with a soft
 *     attack - felt more than heard.
 *   - LEAF RUSTLE: 150 ms of darkening filtered noise, a dry
 *     swish with no tone at all.
 * - CONFIRM family (bright, melodic, rewarding - for selecting):
 *   - STARDUST TWINKLE (the confirm default): a FRESH magic
 *     sparkle - a soft sine glissando sweeping up (900 -> 2600
 *     Hz) while six tiny high bells twinkle at scattered,
 *     irregular moments over a warm C6 anchor bell. It is NOT
 *     the Stage 9.4 Magic Sparkle (that was a straight rising
 *     bell arpeggio); this one glides and sparkles instead.
 *   - AURORA CHIME: two high bells (E6 + B6) with detuned twins
 *     that beat slowly against each other - a calm, airy chime
 *     with a long tail.
 *   - TWINKLE CASCADE: three small bright bells stepping down
 *     (G6 -> E6 -> C6) in quick succession, like sparkles
 *     falling.
 *
 * Every sound is SYNTHESIZED here sample by sample at play time.
 * No audio files are bundled with the app and nothing is recorded
 * from anywhere. Samples are cached after first use and played
 * through a throwaway AudioTrack as sonification audio, so the
 * sounds behave like system UI sounds (media volume, no audio
 * focus stealing).
 *
 * Stored-id note: the ids are the same slots as Stages 9.3/9.4
 * (0-7), so a picker value stored by an earlier stage selects the
 * new pack's sound with that id - always a valid sound, never a
 * crash or silence; the fresh-install defaults are Pebble Tap
 * (move) and Stardust Twinkle (confirm).
 *
 * Stage 9.6 (item 2): the pack's loudness is re-based. The
 * synthesis is untouched, but play() now applies a 0.5 master
 * gain plus a squared perceptual taper over the Sound Effects
 * Volume slider (Stage 9.5 fed the slider to setVolume()
 * linearly, which left even 5% plainly loud). 100% is now firm
 * rather than blasting, 5% is genuinely quiet. This is the only
 * playback path, so library navigation and Settings-side
 * audition scale identically.
 */
object UiSounds {
    const val OFF = 0
    const val STARDUST_TWINKLE = 1
    const val AURORA_CHIME = 2
    const val PEBBLE_TAP = 3
    const val BAMBOO_TICK = 4
    const val SOFT_THUMP = 5
    const val LEAF_RUSTLE = 6
    const val TWINKLE_CASCADE = 7

    private const val SAMPLE_RATE = 44100

    // Stage 9.6 (item 2): master ceiling for the whole pack,
    // applied in play() on top of the squared slider taper -
    // even at 100% the pack now peaks at half its Stage 9.5
    // level. See the Stage 9.6 note in play().
    private const val MASTER_GAIN = 0.5f

    private val cache = HashMap<Int, ShortArray>()

    /** The sound for moving the selection in the library. */
    fun playMove() = play(IntSetting.MAIN_UI_MOVE_SOUND.int)

    /** The sound for clicking / selecting (confirming) an item. */
    fun playConfirm() = play(IntSetting.MAIN_UI_CONFIRM_SOUND.int)

    private val releaseHandler = Handler(Looper.getMainLooper())

    private fun play(id: Int) {
        if (id == OFF) {
            return
        }
        // Stage 9.5 (item 1a): the Sound Effects Volume slider.
        // 0% is silence even with a sound picked.
        val slider = IntSetting.MAIN_UI_SOUND_VOLUME.int.coerceIn(0, 100) / 100f
        if (slider <= 0f) {
            return
        }
        // Stage 9.6 (item 2): the pack was still too loud at the
        // bottom of the slider (Xue's v22 test: "still loud" at
        // 15%, still loud at 5%). Verification first: this play()
        // is the ONLY playback path for UI sounds - library
        // navigation and every Settings-side audition funnel
        // through it - and the slider value was already read
        // fresh here on every play, so the slider was never
        // disconnected; the defect was the SCALING. The slider
        // fed setVolume() linearly while the synthesis peaks are
        // hot (0.65-0.8 of full scale), and perceived loudness is
        // roughly logarithmic: 50% linear is only -6 dB, 15% is
        // -16 dB, 5% is -26 dB - all still plainly loud for a
        // bright bell. Two fixes, applied at this single point so
        // every caller (library + Settings audition alike) gets
        // them: a MASTER_GAIN ceiling under the whole pack, and a
        // squared (perceptual) taper on the slider. Resulting
        // playback gains: 100% -> 0.50, 50% -> 0.125,
        // 15% -> ~0.011, 5% -> ~0.0013. The bottom of the slider
        // is now genuinely quiet and the top is firm, not
        // blasting. The sounds themselves (synthesis, balance
        // between them) are unchanged from Stage 9.5.
        val volume = MASTER_GAIN * slider * slider
        val samples = synchronized(cache) { cache.getOrPut(id) { synthesize(id) } }
        try {
            val track = buildTrack(samples.size * Short.SIZE_BYTES)
            track.setVolume(volume)
            track.write(samples, 0, samples.size)
            track.play()
            // Release deterministically once the sample has had
            // time to play out - a marker listener's callback
            // thread depends on the caller's Looper, which
            // controller-input call sites may not have.
            val durationMs = samples.size * 1000L / SAMPLE_RATE
            releaseHandler.postDelayed({ track.release() }, durationMs + 200)
        } catch (e: Exception) {
            // A sound effect must never take the library down with it.
            Log.error("[UiSounds] Playback failed for sound $id: $e")
        }
    }

    /**
     * Builds a static-mode mono track for one UI sound.
     * AudioTrack.Builder needs API 26; the app's minSdk is 24, so
     * older devices take the legacy stream constructor (same
     * audible result, music stream instead of sonification
     * attributes).
     */
    private fun buildTrack(bufferSizeBytes: Int): AudioTrack {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferSizeBytes)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        } else {
            @Suppress("DEPRECATION")
            AudioTrack(
                AudioManager.STREAM_MUSIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSizeBytes,
                AudioTrack.MODE_STATIC
            )
        }
    }

    private fun synthesize(id: Int): ShortArray = when (id) {
        STARDUST_TWINKLE -> stardustTwinkle()
        AURORA_CHIME -> auroraChime()
        PEBBLE_TAP -> pebbleTap()
        BAMBOO_TICK -> bambooTick()
        SOFT_THUMP -> softThump()
        LEAF_RUSTLE -> leafRustle()
        TWINKLE_CASCADE -> twinkleCascade()
        else -> stardustTwinkle()
    }

    // ------------------------------------------------------------------
    // CONFIRM family - bright, melodic, rewarding.
    // ------------------------------------------------------------------

    /**
     * The confirm sound: a fresh magic sparkle. A soft sine
     * glissando glides up (900 -> 2600 Hz over ~240 ms, with a
     * gentle 6 Hz vibrato so it shimmers instead of sliding like
     * a siren), six tiny high bells twinkle at scattered irregular
     * moments (deterministic seed, 3.9-6.8 kHz), and one warm C6
     * bell anchors the start. ~600 ms all in. Structurally unlike
     * the Stage 9.4 Magic Sparkle, which was a straight rising
     * bell arpeggio - this one glides and sparkles.
     */
    private fun stardustTwinkle(): ShortArray {
        val durationMs = 600
        val count = SAMPLE_RATE * durationMs / 1000
        val mix = DoubleArray(count)

        // The glissando: phase-integrated so the pitch sweep is
        // smooth, under a swell-then-fade envelope.
        var phase = 0.0
        val glissSamples = SAMPLE_RATE * 240 / 1000
        for (i in 0 until glissSamples) {
            val progress = i.toDouble() / glissSamples
            val frequency = 900.0 + (2600.0 - 900.0) * progress
            val vibrato = 1.0 + 0.006 * sin(2.0 * Math.PI * 6.0 * i / SAMPLE_RATE)
            phase += 2.0 * Math.PI * frequency * vibrato / SAMPLE_RATE
            val envelope = sin(Math.PI * progress * 0.85) * (1.0 - 0.35 * progress)
            mix[i] += 0.30 * sin(phase) * envelope
        }

        // The anchor bell at t=0.
        addBell(mix, 0, 1046.50, 380, decay = 6.0, gain = 0.5)

        // The twinkles: tiny bells at scattered moments/pitches.
        val random = Random(0x57A2)
        repeat(6) {
            val offset = (random.nextDouble() * 0.75 * count).toInt()
            val frequency = 3900.0 + random.nextDouble() * 2900.0
            val lengthMs = 70 + random.nextInt(60)
            addBell(mix, offset, frequency, lengthMs, decay = 9.0, gain = 0.30)
        }

        return finishMix(mix, 0.8)
    }

    /**
     * Two high bells (E6 + B6) struck together, each with a twin
     * detuned by +0.35% - the twins beat slowly against the
     * originals (~5-7 beats/sec), so the chime breathes. Long,
     * soft tail. ~750 ms.
     */
    private fun auroraChime(): ShortArray {
        val durationMs = 750
        val count = SAMPLE_RATE * durationMs / 1000
        val mix = DoubleArray(count)
        addBell(mix, 0, 1318.51, durationMs, decay = 4.2, gain = 0.5)
        addBell(mix, 0, 1318.51 * 1.0035, durationMs, decay = 4.2, gain = 0.35)
        addBell(mix, 0, 1975.53, durationMs, decay = 4.8, gain = 0.38)
        addBell(mix, 0, 1975.53 * 1.0035, durationMs, decay = 4.8, gain = 0.27)
        return finishMix(mix, 0.8)
    }

    /**
     * Three small bright bells stepping DOWN (G6 -> E6 -> C6) at
     * 42 ms intervals - sparkles falling. Quick and light,
     * ~380 ms. Pure descent + no glissando keeps it clearly
     * distinct from Stardust Twinkle's rising glide.
     */
    private fun twinkleCascade(): ShortArray {
        val durationMs = 380
        val count = SAMPLE_RATE * durationMs / 1000
        val mix = DoubleArray(count)
        val stepSamples = SAMPLE_RATE * 42 / 1000
        val freqs = doubleArrayOf(1567.98, 1318.51, 1046.50)
        for ((index, frequency) in freqs.withIndex()) {
            addBell(mix, index * stepSamples, frequency, 260, decay = 7.5, gain = 0.55)
        }
        return finishMix(mix, 0.8)
    }

    // ------------------------------------------------------------------
    // NAVIGATION family - short, dry, low, percussive. No melody,
    // no shimmer: these can never be mistaken for a confirm sound.
    // ------------------------------------------------------------------

    /**
     * The move default: a tiny stone click. A 12 ms burst of
     * highpassed noise (the "tick" of stone on stone) over a
     * 640 Hz sine ping that dies in ~50 ms. All over in 60 ms -
     * dry, small, and done.
     */
    private fun pebbleTap(): ShortArray {
        val durationMs = 60
        val count = SAMPLE_RATE * durationMs / 1000
        val out = ShortArray(count)
        val random = Random(0x9EBB1E)
        var previousNoise = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / count
            val noise = random.nextDouble() * 2.0 - 1.0
            // One-pole highpass: keep only the noise's snap.
            val tick = (noise - previousNoise) * exp(-28.0 * progress)
            previousNoise = noise * 0.72
            val ping = 0.5 * sin(2.0 * Math.PI * 640.0 * t) * exp(-11.0 * progress)
            val value = tick * 0.55 + ping
            out[i] = (value.coerceIn(-1.0, 1.0) * 0.7 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    /**
     * A crisp bamboo tick: pitch dropping 950 -> 470 Hz over the
     * first 40 ms with a short woody 2.4x partial and an instant
     * attack. 75 ms - a dry "tok", pitched but not musical.
     */
    private fun bambooTick(): ShortArray {
        val durationMs = 75
        val count = SAMPLE_RATE * durationMs / 1000
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val progress = i.toDouble() / count
            val drop = exp(-i.toDouble() / (SAMPLE_RATE * 0.014))
            val frequency = 470.0 + (950.0 - 470.0) * drop
            phase += 2.0 * Math.PI * frequency / SAMPLE_RATE
            val envelope = exp(-13.0 * progress)
            var value = sin(phase)
            value += 0.25 * sin(2.4 * phase) * exp(-22.0 * progress)
            out[i] = (value / 1.25 * envelope * 0.65 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    /**
     * A muted low bump: a sine sliding 175 -> 62 Hz with a soft
     * 10 ms attack (no click), 120 ms. The pack's quietest,
     * softest navigation sound - a gentle nudge, not a tone.
     */
    private fun softThump(): ShortArray {
        val durationMs = 120
        val count = SAMPLE_RATE * durationMs / 1000
        val out = ShortArray(count)
        var phase = 0.0
        val attack = (SAMPLE_RATE * 0.010).toInt().coerceAtLeast(1)
        for (i in 0 until count) {
            val progress = i.toDouble() / count
            val frequency = 62.0 + (175.0 - 62.0) * exp(-progress * 5.0)
            phase += 2.0 * Math.PI * frequency / SAMPLE_RATE
            val attackGain = if (i < attack) i.toDouble() / attack else 1.0
            val envelope = attackGain * exp(-6.5 * progress)
            out[i] = (sin(phase) * envelope * 0.7 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    /**
     * A dry leaf swish: white noise through a one-pole lowpass
     * whose cutoff sweeps DOWN (bright -> dark) under an envelope
     * that peaks early and dies fast. 150 ms, no pitch anywhere -
     * the pack's texture-only navigation sound. (The Stage 9.4
     * whoosh swelled up and rang for 230 ms; this one is shorter,
     * darker, and quieter.)
     */
    private fun leafRustle(): ShortArray {
        val durationMs = 150
        val count = SAMPLE_RATE * durationMs / 1000
        val out = ShortArray(count)
        val random = Random(0x1EAF)
        var smoothed = 0.0
        for (i in 0 until count) {
            val progress = i.toDouble() / count
            // Envelope: quick rise, long-ish fall, done by the end.
            val swell = sin(Math.PI * (0.15 + 0.85 * progress)) * (1.0 - progress * 0.55)
            // Cutoff sweeps down: bright at the start, dark at the end.
            val coefficient = 0.32 - 0.26 * progress
            val noise = random.nextDouble() * 2.0 - 1.0
            smoothed += coefficient * (noise - smoothed)
            out[i] = (smoothed * swell * 0.75 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    // ------------------------------------------------------------------
    // Shared synthesis helpers.
    // ------------------------------------------------------------------

    /**
     * Adds one bell strike into [mix] at [offsetSamples]. Bell
     * partials: fundamental + octave at 0.35 + a slightly
     * inharmonic 2.99x partial at 0.12 - that inharmonicity is
     * what makes it read as a bell / crystal instead of a plain
     * sine beep. 2 ms attack, exponential decay.
     */
    private fun addBell(
        mix: DoubleArray,
        offsetSamples: Int,
        frequency: Double,
        durationMs: Int,
        decay: Double,
        gain: Double
    ) {
        val count = SAMPLE_RATE * durationMs / 1000
        val attack = (SAMPLE_RATE * 0.002).toInt().coerceAtLeast(1)
        for (i in 0 until count) {
            val target = offsetSamples + i
            if (target >= mix.size) {
                break
            }
            val t = i.toDouble() / SAMPLE_RATE
            val attackGain = if (i < attack) i.toDouble() / attack else 1.0
            val envelope = attackGain * exp(-decay * i.toDouble() / count)
            var value = sin(2.0 * Math.PI * frequency * t)
            value += 0.35 * sin(2.0 * Math.PI * frequency * 2.0 * t)
            value += 0.12 * sin(2.0 * Math.PI * frequency * 2.99 * t)
            mix[target] += value / 1.47 * envelope * gain
        }
    }

    /** Clamps a finished double mix into 16-bit samples at [peak]. */
    private fun finishMix(mix: DoubleArray, peak: Double): ShortArray {
        val out = ShortArray(mix.size)
        for (i in mix.indices) {
            out[i] = (mix[i].coerceIn(-1.0, 1.0) * peak * Short.MAX_VALUE)
                .toInt().toShort()
        }
        return out
    }
}
