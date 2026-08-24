package io.vex.recorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.vex.recorder.data.AudioSource
import io.vex.recorder.data.RecordSettings
import io.vex.recorder.record.RecordingService
import io.vex.recorder.record.RecordingState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.lazy.LazyColumn

@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    status: RecordingState.Status,
    onStartRecording: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Vex",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Screen & audio recorder",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            when (status) {
                RecordingState.Status.IDLE -> {
                    RecordButton(onClick = onStartRecording)
                }
                RecordingState.Status.RECORDING, RecordingState.Status.PAUSED -> {
                    RecordingControls(status = status, context = context)
                }
            }
        }

        item {
            if (status != RecordingState.Status.IDLE) {
                TimerCard(status = status)
            }
        }

        item {
            SettingsSummaryCard(settings = settings)
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onNavigateToHistory) {
                    Icon(Icons.AutoMirrored.Filled.List, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("History")
                }
                OutlinedButton(onClick = onNavigateToSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("Settings")
                }
            }
        }
    }
}

@Composable
private fun RecordButton(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(140.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Start recording",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = "Record",
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }
    }
}

@Composable
private fun RecordingControls(status: RecordingState.Status, context: android.content.Context) {
    val paused = status == RecordingState.Status.PAUSED
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        IconButton(
            onClick = {
                if (paused) RecordingService.resume(context) else RecordingService.pause(context)
            },
            modifier = Modifier.size(64.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (paused) Icons.Filled.PlayArrow else AppIcons.Pause,
                        contentDescription = if (paused) "Resume" else "Pause",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }
        IconButton(
            onClick = { RecordingService.stop(context) },
            modifier = Modifier.size(64.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.Stop,
                        contentDescription = "Stop",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TimerCard(status: RecordingState.Status) {
    val elapsed by RecordingState.elapsedMs.collectAsState()
    val paused = status == RecordingState.Status.PAUSED

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (paused) "Paused" else "Recording",
                color = if (paused) MaterialTheme.colorScheme.secondary
                else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = formatElapsed(elapsed),
                fontSize = 40.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun SettingsSummaryCard(settings: RecordSettings) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Recording setup", style = MaterialTheme.typography.titleMedium)
            SummaryRow("Resolution", "${settings.width}x${settings.height}")
            SummaryRow("FPS", "${settings.fps}")
            SummaryRow("Bitrate", formatBitrate(settings.bitrate))
            SummaryRow("Audio", audioLabel(settings))
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}

private fun audioLabel(settings: RecordSettings): String =
    if (settings.audioSource == AudioSource.NONE) "Disabled"
    else if (!settings.micEnabled && settings.audioSource.usesMic) {
        when {
            settings.audioSource.usesPlaybackCapture -> AudioSource.INTERNAL.label
            settings.audioSource.usesAlsa -> AudioSource.ROOT_ALSA.label
            else -> "Disabled"
        }
    } else settings.audioSource.label

private fun formatBitrate(bps: Int): String =
    if (bps >= 1_000_000) "${bps / 1_000_000} Mbps" else "${bps / 1000} kbps"

private fun formatElapsed(ms: Long): String {
    val totalSeconds = ms / 1000
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%02d:%02d:%02d".format(h, m, s)
    else "%02d:%02d".format(m, s)
}