package io.vex.recorder.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.vex.recorder.VexApp
import io.vex.recorder.data.AudioSource
import io.vex.recorder.data.RecordSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = (application as VexApp).container.settingsRepository

    val settings: StateFlow<RecordSettings> = repo.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RecordSettings())

    fun setResolution(width: Int, height: Int) {
        viewModelScope.launch { repo.setResolution(width, height) }
    }

    fun setFps(fps: Int) {
        viewModelScope.launch { repo.setFps(fps) }
    }

    fun setBitrate(bitrate: Int) {
        viewModelScope.launch { repo.setBitrate(bitrate) }
    }

    fun setMicEnabled(enabled: Boolean) {
        viewModelScope.launch { repo.setMicEnabled(enabled) }
    }

    fun setAudioSource(source: AudioSource) {
        viewModelScope.launch { repo.setAudioSource(source) }
    }

    fun setOrientationLock(enabled: Boolean) {
        viewModelScope.launch { repo.setOrientationLock(enabled) }
    }

    fun setShowOverlay(enabled: Boolean) {
        viewModelScope.launch { repo.setShowOverlay(enabled) }
    }
}