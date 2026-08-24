package io.vex.recorder.encode

import android.media.MediaCodec
import android.media.MediaFormat
import android.util.Log
import java.nio.ByteOrder

/**
 * AAC-LC audio encoder fed 16-bit PCM by the mixer.
 */
class AudioEncoder(
    private val sampleRate: Int,
    private val channels: Int,
    private val bitrate: Int,
    private val muxer: Mp4Muxer,
    private val onError: (String) -> Unit
) {

    private var codec: MediaCodec? = null
    private val bufferInfo = MediaCodec.BufferInfo()
    @Volatile private var released = false
    @Volatile private var eosQueued = false

    fun prepare() {
        val codec = runCatching {
            MediaCodec.createEncoderByType(MIME_AAC)
        }.getOrNull() ?: run {
            onError("No AAC encoder available")
            return
        }
        val format = MediaFormat.createAudioFormat(MIME_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfoProfile())
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 8192)
        }
        runCatching {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }.getOrElse {
            codec.release()
            onError("Unable to configure the audio encoder")
            return
        }
        this.codec = codec
        codec.start()
        Log.d(TAG, "Audio encoder started ${sampleRate}Hz ${channels}ch ${bitrate}bps")
    }

    /** Writes a chunk of 16-bit PCM. Caller must pass the same chunk each time. */
    fun writePcm(pcm: ShortArray, timeUs: Long) {
        val codec = codec ?: return
        if (released || eosQueued) return
        val index = codec.dequeueInputBuffer(10_000)
        if (index < 0) return
        val buffer = codec.getInputBuffer(index) ?: return
        buffer.clear()
        val sb = buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val n = minOf(sb.remaining(), pcm.size)
        sb.put(pcm, 0, n)
        codec.queueInputBuffer(index, 0, n * 2, timeUs, 0)
    }

    fun signalEndOfStream() {
        if (eosQueued) return
        eosQueued = true
        val codec = codec ?: return
        runCatching {
            val index = codec.dequeueInputBuffer(10_000)
            if (index >= 0) {
                codec.queueInputBuffer(index, 0, 0, System.nanoTime() / 1000, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
        }
    }

    /** Drains output. Returns false when the EOS flag is seen. */
    fun drain(nowUs: Long): Boolean {
        val codec = codec ?: return false
        if (released) return false
        var sawEos = false
        while (true) {
            val index = codec.dequeueOutputBuffer(bufferInfo, 0)
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                break
            } else if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                muxer.addAudioFormat(codec.outputFormat)
            } else if (index >= 0) {
                val buffer = codec.getOutputBuffer(index) ?: continue
                if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                    bufferInfo.size = 0
                }
                if (bufferInfo.size > 0) {
                    buffer.position(bufferInfo.offset)
                    buffer.limit(bufferInfo.offset + bufferInfo.size)
                    muxer.writeAudio(buffer, bufferInfo)
                }
                codec.releaseOutputBuffer(index, false)
                if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                    sawEos = true
                    break
                }
            }
        }
        return !sawEos
    }

    fun release() {
        if (released) return
        released = true
        runCatching { codec?.stop() }
        codec?.release()
        codec = null
    }

    companion object {
        const val MIME_AAC = MediaFormat.MIMETYPE_AUDIO_AAC
        private const val TAG = "VexAudioEncoder"

        private fun MediaCodecInfoProfile(): Int =
            android.media.MediaCodecInfo.CodecProfileLevel.AACObjectLC
    }
}
