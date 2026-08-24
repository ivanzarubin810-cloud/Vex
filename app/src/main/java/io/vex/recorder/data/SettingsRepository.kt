package io.vex.recorder.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Snapshot of all recording preferences, used by the recorder. */
data class RecordSettings(
    val width: Int = 1920,
    val height: Int = 1080,
    val fps: Int = 30,
    val bitrate: Int = 8_000_000,
    val micEnabled: Boolean = true,
    val audioSource: AudioSource = AudioSource.MIC_INTERNAL,
    val outputFolder: String = "",
    val orientationLock: Boolean = false,
    val showOverlay: Boolean = true
) : java.io.Serializable {
    /** Effective audio sources after applying the mic toggle. */
    val effectiveSources: List<AudioSource>
        get() {
            val sources = mutableListOf<AudioSource>()
            if (usesMic) sources += AudioSource.MIC_ONLY
            if (usesPlaybackCapture) sources += AudioSource.INTERNAL
            if (usesAlsa) sources += AudioSource.ROOT_ALSA
            return sources
        }

    private val usesMic: Boolean get() = micEnabled && audioSource.usesMic
    private val usesPlaybackCapture: Boolean get() = audioSource.usesPlaybackCapture
    private val usesAlsa: Boolean get() = audioSource.usesAlsa
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val WIDTH = intPreferencesKey("width")
        val HEIGHT = intPreferencesKey("height")
        val FPS = intPreferencesKey("fps")
        val BITRATE = intPreferencesKey("bitrate")
        val MIC_ENABLED = booleanPreferencesKey("mic_enabled")
        val AUDIO_SOURCE = stringPreferencesKey("audio_source")
        val OUTPUT_FOLDER = stringPreferencesKey("output_folder")
        val ORIENTATION_LOCK = booleanPreferencesKey("orientation_lock")
        val SHOW_OVERLAY = booleanPreferencesKey("show_overlay")
    }

    val settings: Flow<RecordSettings> = context.dataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences())
            else throw e
        }
        .map { p ->
            RecordSettings(
                width = p[Keys.WIDTH] ?: 1920,
                height = p[Keys.HEIGHT] ?: 1080,
                fps = p[Keys.FPS] ?: 30,
                bitrate = p[Keys.BITRATE] ?: 8_000_000,
                micEnabled = p[Keys.MIC_ENABLED] ?: true,
                audioSource = AudioSource.fromName(p[Keys.AUDIO_SOURCE] ?: ""),
                outputFolder = p[Keys.OUTPUT_FOLDER] ?: "",
                orientationLock = p[Keys.ORIENTATION_LOCK] ?: false,
                showOverlay = p[Keys.SHOW_OVERLAY] ?: true
            )
        }

    suspend fun setResolution(width: Int, height: Int) {
        context.dataStore.edit {
            it[Keys.WIDTH] = width
            it[Keys.HEIGHT] = height
        }
    }

    suspend fun setFps(fps: Int) {
        context.dataStore.edit { it[Keys.FPS] = fps }
    }

    suspend fun setBitrate(bitrate: Int) {
        context.dataStore.edit { it[Keys.BITRATE] = bitrate }
    }

    suspend fun setMicEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MIC_ENABLED] = enabled }
    }

    suspend fun setAudioSource(source: AudioSource) {
        context.dataStore.edit { it[Keys.AUDIO_SOURCE] = source.name }
    }

    suspend fun setOutputFolder(uri: String) {
        context.dataStore.edit { it[Keys.OUTPUT_FOLDER] = uri }
    }

    suspend fun setOrientationLock(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ORIENTATION_LOCK] = enabled }
    }

    suspend fun setShowOverlay(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_OVERLAY] = enabled }
    }
}
