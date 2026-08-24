package io.vex.recorder

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import io.vex.recorder.data.RecordingRepository
import io.vex.recorder.data.SettingsRepository
import io.vex.recorder.data.room.RecordingDatabase
import io.vex.recorder.record.RecordingService

/**
 * Application entry point. Hosts a simple manual DI container ([AppContainer])
 * and creates the notification channels used by the recording/overlay services.
 */
class VexApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                RecordingService.CHANNEL_RECORDING,
                "Recording",
                NotificationManager.IMPORTANCE_LOW
            )
        )
    }
}

/** Manual dependency injection container. */
class AppContainer(app: Application) {

    val settingsRepository: SettingsRepository by lazy { SettingsRepository(app) }

    val database: RecordingDatabase by lazy { RecordingDatabase.get(app) }

    val recordingRepository: RecordingRepository by lazy {
        RecordingRepository(database.recordingDao())
    }
}
