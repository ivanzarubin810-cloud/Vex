package io.vex.recorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.vex.recorder.data.AudioSource
import io.vex.recorder.overlay.FloatingOverlayService
import io.vex.recorder.root.RootUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect

private val resolutions = listOf(
    Triple(3840, 2160, "4K (3840x2160)"),
    Triple(2560, 1440, "1440p (2560x1440)"),
    Triple(1920, 1080, "1080p (1920x1080)"),
    Triple(1280, 720, "720p (1280x720)"),
    Triple(960, 540, "540p (960x540)"),
    Triple(854, 480, "480p (854x480)")
)

private val fpsOptions = listOf(24, 30, 60)
private val bitrateOptions = listOf(2_000_000, 4_000_000, 6_000_000, 8_000_000, 12_000_000, 16_000_000)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenOverlaySettings: () -> Unit,
    onOpenOutputPicker: () -> Unit,
    navController: NavController? = null
) {
    val settings by viewModel.settings.collectAsState()
    val context = LocalContext.current

    var isRooted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isRooted = withContext(Dispatchers.IO) { RootUtils.isRooted() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    if (navController != null) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { SectionHeader("Video") }

            item {
                SettingCard {
                    SettingDropdown(
                        label = "Resolution",
                        selected = "${settings.width}x${settings.height}",
                        options = resolutions.map { it.third },
                        onSelect = { idx ->
                            val (h, w) = resolutions[idx]
                            viewModel.setResolution(w, h)
                        }
                    )
                }
            }

            item {
                SettingCard {
                    SettingDropdown(
                        label = "Frame rate",
                        selected = "${settings.fps} fps",
                        options = fpsOptions.map { "$it fps" },
                        onSelect = { idx -> viewModel.setFps(fpsOptions[idx]) }
                    )
                }
            }

            item {
                SettingCard {
                    SettingDropdown(
                        label = "Bitrate",
                        selected = formatBitrate(settings.bitrate),
                        options = bitrateOptions.map { formatBitrate(it) },
                        onSelect = { idx -> viewModel.setBitrate(bitrateOptions[idx]) }
                    )
                }
            }

            item { SectionHeader("Audio") }

            item {
                SettingCard {
                    SettingDropdown(
                        label = "Audio source",
                        selected = settings.audioSource.label,
                        options = AudioSource.entries.map { it.label },
                        onSelect = { idx -> viewModel.setAudioSource(AudioSource.entries[idx]) }
                    )
                }
            }

            item {
                SettingCard {
                    SettingSwitch(
                        label = "Microphone",
                        checked = settings.micEnabled,
                        onChecked = viewModel::setMicEnabled
                    )
                    if (!settings.micEnabled) {
                        Text(
                            text = "Mic input is disabled for the selected source.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (settings.audioSource.usesAlsa) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                text = if (isRooted) {
                                    "Root detected. System audio (downlink + output) will be captured via ALSA."
                                } else {
                                    "Root not detected. ALSA system audio requires a rooted device with su."
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            if (settings.audioSource.usesPlaybackCapture) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                text = "Internal audio uses playback capture. Apps may opt out of being captured; protected content and some calls won't be recorded.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            item { SectionHeader("Behavior") }

            item {
                SettingCard {
                    SettingSwitch(
                        label = "Orientation lock",
                        checked = settings.orientationLock,
                        onChecked = viewModel::setOrientationLock
                    )
                }
            }

            item {
                SettingCard {
                    SettingSwitch(
                        label = "Floating controls overlay",
                        checked = settings.showOverlay,
                        onChecked = viewModel::setShowOverlay
                    )
                    if (settings.showOverlay && !FloatingOverlayService.canDrawOverlays(context)) {
                        OutlinedButton(
                            onClick = onOpenOverlaySettings,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Grant overlay permission")
                        }
                    }
                }
            }

            item { SectionHeader("Storage") }

            item {
                SettingCard {
                    Text(
                        text = if (settings.outputFolder.isBlank()) "Default (Movies/Vex)"
                        else "Custom folder",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = settings.outputFolder.ifBlank { "Recordings are saved to Movies/Vex" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onOpenOutputPicker, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (settings.outputFolder.isBlank()) "Choose output folder"
                            else "Change output folder"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
private fun SettingCard(content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingDropdown(
    label: String,
    selected: String,
    options: List<String>,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            androidx.compose.material3.OutlinedTextField(
                value = selected,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryEditable),
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) }
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEachIndexed { index, option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            onSelect(index)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingSwitch(
    label: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

private fun formatBitrate(bps: Int): String =
    if (bps >= 1_000_000) "${bps / 1_000_000} Mbps" else "${bps / 1000} kbps"