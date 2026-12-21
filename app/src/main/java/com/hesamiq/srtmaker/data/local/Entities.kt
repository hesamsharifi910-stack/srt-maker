package com.hesamiq.srtmaker.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
  @PrimaryKey val id: String,
  val name: String,
  val folderName: String,
  val sourceVideoUri: String,
  val sourceFileName: String,
  val sourceSizeBytes: Long,
  val durationMs: Long,
  val detectedLanguage: String? = null,
  val detectedLanguageCode: String? = null,
  val originalSrtUri: String? = null,
  val originalSrtFileName: String? = null,
  val taskState: String,
  val transcriptionModelId: String? = null,
  val translationModelId: String? = null,
  val totalChunks: Int = 0,
  val completedChunks: Int = 0,
  val cueCount: Int = 0,
  val lastErrorMessage: String? = null,
  val createdAtMs: Long,
  val updatedAtMs: Long,
)

@Entity(
  tableName = "audio_chunks",
  foreignKeys =
    [
      ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index("projectId"), Index(value = ["projectId", "chunkIndex"], unique = true)],
)
data class AudioChunkEntity(
  @PrimaryKey val id: String,
  val projectId: String,
  val chunkIndex: Int,
  val startOffsetMs: Long,
  val endOffsetMs: Long,
  val overlapBeforeMs: Long,
  val overlapAfterMs: Long,
  val tempFilePath: String,
  val mimeType: String,
  val byteSize: Long,
  val status: String,
  val retryCount: Int = 0,
  val rawTranscriptJson: String? = null,
  val detectedLanguage: String? = null,
  val providerRequestId: String? = null,
  val errorMessage: String? = null,
  val updatedAtMs: Long,
)

@Entity(
  tableName = "subtitle_cues",
  foreignKeys =
    [
      ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index(value = ["projectId", "trackLanguageCode", "sequenceNumber"])],
)
data class SubtitleCueEntity(
  @PrimaryKey val id: String,
  val projectId: String,
  val trackLanguageCode: String,
  val cueId: String,
  val sequenceNumber: Int,
  val startTimeMs: Long,
  val endTimeMs: Long,
  val text: String,
  val sourceChunkId: String? = null,
)

@Entity(
  tableName = "translation_tracks",
  foreignKeys =
    [
      ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index("projectId"), Index(value = ["projectId", "languageCode"], unique = true)],
)
data class TranslationTrackEntity(
  @PrimaryKey val id: String,
  val projectId: String,
  val languageCode: String,
  val languageName: String,
  val status: String,
  val outputSrtUri: String? = null,
  val outputFileName: String? = null,
  val totalBatches: Int = 0,
  val completedBatches: Int = 0,
  val errorMessage: String? = null,
  val updatedAtMs: Long,
)

@Entity(
  tableName = "translation_batches",
  foreignKeys =
    [
      ForeignKey(
        entity = TranslationTrackEntity::class,
        parentColumns = ["id"],
        childColumns = ["trackId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index("trackId"), Index(value = ["trackId", "batchIndex"], unique = true)],
)
data class TranslationBatchEntity(
  @PrimaryKey val id: String,
  val trackId: String,
  val projectId: String,
  val batchIndex: Int,
  val cueIdsJson: String,
  val translatedJson: String? = null,
  val status: String,
  val retryCount: Int = 0,
  val errorMessage: String? = null,
  val updatedAtMs: Long,
)
