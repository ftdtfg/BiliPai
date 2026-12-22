package com.openjoc.decoder.media3

import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import com.openjoc.decoder.OpenJocNative
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.tanh

class OpenJocDecoderException : DecoderException {
    constructor(message: String) : super(message)
    constructor(message: String, cause: Throwable?) : super(message, cause)
}

/**
 * Media3 SimpleDecoder wrapping OpenJOC JNI 7.1.2 (10-channel float PCM) streaming decoder.
 * Consumes demuxed E-AC-3 / E-AC-3-JOC Access Units directly without requiring initializationData.
 */
@UnstableApi
@Suppress("UNCHECKED_CAST")
class OpenJocDecoder : SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, OpenJocDecoderException>(
    arrayOfNulls<DecoderInputBuffer>(NUM_BUFFERS) as Array<DecoderInputBuffer>,
    arrayOfNulls<SimpleDecoderOutputBuffer>(NUM_BUFFERS) as Array<SimpleDecoderOutputBuffer>,
) {
    private var nativeHandle: Long = OpenJocNative.nativeCreate("7.1.2")
    private var fadeFramesRemaining: Int = 2
    private var packetScratch: ByteArray = ByteArray(0)

    val sampleRate: Int
        get() {
            val h = nativeHandle
            if (h == 0L) return DEFAULT_SAMPLE_RATE
            val sr = OpenJocNative.nativeGetSampleRate(h)
            return if (sr > 0) sr else DEFAULT_SAMPLE_RATE
        }

    val channelCount: Int
        get() {
            val h = nativeHandle
            if (h == 0L) return DEFAULT_CHANNEL_COUNT
            val ch = OpenJocNative.nativeGetChannelCount(h)
            return if (ch > 0) ch else DEFAULT_CHANNEL_COUNT
        }

    init {
        if (nativeHandle == 0L) {
            throw OpenJocDecoderException("OpenJocNative.nativeCreate(\"7.1.2\") returned 0")
        }
        setInitialInputBufferSize(INITIAL_INPUT_BUFFER_SIZE)
        Log.i(TAG, "OpenJocDecoder created: handle=$nativeHandle sr=$sampleRate ch=$channelCount")
    }

    override fun getName(): String = "OpenJocDecoder"

    override fun createInputBuffer(): DecoderInputBuffer =
        DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)

    override fun createOutputBuffer(): SimpleDecoderOutputBuffer =
        SimpleDecoderOutputBuffer { buffer -> releaseOutputBuffer(buffer) }

    override fun createUnexpectedDecodeException(error: Throwable): OpenJocDecoderException =
        OpenJocDecoderException("Unexpected OpenJOC decode error", error)

    override fun decode(
        inputBuffer: DecoderInputBuffer,
        outputBuffer: SimpleDecoderOutputBuffer,
        reset: Boolean,
    ): OpenJocDecoderException? {
        val h = nativeHandle
        if (h == 0L) {
            return OpenJocDecoderException("Decoder handle already destroyed")
        }

        if (reset) {
            OpenJocNative.nativeReset(h)
            fadeFramesRemaining = 2
            Log.d(TAG, "nativeReset() called on flush/seek; 2-frame fade-in armed")
        }

        val inputData = inputBuffer.data
        if (inputData == null || inputData.remaining() <= 0) {
            outputBuffer.shouldBeSkipped = true
            return null
        }

        val size = inputData.remaining()
        if (packetScratch.size != size) {
            packetScratch = ByteArray(size)
        }
        inputData.get(packetScratch, 0, size)

        val pcm: FloatArray? = try {
            OpenJocNative.nativePushPacket(h, packetScratch, -1L, reset)
        } catch (t: Throwable) {
            return OpenJocDecoderException("nativePushPacket failed: ${t.message}", t)
        }

        if (pcm == null || pcm.isEmpty()) {
            outputBuffer.shouldBeSkipped = true
            return null
        }

        if (outputBuffer.shouldBeSkipped) {
            return null
        }

        val doFade = fadeFramesRemaining > 0
        if (fadeFramesRemaining > 0) {
            fadeFramesRemaining--
        }
        applyGainAndSoftLimiter(pcm, doFade)

        val byteCount = pcm.size * 4
        val outBuf = outputBuffer.init(inputBuffer.timeUs, byteCount)
        outBuf.asFloatBuffer().put(pcm)
        return null
    }

    override fun release() {
        super.release()
        val h = nativeHandle
        nativeHandle = 0L
        if (h != 0L) {
            OpenJocNative.nativeDestroy(h)
            Log.i(TAG, "OpenJocDecoder released: handle=$h")
        }
    }

    private fun applyGainAndSoftLimiter(samples: FloatArray, fadeIn: Boolean) {
        val totalFrames = samples.size / DEFAULT_CHANNEL_COUNT
        val fadeFrames = if (fadeIn) minOf(totalFrames, MAX_FADE_FRAMES) else 0

        for (i in samples.indices) {
            var v = samples[i] * GAIN_4DB_LINEAR
            if (fadeFrames > 0) {
                val frameIdx = i / DEFAULT_CHANNEL_COUNT
                if (frameIdx < fadeFrames) {
                    v *= (frameIdx.toFloat() / fadeFrames.toFloat())
                }
            }
            val a = abs(v)
            if (a > LIMITER_THRESHOLD) {
                val sign = if (v >= 0f) 1f else -1f
                val excess = (a - LIMITER_THRESHOLD) / LIMITER_HEADROOM
                v = sign * (LIMITER_THRESHOLD + LIMITER_HEADROOM * tanh(excess.toDouble()).toFloat())
            }
            samples[i] = v
        }
    }

    companion object {
        private const val TAG = "OpenJocDecoder"
        private const val NUM_BUFFERS = 16
        private const val INITIAL_INPUT_BUFFER_SIZE = 64 * 1024
        private const val DEFAULT_SAMPLE_RATE = 48000
        private const val DEFAULT_CHANNEL_COUNT = 10
        private const val MAX_FADE_FRAMES = 720
        private val GAIN_4DB_LINEAR = 10.0.pow(4.0 / 20.0).toFloat()
        private const val LIMITER_THRESHOLD = 0.85f
        private const val LIMITER_HEADROOM = 0.14f
    }
}
