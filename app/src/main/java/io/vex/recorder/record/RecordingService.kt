package io.vex.recorder.record

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.MediaStore
import android.util.Log
import androidx.core.app.NotificationCompat
import io.vex.recorder.MainActivity
import io.vex.recorder.R
import io.vex.recorder.data.RecordSettings
import io.vex.recorder.data.room.RecordingEntity
import io.vex.recorder.overlay.FloatingOverlayService
import io.vex.recorder.VexApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Singleton observable state of the current recording session.
 */
object RecordingState {
    enum class Status { IDLE, RECORDING, PAUSED }

    val status: MutableStateFlow<RecordingState.Status> = MutableStateFlow(RecordingState.Status.IDLE)
    val elapsedMs: MutableStateFlow<Long> = MutableStateFlow(0L)
    val outputPath: MutableStateFlow<String?> = MutableStateFlow(null)
    val isOverlayVisible: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val recordingId: MutableStateFlow<Long?> = MutableStateFlow(null)
}

/**
 * Foreground service that owns the [MediaProjection], [ScreenRecorder], and
 * recording lifecycle. It runs with foreground service type
 * `mediaProjection` (and `microphone` when mic is active) on API 34+.
 */
class RecordingService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var recorder: ScreenRecorder? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var startedAt = 0L
    private var output: RecordOutput.OutputTarget? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val projectionManager by lazy {
        getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    }
    private val notificationManager by lazy {
        getSystemService(NOTIFICATION_SERVICE) as NotificationManager
    }
    private val app by lazy { application as VexApp }

    // ------------------------------------------------------------------
    // Intent actions
    // ------------------------------------------------------------------
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStart(intent)
            ACTION_PAUSE -> handlePause()
            ACTION_RESUME -> handleResume()
            ACTION_STOP -> handleStop()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releaseProjection()
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // Start
    // ------------------------------------------------------------------
    private fun handleStart(intent: Intent) {
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, -1)
        val data = intent.parcelableExtra(EXTRA_DATA, Intent::class.java) ?: run {
            Log.w(TAG, "No MediaProjection data in start intent")
            return
        }
        val settings = intent.serializableExtra(EXTRA_SETTINGS, RecordSettings::class.java)
            ?: RecordSettings()

        // Build notification & start foreground with the required service types
        val notification = buildNotification(false)
        if (Build.VERSION.SDK_INT >= 34) {
            val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            startForeground(NOTIFICATION_ID, notification, type)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        // Acquire wakelock
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Vex:Recording")
        wakeLock?.acquire(4 * 60 * 60 * 1000L) // 4 hour max

        // Create MediaProjection
        val projection = projectionManager.getMediaProjection(resultCode, data)
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                Log.w(TAG, "MediaProjection stopped externally")
                if (RecordingState.status.value != RecordingState.Status.IDLE) {
                    handleStop()
                }
            }
        }, null)
        mediaProjection = projection

        // Create output file
        val output = RecordOutput(this).createOutput(settings) ?: run {
            onError("Unable to create output file")
            return
        }
        this.output = output

        // Create recorder
        val density = resources.displayMetrics.densityDpi
        val rec = ScreenRecorder(
            context = this,
            mediaProjection = projection,
            settings = settings,
            outputPath = output.file,
            outputPfd = output.pfd,
            displayDensity = density,
            onError = { /* handled by state */ },
            onStateChange = { state -> onRecorderStateChanged(state, settings) }
        )
        recorder = rec
        startedAt = System.currentTimeMillis()
        rec.start()
        RecordingState.status.value = RecordingState.Status.RECORDING
        RecordingState.outputPath.value = output.displayPath

        // Periodically update elapsed time
        scope.launch {
            while (RecordingState.status.value != RecordingState.Status.IDLE) {
                delay(200)
                if (RecordingState.status.value == RecordingState.Status.RECORDING) {
                    RecordingState.elapsedMs.value = System.currentTimeMillis() - startedAt
                }
            }
        }

        // Start overlay if enabled
        if (settings.showOverlay) {
            startOverlay()
        }
        Log.d(TAG, "Recording started")
    }

    // ------------------------------------------------------------------
    // Pause / Resume
    // ------------------------------------------------------------------
    private fun handlePause() {
        recorder?.pause()
        RecordingState.status.value = RecordingState.Status.PAUSED
        updateNotification(true)
    }

    private fun handleResume() {
        recorder?.resume()
        RecordingState.status.value = RecordingState.Status.RECORDING
        updateNotification(false)
    }

    // ------------------------------------------------------------------
    // Stop
    // ------------------------------------------------------------------
    private fun handleStop() {
        recorder?.stop()
        wakeLock?.let {
            runCatching { it.release() }
            wakeLock = null
        }
        stopOverlay()
        stopForegroundCompat(true)
        stopSelf()
    }

    // ------------------------------------------------------------------
    // Recorder state callback
    // ------------------------------------------------------------------
    private fun onRecorderStateChanged(state: ScreenRecorder.RecorderState, settings: RecordSettings) {
        when (state) {
            is ScreenRecorder.RecorderState.Finished -> {
                // Finalize MediaStore entry
                output?.uri?.let { uri ->
                    runCatching {
                        val values = android.content.ContentValues().apply {
                            put(MediaStore.Video.Media.IS_PENDING, 0)
                            put(MediaStore.Video.Media.DURATION, state.durationMs)
                            put(MediaStore.Video.Media.WIDTH, settings.width)
                            put(MediaStore.Video.Media.HEIGHT, settings.height)
                        }
                        contentResolver.update(uri, values, null, null)
                    }
                }
                // Insert into Room history
                scope.launch {
                    val entity = RecordingEntity(
                        path = state.outputPath,
                        displayName = output?.file?.name ?: "Recording",
                        width = settings.width,
                        height = settings.height,
                        fps = settings.fps,
                        audioSource = settings.audioSource.name,
                        durationMs = state.durationMs,
                        sizeBytes = state.sizeBytes,
                        createdAt = System.currentTimeMillis()
                    )
                    val id = app.container.recordingRepository.add(entity)
                    RecordingState.recordingId.value = id
                }
                RecordingState.status.value = RecordingState.Status.IDLE
                RecordingState.elapsedMs.value = 0
                RecordingState.outputPath.value = null
            }
            is ScreenRecorder.RecorderState.Failed -> {
                RecordingState.status.value = RecordingState.Status.IDLE
                RecordingState.elapsedMs.value = 0
                RecordingState.outputPath.value = null
            }
            else -> {}
        }
    }

    // ------------------------------------------------------------------
    // Notification
    // ------------------------------------------------------------------
    private fun buildNotification(paused: Boolean): Notification {
        val stopPending = PendingIntent.getService(
            this, 0, Intent(this, RecordingService::class.java).apply {
                action = ACTION_STOP
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val pausePending = PendingIntent.getService(
            this, 1, Intent(this, RecordingService::class.java).apply {
                action = if (paused) ACTION_RESUME else ACTION_PAUSE
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_RECORDING)
            .setContentTitle("Vex - ${if (paused) "Paused" else "Recording"}")
            .setContentText("Tap to open controls")
            .setSmallIcon(R.drawable.ic_notification_record)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, if (paused) "Resume" else "Pause", pausePending)
            .addAction(0, "Stop", stopPending)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()
    }

    private fun updateNotification(paused: Boolean) {
        val n = buildNotification(paused)
        notificationManager.notify(NOTIFICATION_ID, n)
    }

    // ------------------------------------------------------------------
    // Overlay
    // ------------------------------------------------------------------
    private fun startOverlay() {
        RecordingState.isOverlayVisible.value = true
        startService(Intent(this, FloatingOverlayService::class.java))
    }

    private fun stopOverlay() {
        RecordingState.isOverlayVisible.value = false
        stopService(Intent(this, FloatingOverlayService::class.java))
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------
    private fun releaseProjection() {
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
    }

    private fun onError(msg: String) {
        Log.e(TAG, msg)
        RecordingState.status.value = RecordingState.Status.IDLE
        RecordingState.elapsedMs.value = 0
        RecordingState.outputPath.value = null
        stopForegroundCompat(true)
        stopSelf()
    }

    companion object {
        const val TAG = "VexRecordingService"
        const val NOTIFICATION_ID = 1001
        const val CHANNEL_RECORDING = "recording"

        const val ACTION_START = "io.vex.recorder.START"
        const val ACTION_PAUSE = "io.vex.recorder.PAUSE"
        const val ACTION_RESUME = "io.vex.recorder.RESUME"
        const val ACTION_STOP = "io.vex.recorder.STOP"

        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "data"
        const val EXTRA_SETTINGS = "settings"

        fun start(context: Context, resultCode: Int, data: Intent, settings: RecordSettings) {
            val intent = Intent(context, RecordingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA, data)
                putExtra(EXTRA_SETTINGS, settings)
            }
            context.startForegroundService(intent)
        }

        fun pause(context: Context) {
            context.startService(Intent(context, RecordingService::class.java).apply { action = ACTION_PAUSE })
        }

        fun resume(context: Context) {
            context.startService(Intent(context, RecordingService::class.java).apply { action = ACTION_RESUME })
        }

        fun stop(context: Context) {
            context.startService(Intent(context, RecordingService::class.java).apply { action = ACTION_STOP })
        }
    }
}

private inline fun <reified T : android.os.Parcelable> Intent.parcelableExtra(key: String, clazz: Class<T>): T? =
    if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(key, clazz)
    else @Suppress("DEPRECATION") getParcelableExtra(key) as? T

private inline fun <reified T : java.io.Serializable> Intent.serializableExtra(key: String, clazz: Class<T>): T? =
    if (Build.VERSION.SDK_INT >= 33) getSerializableExtra(key, clazz)
    else @Suppress("DEPRECATION") getSerializableExtra(key) as? T

private fun Service.stopForegroundCompat(removeNotification: Boolean) {
    if (Build.VERSION.SDK_INT >= 33) stopForeground(Service.STOP_FOREGROUND_REMOVE)
    else @Suppress("DEPRECATION") stopForeground(removeNotification)
}