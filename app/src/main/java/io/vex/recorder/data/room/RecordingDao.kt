package io.vex.recorder.data.room

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RecordingDao {

    @Query("SELECT * FROM recordings ORDER BY created_at DESC")
    fun observeAll(): Flow<List<RecordingEntity>>

    @Query("SELECT * FROM recordings ORDER BY created_at DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<RecordingEntity>

    @Query("SELECT * FROM recordings WHERE id = :id")
    suspend fun byId(id: Long): RecordingEntity?

    @Insert
    suspend fun insert(entity: RecordingEntity): Long

    @Delete
    suspend fun delete(entity: RecordingEntity)

    @Query("SELECT * FROM recordings WHERE path = :path")
    suspend fun byPath(path: String): RecordingEntity?
}
