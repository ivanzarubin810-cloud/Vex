package io.vex.recorder

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import io.vex.recorder.record.RecordingService
import io.vex.recorder.ui.MainViewModel
import io.vex.recorder.ui.VexNav
import io.vex.recorder.ui.theme.VexTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val projectionManager by lazy {
        getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    }

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCaptureIntent() else notifyPermissionDenied()
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* recording continues regardless */ }

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            RecordingService.start(this, result.resultCode, result.data!!, viewModel.settings.value)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Notification permission on API 33+
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            VexTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val settings by viewModel.settings.collectAsStateWithLifecycle()
                    val status by viewModel.recordingStatus.collectAsStateWithLifecycle()

                    LaunchedEffect(settings.orientationLock) {
                        requestedOrientation = if (settings.orientationLock) {
                            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED
                        } else {
                            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        }
                    }

                    VexNav(
                        viewModel = viewModel,
                        status = status,
                        onStartRecording = { startRecordingFlow() },
                        onOpenOverlaySettings = { openOverlaySettings() },
                        onOpenOutputPicker = { openOutputPicker() }
                    )
                }
            }
        }
    }

    private fun startRecordingFlow() {
        val settings = viewModel.settings.value
        if (settings.audioSource != io.vex.recorder.data.AudioSource.NONE &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            launchCaptureIntent()
        }
    }

    private fun launchCaptureIntent() {
        captureLauncher.launch(projectionManager.createScreenCaptureIntent())
    }

    private fun notifyPermissionDenied() {
        // Surface a toast; UI flow simply won't start recording.
        android.widget.Toast.makeText(this, "Microphone permission is required for audio", android.widget.Toast.LENGTH_LONG).show()
    }

    private fun openOverlaySettings() {
        runCatching {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        }
    }

    private fun openOutputPicker() {
        runCatching {
            outputFolderLauncher.launch(
                Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                )
            )
        }
    }

    private val outputFolderLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                }
                viewModel.setOutputFolder(uri.toString())
            }
        }
    }
}