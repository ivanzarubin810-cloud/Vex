package io.vex.recorder.encode

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.util.Log
import android.view.Surface

/**
 * H.264/AVC hardware encoder fed by a Surface (via MediaProjection's
 * VirtualDisplay). Pauses/resumes use the surface keyed suspend support on
 * API 30+; the caller can also drop the VirtualDisplay to freeze frames.
 */
class VideoEncoder(
    private val width: Int,
    private val height: Int,
    private val fps: Int,
    private val bitrate: Int,
    private val muxer: Mp4Muxer,
    private val onError: (String) -> Unit
) {

    private var codec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private val bufferInfo = MediaCodec.BufferInfo()
    @Volatile private var released = false

    val surface: Surface
        get() = checkNotNull(inputSurface) { "Encoder not prepared" }

    fun prepare() {
        val codec = runCatching {
            MediaCodec.createEncoderByType(MIME_AVC)
        }.getOrNull() ?: run {
            onError("No H.264 encoder available")
            return
        }
        val format = MediaFormat.createVideoFormat(MIME_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_CAPTURE_RATE, fps)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 0)
        }
        runCatching {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }.getOrElse {
            codec.release()
            onError("Unable to configure the video encoder")
            return
        }
        this.codec = codec
        inputSurface = codec.createInputSurface()
        codec.start()
        Log.d(TAG, "Video encoder started ${width}x${height}@${fps}fps ${bitrate}bps")
    }

    /** Drains one output buffer. Returns false when the EOS flag is seen. */
    fun drain(nowUs: Long): Boolean {
        val codec = codec ?: return false
        if (released) return false
        var sawEos = false
        while (true) {
            val index = codec.dequeueOutputBuffer(bufferInfo, 0)
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                break
            } else if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                muxer.addVideoFormat(codec.outputFormat)
            } else if (index >= 0) {
                val buffer = codec.getOutputBuffer(index) ?: continue
                if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                    bufferInfo.size = 0
                }
                if (bufferInfo.size > 0) {
                    buffer.position(bufferInfo.offset)
                    buffer.limit(bufferInfo.offset + bufferInfo.size)
                    muxer.writeVideo(buffer, bufferInfo)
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

    fun suspend() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            runCatching {
                val params = android.os.Bundle().apply {
                    putInt(MediaCodec.PARAMETER_KEY_SUSPEND, 1)
                }
                codec?.setParameters(params)
            }
        }
    }

    fun resume() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            runCatching {
                val params = android.os.Bundle().apply {
                    putInt(MediaCodec.PARAMETER_KEY_SUSPEND, 0)
                }
                codec?.setParameters(params)
            }
        }
    }

    fun signalEndOfStream() {
        runCatching { codec?.signalEndOfInputStream() }
    }

    fun release() {
        if (released) return
        released = true
        runCatching { codec?.stop() }
        codec?.release()
        codec = null
        inputSurface?.release()
        inputSurface = null
    }

    companion object {
        const val MIME_AVC = MediaFormat.MIMETYPE_VIDEO_AVC
        private const val TAG = "VexVideoEncoder"
    }
}
