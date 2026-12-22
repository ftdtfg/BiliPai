package com.openjoc.decoder.media3

import android.os.Handler
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.CryptoConfig
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer

/**
 * Custom Media3 DecoderAudioRenderer intercepting audio/eac3-joc and audio/eac3
 * and outputting 10-channel 48kHz 32-bit float PCM via OpenJocDecoder.
 */
@UnstableApi
class OpenJocAudioRenderer(
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    audioSink: AudioSink,
) : DecoderAudioRenderer<OpenJocDecoder>(eventHandler, eventListener, audioSink) {

    override fun getName(): String = "OpenJocAudioRenderer"

    override fun supportsFormatInternal(format: Format): Int {
        val mime = format.sampleMimeType
        if (mime != MimeTypes.AUDIO_E_AC3_JOC && mime != MimeTypes.AUDIO_E_AC3) {
            return C.FORMAT_UNSUPPORTED_TYPE
        }
        if (format.cryptoType != C.CRYPTO_TYPE_NONE) {
            return C.FORMAT_UNSUPPORTED_DRM
        }
        val probeSampleRate = if (format.sampleRate != Format.NO_VALUE) format.sampleRate else 48000
        val outputFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setChannelCount(10)
            .setSampleRate(probeSampleRate)
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .build()

        val sinkSupport = getSinkFormatSupport(outputFormat)
        Log.i(TAG, "supportsFormatInternal($mime, sr=$probeSampleRate): sinkSupport=$sinkSupport")
        return if (sinkSupport != AudioSink.SINK_FORMAT_UNSUPPORTED) {
            C.FORMAT_HANDLED
        } else {
            C.FORMAT_UNSUPPORTED_SUBTYPE
        }
    }

    override fun createDecoder(format: Format, cryptoConfig: CryptoConfig?): OpenJocDecoder {
        Log.i(TAG, "createDecoder for mime=${format.sampleMimeType} sr=${format.sampleRate} ch=${format.channelCount}")
        return OpenJocDecoder()
    }

    override fun getOutputFormat(decoder: OpenJocDecoder): Format =
        Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setChannelCount(decoder.channelCount)
            .setSampleRate(decoder.sampleRate)
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .build()

    companion object {
        private const val TAG = "OpenJocAudioRenderer"
    }
}
