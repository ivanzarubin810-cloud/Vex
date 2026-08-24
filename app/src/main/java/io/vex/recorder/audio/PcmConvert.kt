package io.vex.recorder.audio

import kotlin.math.max
import kotlin.math.min

/**
 * Converts raw 16-bit PCM chunks (any rate/channel count) into the encoder's
 * target format and accumulates them into a stereo float mix buffer.
 */
object PcmConvert {

    /**
     * Accumulates [chunk] (interleaved 16-bit PCM) into [mix] which holds
     * [targetFrames] frames of [targetChannels] floats, using linear
     * interpolation for sample-rate conversion and mono->stereo duplication.
     */
    fun accumulate(
        chunk: ShortArray,
        srcRate: Int,
        srcCh: Int,
        mix: FloatArray,
        targetFrames: Int,
        targetCh: Int
    ) {
        val srcFrames = chunk.size / srcCh
        if (srcFrames <= 0) return
        val ratio = srcFrames.toDouble() / targetFrames
        val srcFramesMax = srcFrames - 1
        for (t in 0 until targetFrames) {
            val pos = t * ratio
            val i0 = min(pos.toInt(), srcFramesMax)
            val i1 = min(i0 + 1, srcFramesMax)
            val frac = (pos - i0).toFloat()
            val out = t * targetCh
            for (c in 0 until targetCh) {
                val sc = if (srcCh == 1) 0 else c
                val v0 = chunk[i0 * srcCh + sc] / 32768f
                val v1 = chunk[i1 * srcCh + sc] / 32768f
                mix[out + c] += v0 + (v1 - v0) * frac
            }
        }
    }

    fun clampAndConvertToShorts(mix: FloatArray, out: ShortArray) {
        for (i in mix.indices) {
            var v = mix[i]
            if (v > 1f) v = 1f else if (v < -1f) v = -1f
            out[i] = (v * 32767f).toInt().toShort()
        }
    }

    fun scale(mix: FloatArray, factor: Float) {
        for (i in mix.indices) mix[i] *= factor
    }
}
