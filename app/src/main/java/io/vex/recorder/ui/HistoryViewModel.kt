package io.vex.recorder.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.vex.recorder.VexApp
import io.vex.recorder.data.room.RecordingEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class HistoryViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = (application as VexApp).container.recordingRepository

    val recordings: StateFlow<List<RecordingEntity>> = repo.recordings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun delete(entity: RecordingEntity) {
        viewModelScope.launch {
            deleteFile(entity)
            repo.remove(entity)
        }
    }

    fun share(context: Context, entity: RecordingEntity) {
        viewModelScope.launch {
            val uri = resolveShareUri(context, entity)
            if (uri == null) return@launch
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(send, "Share recording").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun play(context: Context, entity: RecordingEntity) {
        val uri = resolveShareUri(context, entity) ?: return
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/mp4")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private fun deleteFile(entity: RecordingEntity) {
        runCatching {
            val app = getApplication<Application>()
            if (entity.path.startsWith("content://")) {
                app.contentResolver.delete(android.net.Uri.parse(entity.path), null, null)
            } else {
                File(entity.path).delete()
            }
        }
    }

    private fun resolveShareUri(context: Context, entity: RecordingEntity): android.net.Uri? {
        return runCatching {
            if (entity.path.startsWith("content://")) {
                android.net.Uri.parse(entity.path)
            } else {
                val file = File(entity.path)
                if (file.exists()) {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                } else {
                    null
                }
            }
        }.getOrNull()
    }
}