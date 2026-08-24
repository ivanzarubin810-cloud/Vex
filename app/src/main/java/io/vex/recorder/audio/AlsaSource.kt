package io.vex.recorder.audio

import android.util.Log
import io.vex.recorder.root.RootUtils
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Captures the full system/call audio (downlink + system output) by reading raw
 * PCM from the ALSA hardware capture device `/dev/snd/pcmC*D*c` through `su`.
 * Requires a rooted device with the `cat` utility available.
 *
 * Some devices need a dedicated `su`-owned process reading the device node; the
 * helper in `tools/alsa_capture.c` can be compiled and run instead of `cat` when
 * `cat` is unavailable inside `su`'s mount namespace.
 */
class AlsaSource(
    private val devicePath: String,
    private val onError: (String) -> Unit
) : PcmChunkSource {

    override val sampleRate: Int = 48000
    override val channels: Int = 2

    private var process: Process? = null
    private var input: InputStream? = null
    private var buffer: ByteArray? = null
    private var started = false

    override fun start() {
        if (started) return
        if (!RootUtils.suAvailable()) {
            onError("su is not available")
            return
        }
        val cmd = RootUtils.run("su", "-c", "id")
        if (cmd?.contains("uid=0") != true) {
            onError("Root access was denied")
            return
        }
        val proc = runCatching {
            ProcessBuilder("su", "-c", "cat $devicePath")
                .redirectErrorStream(true)
                .start()
        }.getOrNull() ?: run {
            onError("Unable to open ALSA device $devicePath")
            return
        }
        process = proc
        input = proc.inputStream
        started = true
        Log.d(TAG, "ALSA capture started on $devicePath")
    }

    override fun readChunk(): ShortArray? {
        val stream = input ?: return null
        val frames = chunkFrames
        val bytes = buffer ?: ByteArray(frames * channels * 2).also { buffer = it }
        val target = bytes.size
        var total = 0
        while (total < target) {
            val r = stream.read(bytes, total, target - total)
            if (r < 0) break
            total += r
        }
        if (total < target) return null
        val shorts = ShortArray(target / 2)
        for (i in shorts.indices) {
            shorts[i] = ((bytes[i * 2 + 1].toInt() shl 8) or (bytes[i * 2].toInt() and 0xff)).toShort()
        }
        return shorts
    }

    override fun stop() {
        if (!started) return
        started = false
        runCatching { process?.destroy() }
        runCatching { process?.waitFor(2, TimeUnit.SECONDS) }
        runCatching { process?.destroyForcibly() }
        process = null
        input = null
        buffer = null
    }

    companion object {
        private const val TAG = "VexAlsa"
    }
}
