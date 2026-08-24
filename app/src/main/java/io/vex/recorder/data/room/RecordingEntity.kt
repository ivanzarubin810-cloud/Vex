package io.vex.recorder.data.room

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "recordings")
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    /** Absolute file path, MediaStore content URI, or SAF document URI. */
    val path: String,

    val displayName: String,

    val width: Int,
    val height: Int,
    val fps: Int,

    @ColumnInfo(name = "audio_source")
    val audioSource: String,

    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,

    @ColumnInfo(name = "size_bytes")
    val sizeBytes: Long,

    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
