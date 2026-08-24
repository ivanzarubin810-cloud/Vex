package io.vex.recorder.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.vex.recorder.VexApp
import io.vex.recorder.data.RecordSettings
import io.vex.recorder.record.RecordingState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as VexApp).container

    val settings: StateFlow<RecordSettings> = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RecordSettings())

    val recordingStatus = RecordingState.status.asStateFlow()
    val elapsedMs = RecordingState.elapsedMs.asStateFlow()
    val outputPath = RecordingState.outputPath.asStateFlow()

    fun setOutputFolder(uri: String) {
        viewModelScope.launch { container.settingsRepository.setOutputFolder(uri) }
    }
}