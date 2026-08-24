package io.vex.recorder.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import io.vex.recorder.R
import io.vex.recorder.record.RecordingService
import io.vex.recorder.record.RecordingState
import io.vex.recorder.ui.AppIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * A lightweight floating window (TYPE_APPLICATION_OVERLAY) hosting the recording
 * controls: pause/resume, stop, and a live timer. The window is draggable.
 */
class FloatingOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var composeView: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        showOverlay()
    }

    private fun showOverlay() {
        val view = ComposeView(this).apply {
            setContent {
                MaterialTheme {
                    OverlayControls(
                        context = this@FloatingOverlayService,
                        onDrag = { dx, dy ->
                            val lp = params ?: return@OverlayControls
                            lp.x += dx.toInt()
                            lp.y += dy.toInt()
                            runCatching { windowManager?.updateViewLayout(composeView, lp) }
                        }
                    )
                }
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = 24
        lp.y = 240
        windowManager?.addView(view, lp)
        composeView = view
        params = lp
        RecordingState.isOverlayVisible.value = true
    }

    override fun onDestroy() {
        composeView?.let { runCatching { windowManager?.removeView(it) } }
        composeView = null
        RecordingState.isOverlayVisible.value = false
        scope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle("Vex controls")
            .setContentText("Floating controls active")
            .setSmallIcon(R.drawable.ic_notification_record)
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, io.vex.recorder.MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()

    private fun createNotificationChannel() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Vex overlay", NotificationManager.IMPORTANCE_MIN)
        )
    }

    companion object {
        private const val TAG = "VexOverlayService"
        private const val NOTIFICATION_ID = 1002
        private const val CHANNEL = "overlay"

        fun canDrawOverlays(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= 23) Settings.canDrawOverlays(context) else true
    }
}

@Composable
private fun OverlayControls(context: Context, onDrag: (Float, Float) -> Unit) {
    val status by RecordingState.status.collectAsState()
    val elapsed by RecordingState.elapsedMs.collectAsState()
    val paused = status == RecordingState.Status.PAUSED

    Surface(
        shape = CircleShape,
        color = Color(0xCC10131F),
        shadowElevation = 8.dp,
        modifier = Modifier
            .padding(4.dp)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(Color(0xFFFF5252), CircleShape)
            )
            Text(
                text = formatElapsed(elapsed),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge
            )
            IconButton(
                onClick = {
                    if (paused) RecordingService.resume(context)
                    else RecordingService.pause(context)
                }
            ) {
                Icon(
                    imageVector = if (paused) Icons.Filled.PlayArrow else AppIcons.Pause,
                    contentDescription = if (paused) "Resume" else "Pause",
                    tint = Color.White
                )
            }
            IconButton(onClick = { RecordingService.stop(context) }) {
                Icon(
                    imageVector = AppIcons.Stop,
                    contentDescription = "Stop",
                    tint = Color(0xFFFF5252)
                )
            }
        }
    }
}

private fun formatElapsed(ms: Long): String {
    val totalSeconds = ms / 1000
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%02d:%02d:%02d".format(h, m, s)
    else "%02d:%02d".format(m, s)
}