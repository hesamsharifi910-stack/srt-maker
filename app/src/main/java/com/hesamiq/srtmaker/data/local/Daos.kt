package com.hesamiq.srtmaker.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
  @Query("SELECT * FROM projects ORDER BY updatedAtMs DESC")
  fun observeAllProjects(): Flow<List<ProjectEntity>>

  @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
  fun observeProject(projectId: String): Flow<ProjectEntity?>

  @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
  suspend fun getProject(projectId: String): ProjectEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(project: ProjectEntity)

  @Update
  suspend fun update(project: ProjectEntity)

  @Query(
    "UPDATE projects SET taskState = :state, lastErrorMessage = :error, updatedAtMs = :now WHERE id = :projectId"
  )
  suspend fun updateState(
    projectId: String,
    state: String,
    error: String? = null,
    now: Long = System.currentTimeMillis(),
  )

  @Query("UPDATE projects SET name = :newName, updatedAtMs = :now WHERE id = :projectId")
  suspend fun renameProject(
    projectId: String,
    newName: String,
    now: Long = System.currentTimeMillis(),
  )

  @Query(
    "UPDATE projects SET completedChunks = :completed, totalChunks = :total, updatedAtMs = :now WHERE id = :projectId"
  )
  suspend fun updateChunkProgress(
    projectId: String,
    completed: Int,
    total: Int,
    now: Long = System.currentTimeMillis(),
  )

  @Query("DELETE FROM projects WHERE id = :projectId")
  suspend fun deleteById(projectId: String)
}

@Dao
interface AudioChunkDao {
  @Query("SELECT * FROM audio_chunks WHERE projectId = :projectId ORDER BY chunkIndex ASC")
  fun observeChunks(projectId: String): Flow<List<AudioChunkEntity>>

  @Query("SELECT * FROM audio_chunks WHERE projectId = :projectId ORDER BY chunkIndex ASC")
  suspend fun getChunks(projectId: String): List<AudioChunkEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(chunks: List<AudioChunkEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(chunk: AudioChunkEntity)

  @Query("DELETE FROM audio_chunks WHERE projectId = :projectId")
  suspend fun deleteForProject(projectId: String)
}

@Dao
interface SubtitleCueDao {
  @Query(
    "SELECT * FROM subtitle_cues WHERE projectId = :projectId AND trackLanguageCode = :trackCode ORDER BY sequenceNumber ASC"
  )
  fun observeCues(projectId: String, trackCode: String): Flow<List<SubtitleCueEntity>>

  @Query(
    "SELECT * FROM subtitle_cues WHERE projectId = :projectId AND trackLanguageCode = :trackCode ORDER BY sequenceNumber ASC"
  )
  suspend fun getCues(projectId: String, trackCode: String): List<SubtitleCueEntity>

  @Query(
    "DELETE FROM subtitle_cues WHERE projectId = :projectId AND trackLanguageCode = :trackCode"
  )
  suspend fun deleteTrackCues(projectId: String, trackCode: String)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(cues: List<SubtitleCueEntity>)

  @Transaction
  suspend fun replaceTrackCues(
    projectId: String,
    trackCode: String,
    cues: List<SubtitleCueEntity>,
  ) {
    deleteTrackCues(projectId, trackCode)
    if (cues.isNotEmpty()) insertAll(cues)
  }
}

@Dao
interface TranslationDao {
  @Query("SELECT * FROM translation_tracks WHERE projectId = :projectId ORDER BY updatedAtMs ASC")
  fun observeTracks(projectId: String): Flow<List<TranslationTrackEntity>>

  @Query("SELECT * FROM translation_tracks ORDER BY updatedAtMs DESC")
  fun observeAllTracks(): Flow<List<TranslationTrackEntity>>

  @Query("SELECT * FROM translation_tracks WHERE projectId = :projectId ORDER BY updatedAtMs ASC")
  suspend fun getTracks(projectId: String): List<TranslationTrackEntity>

  @Query(
    "SELECT * FROM translation_tracks WHERE projectId = :projectId AND languageCode = :langCode LIMIT 1"
  )
  suspend fun getTrack(projectId: String, langCode: String): TranslationTrackEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertTrack(track: TranslationTrackEntity)

  @Query("SELECT * FROM translation_batches WHERE trackId = :trackId ORDER BY batchIndex ASC")
  fun observeBatchesForTrack(trackId: String): Flow<List<TranslationBatchEntity>>

  @Query("SELECT * FROM translation_batches WHERE projectId = :projectId ORDER BY trackId, batchIndex ASC")
  fun observeBatchesForProject(projectId: String): Flow<List<TranslationBatchEntity>>

  @Query("SELECT * FROM translation_batches WHERE trackId = :trackId ORDER BY batchIndex ASC")
  suspend fun getBatchesForTrack(trackId: String): List<TranslationBatchEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertBatches(batches: List<TranslationBatchEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertBatch(batch: TranslationBatchEntity)

  @Query("DELETE FROM translation_batches WHERE trackId = :trackId")
  suspend fun deleteBatchesForTrack(trackId: String)

  @Query("DELETE FROM translation_tracks WHERE id = :trackId")
  suspend fun deleteTrack(trackId: String)
}
