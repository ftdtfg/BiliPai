package androidx.media3.exoplayer.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util

/**
 * Media3 1.11.1 AudioTrackAudioOutputProvider factory for OpenJOC 7.1.2 (10ch float PCM).
 *
 * Keeps Media3's unmodified DefaultAudioSink + AudioTrackAudioOutput + AudioTrackPositionTracker
 * as the master A/V sync clock, and only customizes 10-channel float PCM:
 * 1. Bypasses Util.getAudioTrackChannelConfig() SDK_INT >= 32 check using mask 0x003018FC.
 * 2. Builds AudioFormat explicitly via AudioFormat.Builder().setChannelMask(0x003018FC).
 * 3. Aligns 10ch float buffer size to 40 bytes (~300 ms).
 * All other formats (AAC / FLAC / Hi-Res / stereo / 5.1) delegate to Media3 defaults untouched.
 */
@UnstableApi
@Suppress("DEPRECATION")
object OpenJocAudioOutputProviderFactory {
    private const val TAG = "OpenJocAudioOutput"
    const val JAVA_CHANNEL_MASK_7_1_2 = 0x003018FC
    private const val OPENJOC_CHANNELS = 10
    private const val OPENJOC_FRAME_BYTES = 40 // 10 ch * 4 bytes (PCM_FLOAT)

    fun create(
        context: Context,
        offloadSupportProvider: DefaultAudioSink.AudioOffloadSupportProvider? = null,
    ): AudioTrackAudioOutputProvider {
        val defaultTrackProvider = DefaultAudioTrackProvider()

        val openJocTrackProvider = object : DefaultAudioSink.AudioTrackProvider {
            override fun getAudioTrackChannelConfig(channelCount: Int): Int {
                if (channelCount == OPENJOC_CHANNELS) {
                    return JAVA_CHANNEL_MASK_7_1_2
                }
                return Util.getAudioTrackChannelConfig(channelCount)
            }

            @SuppressLint("WrongConstant")
            override fun getAudioTrack(
                audioTrackConfig: AudioSink.AudioTrackConfig,
                audioAttributes: AudioAttributes,
                audioSessionId: Int,
                context: Context?,
            ): AudioTrack {
                if (audioTrackConfig.channelConfig == JAVA_CHANNEL_MASK_7_1_2) {
                    val audioFormat = AudioFormat.Builder()
                        .setSampleRate(audioTrackConfig.sampleRate)
                        .setChannelMask(JAVA_CHANNEL_MASK_7_1_2)
                        .setEncoding(audioTrackConfig.encoding)
                        .build()
                    val platformAttrs = audioAttributes.platformAudioAttributes
                    Log.i(
                        TAG,
                        "Creating 7.1.2 AudioTrack: sr=${audioTrackConfig.sampleRate} " +
                            "mask=0x${JAVA_CHANNEL_MASK_7_1_2.toString(16)} " +
                            "enc=${audioTrackConfig.encoding} buf=${audioTrackConfig.bufferSize} " +
                            "ct=${platformAttrs.contentType} usg=${platformAttrs.usage}",
                    )
                    return AudioTrack.Builder()
                        .setAudioAttributes(platformAttrs)
                        .setAudioFormat(audioFormat)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .setBufferSizeInBytes(audioTrackConfig.bufferSize)
                        .setSessionId(audioSessionId)
                        .build()
                }
                return defaultTrackProvider.getAudioTrack(
                    audioTrackConfig,
                    audioAttributes,
                    audioSessionId,
                    context,
                )
            }
        }

        val openJocBufferSizeProvider = DefaultAudioSink.AudioTrackBufferSizeProvider {
            minBufferSizeInBytes,
            encoding,
            outputMode,
            pcmFrameSize,
            sampleRate,
            bitrate,
            maxAudioTrackPlaybackSpeed ->
            if (outputMode == DefaultAudioSink.OUTPUT_MODE_PCM &&
                encoding == C.ENCODING_PCM_FLOAT &&
                pcmFrameSize == OPENJOC_FRAME_BYTES
            ) {
                val minTarget = if (minBufferSizeInBytes > 0) minBufferSizeInBytes * 2 else 0
                val target300ms = OPENJOC_FRAME_BYTES * (sampleRate * 3 / 10)
                val targetBytes = maxOf(minTarget, target300ms)
                val alignedBytes = (targetBytes / OPENJOC_FRAME_BYTES) * OPENJOC_FRAME_BYTES
                Log.i(
                    TAG,
                    "10ch float bufferSize: minBuf=$minBufferSizeInBytes -> aligned=$alignedBytes " +
                        "(${alignedBytes / OPENJOC_FRAME_BYTES} frames)",
                )
                alignedBytes
            } else {
                DefaultAudioSink.AudioTrackBufferSizeProvider.DEFAULT.getBufferSizeInBytes(
                    minBufferSizeInBytes,
                    encoding,
                    outputMode,
                    pcmFrameSize,
                    sampleRate,
                    bitrate,
                    maxAudioTrackPlaybackSpeed,
                )
            }
        }

        val builder = AudioTrackAudioOutputProvider.Builder(context)
            .setAudioTrackProvider(openJocTrackProvider)
            .setAudioTrackBufferSizeProvider(openJocBufferSizeProvider)
        if (offloadSupportProvider != null) {
            builder.setAudioOffloadSupportProvider(offloadSupportProvider)
        }
        return builder.build()
    }
}
