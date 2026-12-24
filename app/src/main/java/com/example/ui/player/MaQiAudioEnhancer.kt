package com.example.ui.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Shared preferences keys for player audio boost (integrated into the main Volume slider: 0%..200%).
 */
object MaQiAudioPrefs {
    const val PREFS_NAME = "aniflux_profile_prefs"
    const val KEY_AUDIO_BOOST_PERCENT = "player_audio_boost_percent"
    const val KEY_AUDIO_BOOST_DB = "player_audio_boost_db"
    const val KEY_NIGHT_MODE = "player_night_mode"
    const val MIN_VOLUME_PERCENT = 0
    const val NORMAL_MAX_PERCENT = 100
    const val MAX_VOLUME_PERCENT = 200
}

/**
 * Real-time Media3 PCM AudioProcessor providing smooth 100%..200% Volume Boost
 * directly from the player's existing vertical volume slider, protected by a
 * soft-knee stereo-linked peak limiter at 0.95f so boosted peaks never harshly clip.
 *
 * Passes buffers straight through with zero DSP overhead whenever boostPercent <= 100.
 */
@UnstableApi
class MaQiAudioEnhanceProcessor(
    private val boostPercentProvider: () -> Int
) : BaseAudioProcessor() {

    private var configuredSampleRate = 0
    private var limiterGain = 1f
    private var limiterRelease = 0.995f
    private var frameScratch = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_FLOAT -> inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }
    }

    override fun onFlush() {
        limiterGain = 1f
    }

    override fun onReset() {
        limiterGain = 1f
        frameScratch = FloatArray(0)
        configuredSampleRate = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        val boostPercent = boostPercentProvider().coerceIn(
            MaQiAudioPrefs.NORMAL_MAX_PERCENT,
            MaQiAudioPrefs.MAX_VOLUME_PERCENT
        )
        val outputBuffer = replaceOutputBuffer(inputBuffer.remaining())
        val channelCount = inputAudioFormat.channelCount

        // Zero-overhead pass-through when volume is <= 100%
        if (boostPercent <= MaQiAudioPrefs.NORMAL_MAX_PERCENT || channelCount <= 0) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        configureCoefficients(inputAudioFormat.sampleRate)
        if (frameScratch.size != channelCount) {
            frameScratch = FloatArray(channelCount)
        }

        inputBuffer.order(ByteOrder.nativeOrder())
        outputBuffer.order(ByteOrder.nativeOrder())

        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val frameBytes = channelCount * bytesPerSample
        val boostLinear = boostPercent / 100f
        val frame = frameScratch

        while (inputBuffer.remaining() >= frameBytes) {
            var peak = 0f
            for (ch in 0 until channelCount) {
                var sample = if (isFloat) inputBuffer.float else inputBuffer.short / PCM16_SCALE
                if (!sample.isFinite()) sample = 0f
                frame[ch] = sample
                val absSample = abs(sample)
                if (absSample > peak) peak = absSample
            }

            // Stereo-linked soft-knee peak limiter keeps stereo image balanced & prevents harsh clipping
            val postPeak = peak * boostLinear
            val desiredLimiter = if (postPeak > LIMITER_CEILING) {
                LIMITER_CEILING / postPeak
            } else {
                1f
            }
            limiterGain = if (desiredLimiter < limiterGain) {
                desiredLimiter
            } else {
                desiredLimiter + limiterRelease * (limiterGain - desiredLimiter)
            }
            val finalGain = boostLinear * limiterGain

            for (ch in 0 until channelCount) {
                val out = (frame[ch] * finalGain).coerceIn(-1f, 1f)
                if (isFloat) {
                    outputBuffer.putFloat(out)
                } else {
                    outputBuffer.putShort((out * PCM16_MAX_SHORT).roundToInt().toShort())
                }
            }
        }

        if (inputBuffer.hasRemaining()) {
            outputBuffer.put(inputBuffer)
        }
        outputBuffer.flip()
    }

    private fun configureCoefficients(sampleRate: Int) {
        if (sampleRate <= 0 || sampleRate == configuredSampleRate) return
        configuredSampleRate = sampleRate
        limiterRelease = exp(-1f / (sampleRate.toFloat() * 0.060f))
    }

    companion object {
        private const val PCM16_SCALE = 32768f
        private const val PCM16_MAX_SHORT = 32767f
        private const val LIMITER_CEILING = 0.95f
    }
}
