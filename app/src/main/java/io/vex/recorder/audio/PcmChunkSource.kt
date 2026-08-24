package io.vex.recorder.audio

import java.io.Closeable

/**
 * Produces raw 16-bit little-endian PCM in ~20ms chunks at its own native
 * [sampleRate] / [channels]. Implementations block inside [readChunk] until a
 * full chunk is available or the stream ends (returns null).
 */
interface PcmChunkSource : Closeable {
    val sampleRate: Int
    val channels: Int

    /** One 20ms chunk of interleaved 16-bit PCM. */
    val chunkFrames: Int
        get() = sampleRate / 50

    fun start()

    fun stop()

    fun readChunk(): ShortArray?

    override fun close() {
        stop()
    }
}
