package io.vex.recorder.audio

import android.media.AudioFormat
import android.media.AudioRecord
import android.util.Log

/** Captures the microphone as a [PcmChunkSource] via AudioRecord. */
class MicSource(
    private val onError: (String) -> Unit
) : PcmChunkSource {

    override var sampleRate: Int = 48000
        private set
    override var channels: Int = 2
        private set

    private var audioRecord: AudioRecord? = null
    private var buffer: ShortArray? = null
    private var started = false

    override fun start() {
        if (started) return
        val record = createBestEffortRecord() ?: run {
            onError("Unable to open the microphone")
            return
        }
        audioRecord = record
        sampleRate = record.sampleRate
        channels = if (record.channelCount == 1) 1 else 2
        record.startRecording()
        started = true
        Log.d(TAG, "Mic opened: ${sampleRate}Hz, ${channels}ch")
    }

    private fun createBestEffortRecord(): AudioRecord? {
        for (rate in intArrayOf(48000, 44100, 32000, 16000)) {
            for (channels in intArrayOf(2, 1)) {
                val channelMask = if (channels == 2) {
                    AudioFormat.CHANNEL_IN_STEREO
                } else {
                    AudioFormat.CHANNEL_IN_MONO
                }
                val minBuf = AudioRecord.getMinBufferSize(
                    rate,
                    channelMask,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuf <= 0) continue
                val record = runCatching {
                    AudioRecord(
                        MediaRecorderAudioSource(),
                        rate,
                        channelMask,
                        AudioFormat.ENCODING_PCM_16BIT,
                        maxOf(minBuf * 2, minBuf)
                    )
                }.getOrNull() ?: continue
                if (record.state == AudioRecord.STATE_INITIALIZED) return record
                record.release()
            }
        }
        return null
    }

    override fun readChunk(): ShortArray? {
        val record = audioRecord ?: return null
        val frames = chunkFrames
        val buf = buffer ?: ShortArray(frames * channels).also { buffer = it }
        val read = record.read(buf, 0, buf.size, AudioRecord.READ_BLOCKING)
        if (read <= 0) return null
        return if (read == buf.size) buf else buf.copyOf(read)
    }

    override fun stop() {
        if (!started) return
        started = false
        runCatching { audioRecord?.stop() }
        audioRecord?.release()
        audioRecord = null
        buffer = null
    }

    companion object {
        private const val TAG = "VexMic"

        private fun MediaRecorderAudioSource(): Int =
            android.media.MediaRecorder.AudioSource.MIC
    }
}
