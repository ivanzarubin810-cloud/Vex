package io.vex.recorder.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.util.Log

/**
 * Captures non-root internal/app audio using AudioPlaybackCapture tied to the
 * active MediaProjection token. Playback capture is always delivered in 16-bit
 * PCM and generally at 48kHz stereo regardless of the requested format.
 */
class PlaybackCaptureSource(
    private val mediaProjection: MediaProjection,
    private val onError: (String) -> Unit
) : PcmChunkSource {

    override val sampleRate: Int = 48000
    override val channels: Int = 2

    private var audioRecord: AudioRecord? = null
    private var buffer: ShortArray? = null
    private var started = false

    override fun start() {
        if (started) return
        val config = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .addMatchingUsage(AudioAttributes.USAGE_ASSISTANT)
            .addMatchingUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .addMatchingUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .build()

        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()

        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val record = runCatching {
            AudioRecord.Builder()
                .setAudioFormat(format)
                .setBufferSizeInBytes(maxOf(minBuf * 2, 1920 * 2 * 4))
                .setAudioPlaybackCaptureConfig(config)
                .build()
        }.getOrNull() ?: run {
            onError("Internal audio capture is not available on this device")
            return
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            onError("Internal audio capture failed to initialize")
            return
        }
        audioRecord = record
        record.startRecording()
        started = true
        Log.d(TAG, "Playback capture started")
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
        private const val TAG = "VexPlayback"
    }
}
