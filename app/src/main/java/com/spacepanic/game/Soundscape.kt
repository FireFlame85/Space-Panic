package com.spacepanic.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.ToneGenerator
import android.media.AudioManager
import kotlin.math.PI
import kotlin.math.sin

/** Procedural low-volume ship ambience plus short system-alert tones; no audio assets required. */
class Soundscape {
    @Volatile private var enabled = true
    @Volatile private var running = false
    private var musicThread: Thread? = null
    private val tones = ToneGenerator(AudioManager.STREAM_MUSIC, 35)

    @Synchronized fun setEnabled(value: Boolean) {
        enabled = value
        if (value) startMusic() else stopMusic()
    }

    fun alert() {
        if (enabled) tones.startTone(ToneGenerator.TONE_PROP_BEEP2, 180)
    }

    @Synchronized private fun startMusic() {
        if (running) return
        running = true
        musicThread = Thread({
            val rate = 22_050
            val frameCount = rate / 2
            val samples = ShortArray(frameCount)
            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                    )
                    .setBufferSizeInBytes(frameCount * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (_: Exception) {
                running = false
                return@Thread
            }
            try {
                track.play()
                var offset = 0L
                while (running && enabled) {
                    for (i in samples.indices) {
                        val time = (offset + i).toDouble() / rate
                        val pulse = 0.5 + 0.5 * sin(2.0 * PI * time / 8.0)
                        val tone = sin(2.0 * PI * 55.0 * time) * 0.22 +
                            sin(2.0 * PI * 82.4 * time) * 0.10 +
                            sin(2.0 * PI * (110.0 + 2.0 * pulse) * time) * 0.07
                        samples[i] = (tone * pulse * Short.MAX_VALUE * 0.12).toInt().toShort()
                    }
                    track.write(samples, 0, samples.size)
                    offset += frameCount
                }
            } catch (_: Exception) {
                // Audio can be interrupted when Android changes the active audio route.
            } finally {
                runCatching { track.stop() }
                track.release()
                running = false
            }
        }, "space-panic-ambience").apply { isDaemon = true; start() }
    }

    @Synchronized private fun stopMusic() {
        running = false
        musicThread?.interrupt()
        musicThread = null
    }

    @Synchronized fun release() {
        stopMusic()
        tones.release()
    }
}
