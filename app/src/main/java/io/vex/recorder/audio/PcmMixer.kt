package io.vex.recorder.audio

import android.util.Log
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * Mixes PCM from multiple [PcmChunkSource]s and feeds the result to the
 * [onPcm] callback. Each source runs its own producer thread; the single mixer
 * thread pulls chunks, converts them to the target format, normalises to avoid
 * clipping, and invokes the callback.
 *
 * When [paused], the mixer stops consuming from producers (they block on their
 * finite queues) and emits silence so the audio encoder stays alive.
 */
class PcmMixer(
    private val targetRate: Int = 48000,
    private val targetChannels: Int = 2,
    private val onPcm: ((ShortArray) -> Unit)? = null
) {

    private val sinks = CopyOnWriteArrayList<Sink>()
    private var mixerThread: Thread? = null
    @Volatile private var running = false
    @Volatile private var paused = false

    private inner class Sink(val source: PcmChunkSource) {
        val queue = ArrayBlockingQueue<ShortArray>(8)
        @Volatile var alive = false
        private var thread: Thread? = null

        fun start() {
            if (alive) return
            alive = true
            queue.clear()
            thread = Thread({ produce() }, "VexSrc-${source.hashCode()}")
            thread!!.start()
        }

        fun stop() {
            alive = false
            thread?.interrupt()
            thread?.join(500)
            thread = null
            queue.clear()
        }

        private fun produce() {
            try {
                while (alive) {
                    val chunk = source.readChunk() ?: break
                    queue.put(chunk)
                }
            } catch (_: InterruptedException) {
            } catch (e: Exception) {
                Log.w(TAG, "Source producer error", e)
            }
        }
    }

    fun addSource(source: PcmChunkSource) {
        val sink = Sink(source)
        sinks += sink
        if (running) sink.start()
    }

    fun start() {
        if (running) return
        running = true
        paused = false
        sinks.forEach { it.start() }
        mixerThread = Thread({ loop() }, "VexMixer").also { it.start() }
    }

    fun pause() {
        if (!running) return
        paused = true
        sinks.forEach { it.stop() }
    }

    fun resume() {
        if (!running) return
        paused = false
        sinks.forEach { it.start() }
    }

    fun stop() {
        running = false
        paused = false
        sinks.forEach { it.stop() }
        sinks.clear()
        mixerThread?.interrupt()
        mixerThread?.join(1000)
        mixerThread = null
    }

    private fun loop() {
        val frameCount = targetRate / 50
        val mix = FloatArray(frameCount * targetChannels)
        val out = ShortArray(frameCount * targetChannels)

        while (running) {
            if (paused) {
                java.util.Arrays.fill(out, 0)
                onPcm?.invoke(out)
                sleep(FRAME_MS)
                continue
            }
            java.util.Arrays.fill(mix, 0f)
            var active = 0
            for (sink in sinks) {
                val chunk = sink.queue.poll(FRAME_MS, TimeUnit.MILLISECONDS)
                if (chunk == null) continue
                PcmConvert.accumulate(
                    chunk, sink.source.sampleRate, sink.source.channels,
                    mix, frameCount, targetChannels
                )
                active++
            }
            if (active > 1) PcmConvert.scale(mix, 1f / active)
            PcmConvert.clampAndConvertToShorts(mix, out)
            onPcm?.invoke(out)
        }
    }

    companion object {
        private const val TAG = "VexMixer"
        private const val FRAME_MS = 20L
    }
}

private fun sleep(ms: Long) {
    try { Thread.sleep(ms) } catch (_: InterruptedException) {}
}