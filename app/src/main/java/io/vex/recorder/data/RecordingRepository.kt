package io.vex.recorder.data

import android.content.Context
import android.net.Uri
import io.vex.recorder.data.room.RecordingDao
import io.vex.recorder.data.room.RecordingEntity
import kotlinx.coroutines.flow.Flow

class RecordingRepository(private val dao: RecordingDao) {

    val recordings: Flow<List<RecordingEntity>> = dao.observeAll()

    suspend fun add(entity: RecordingEntity): Long = dao.insert(entity)

    suspend fun remove(entity: RecordingEntity) = dao.delete(entity)

    suspend fun findByPath(path: String): RecordingEntity? = dao.byPath(path)
}

/**
 * Resolves where recordings are written and how their stored "path" is reported.
 */
class OutputManager(private val context: Context) {

    fun defaultOutputDir() = context.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES)
        ?.resolve("Vex")

    /** Returns a displayable path/URI for a stored recording, falling back to the raw path. */
    fun displayLocation(rawPath: String): String = rawPath
}
