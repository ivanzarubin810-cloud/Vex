package io.vex.recorder.record

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Surface
import io.vex.recorder.audio.AlsaSource
import io.vex.recorder.audio.MicSource
import io.vex.recorder.audio.PcmChunkSource
import io.vex.recorder.audio.PcmMixer
import io.vex.recorder.audio.PlaybackCaptureSource
import io.vex.recorder.data.AudioSource
import io.vex.recorder.data.RecordSettings
import io.vex.recorder.encode.AudioEncoder
import io.vex.recorder.encode.Mp4Muxer
import io.vex.recorder.encode.VideoEncoder
import io.vex.recorder.root.RootUtils
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Orchestrates the full screen recording pipeline: video encoder backed by
 * a VirtualDisplay, optional audio capture (mic, playback-capture, ALSA) mixed
 * through [PcmMixer] into an AAC encoder, and an [Mp4Muxer] that writes the
 * final MP4.
 */
class ScreenRecorder(
    private val context: Context,
    private val mediaProjection: MediaProjection,
    private val settings: RecordSettings,
    private val outputPath: File,
    private val outputPfd: ParcelFileDescriptor?,
    private val displayDensity: Int,
    private val onError: (String) -> Unit,
    private val onStateChange: (RecorderState) -> Unit
) {

    sealed class RecorderState {
        data object Idle : RecorderState()
        data object Recording : RecorderState()
        data object Paused : RecorderState()
        data class Finished(val outputPath: String, val durationMs: Long, val sizeBytes: Long) : RecorderState()
        data class Failed(val error: String) : RecorderState()
    }

    private var muxer: Mp4Muxer? = null
    private var videoEncoder: VideoEncoder? = null
    private var audioEncoder: AudioEncoder? = null
    private var mixer: PcmMixer? = null
    private var virtualDisplay: VirtualDisplay? = null
    private val audioSources = mutableListOf<PcmChunkSource>()
    private var videoDrainThread: Thread? = null
    private var audioDrainThread: Thread? = null
    @Volatile private var running = false
    @Volatile private var paused = false
    private val finishRequested = AtomicBoolean(false)
    private val startTimeUs = System.nanoTime() / 1000
    @Volatile private var lastVideoPts = 0L
    @Volatile private var lastAudioPts = 0L

    fun start() {
        if (running) return
        running = true
        onStateChange(RecorderState.Recording)

        // -- Muxer --
        val mux = if (outputPfd != null) {
            Mp4Muxer.create(outputPfd.fileDescriptor)
        } else {
            Mp4Muxer.create(outputPath.absolutePath)
        }
        mux.setExpectsAudio(settings.effectiveSources.isNotEmpty())
        muxer = mux

        // -- Video encoder --
        val vEnc = VideoEncoder(
            settings.width, settings.height, settings.fps, settings.bitrate, mux, onError
        )
        vEnc.prepare()
        videoEncoder = vEnc

        // -- Virtual Display --
        virtualDisplay = mediaProjection.createVirtualDisplay(
            "VexCapture",
            settings.width, settings.height, displayDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            vEnc.surface, null, null
        )

        // -- Audio --
        if (settings.effectiveSources.isNotEmpty()) {
            val aEnc = AudioEncoder(48000, 2, 64000, mux, onError)
            aEnc.prepare()
            audioEncoder = aEnc

            val mix = PcmMixer(48000, 2) { pcm ->
                val now = (System.nanoTime() / 1000) - startTimeUs
                audioEncoder?.apply { writePcm(pcm, now) }
            }
            mixer = mix

            for (src in settings.effectiveSources) {
                val source = when (src) {
                    AudioSource.MIC_ONLY -> MicSource(onError)
                    AudioSource.INTERNAL -> PlaybackCaptureSource(mediaProjection, onError)
                    AudioSource.ROOT_ALSA -> {
                        val devices = RootUtils.listAlsaCaptureDevices()
                        if (devices.isEmpty()) {
                            onError("No ALSA capture devices found")
                            continue
                        }
                        AlsaSource(devices.first(), onError)
                    }
                    else -> continue
                }
                source.start()
                audioSources += source
                mix.addSource(source)
            }
            mix.start()
        }

        // -- Watchdog: await muxer tracks --
        Thread({ mux.awaitStart(6000) }, "VexMuxerWatchdog").start()

        // -- Drain threads --
        videoDrainThread = Thread({ videoDrainLoop() }, "VexVideoDrain").apply { start() }
        if (audioEncoder != null) {
            audioDrainThread = Thread({ audioDrainLoop() }, "VexAudioDrain").apply { start() }
        }

        Log.d(TAG, "Recording started -> ${outputPath.name}")
    }

    fun pause() {
        if (!running || paused) return
        paused = true
        videoEncoder?.suspend()
        virtualDisplay?.release()
        virtualDisplay = null
        mixer?.pause()
        onStateChange(RecorderState.Paused)
        Log.d(TAG, "Recording paused")
    }

    fun resume() {
        if (!running || !paused) return
        paused = false
        videoEncoder?.resume()
        videoEncoder?.let { vEnc ->
            virtualDisplay = mediaProjection.createVirtualDisplay(
                "VexCapture",
                settings.width, settings.height, displayDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                vEnc.surface, null, null
            )
        }
        mixer?.resume()
        onStateChange(RecorderState.Recording)
        Log.d(TAG, "Recording resumed")
    }

    fun stop() {
        if (!running) return
        running = false
        finishRequested.set(true)
        Log.d(TAG, "Stopping recording...")

        videoEncoder?.signalEndOfStream()
        audioEncoder?.signalEndOfStream()

        // Wait for drain threads to finish
        videoDrainThread?.join(3000)
        audioDrainThread?.join(3000)

        // Release resources
        virtualDisplay?.release()
        virtualDisplay = null
        mixer?.stop()
        audioSources.forEach { it.stop() }
        audioSources.clear()
        videoEncoder?.release()
        audioEncoder?.release()
        muxer?.finish()

        val duration = (System.nanoTime() / 1000 - startTimeUs) / 1000
        val size = outputPfd?.statSize
            ?: runCatching { outputPath.length() }.getOrDefault(0L)
        runCatching { outputPfd?.close() }

        val finalPath = outputPath.absolutePath
        Log.d(TAG, "Recording finished: $finalPath (${duration}ms, ${size}bytes)")
        onStateChange(RecorderState.Finished(finalPath, duration, size))
    }

    val isPaused: Boolean get() = paused

    private fun videoDrainLoop() {
        while (!finishRequested.get()) {
            try {
                val alive = videoEncoder?.drain(System.nanoTime() / 1000) ?: false
                if (!alive) break
            } catch (e: Exception) {
                if (!finishRequested.get()) onError("Video drain error: ${e.message}")
                break
            }
        }
    }

    private fun audioDrainLoop() {
        while (!finishRequested.get()) {
            try {
                val alive = audioEncoder?.drain(System.nanoTime() / 1000) ?: false
                if (!alive) break
                Thread.sleep(5)
            } catch (e: Exception) {
                if (!finishRequested.get()) onError("Audio drain error: ${e.message}")
                break
            }
        }
    }

    companion object {
        private const val TAG = "VexScreenRecorder"
    }
}