package io.vex.recorder.encode

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Thin wrapper around [MediaMuxer] that lets the video and audio encoders feed
 * tracks asynchronously. Both tracks must be added before the muxer starts; a
 * watchdog force-starts it with whatever is available if the audio encoder is
 * slow to produce its output format.
 */
class Mp4Muxer private constructor() {

    private var muxer: MediaMuxer? = null
    @Volatile private var videoTrack = -1
    @Volatile private var audioTrack = -1
    @Volatile private var started = false
    @Volatile private var finished = false
    @Volatile private var expectsAudio = false

    private val videoLatch = CountDownLatch(1)
    private val audioLatch = CountDownLatch(1)

    fun setExpectsAudio(enabled: Boolean) {
        expectsAudio = enabled
    }

    fun addVideoFormat(format: MediaFormat) {
        if (videoTrack >= 0) return
        videoTrack = muxer?.addTrack(format) ?: -1
        videoLatch.countDown()
        maybeStart()
    }

    fun addAudioFormat(format: MediaFormat) {
        if (audioTrack >= 0) return
        audioTrack = muxer?.addTrack(format) ?: -1
        audioLatch.countDown()
        maybeStart()
    }

    private fun maybeStart() {
        if (started || muxer == null) return
        if (videoTrack < 0) return
        if (expectsAudio && audioTrack < 0) return
        startMuxer()
    }

    private fun startMuxer() {
        val m = muxer ?: return
        if (started) return
        try {
            m.start()
            started = true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start muxer", e)
        }
    }

    /** Blocks (bounded) until both tracks have arrived, then force-starts. */
    fun awaitStart(timeoutMs: Long) {
        try {
            videoLatch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
        }
        if (expectsAudio) {
            try {
                audioLatch.await(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
            }
        }
        startMuxer()
    }

    fun writeVideo(buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        val m = muxer ?: return
        if (!started || videoTrack < 0 || info.size <= 0) return
        synchronized(m) {
            m.writeSampleData(videoTrack, buffer, info)
        }
    }

    fun writeAudio(buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        val m = muxer ?: return
        if (!started || audioTrack < 0 || info.size <= 0) return
        synchronized(m) {
            m.writeSampleData(audioTrack, buffer, info)
        }
    }

    fun finish() {
        if (finished) return
        finished = true
        val m = muxer ?: return
        try {
            if (started) m.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Muxer stop failed", e)
        }
        runCatching { m.release() }
    }

    companion object {
        fun create(filePath: String): Mp4Muxer =
            Mp4Muxer().also { it.muxer = createMuxerOrNull { MediaMuxer(filePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4) } }

        fun create(fd: FileDescriptor): Mp4Muxer =
            Mp4Muxer().also { it.muxer = createMuxerOrNull { MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4) } }

        private fun createMuxerOrNull(block: () -> MediaMuxer): MediaMuxer? =
            runCatching { block() }.getOrNull()

        private const val TAG = "VexMuxer"
    }
}