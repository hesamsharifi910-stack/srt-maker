package com.hesamiq.srtmaker.pipeline

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.hesamiq.srtmaker.R
import com.hesamiq.srtmaker.core.engine.SrtCodec
import com.hesamiq.srtmaker.core.engine.TranscriptMerger
import com.hesamiq.srtmaker.core.engine.TranslationBatchPlanner
import com.hesamiq.srtmaker.core.model.ChunkStatus
import com.hesamiq.srtmaker.core.model.ChunkTranscriptResult
import com.hesamiq.srtmaker.core.model.RawTranscriptSegment
import com.hesamiq.srtmaker.core.model.SubtitleCue
import com.hesamiq.srtmaker.core.model.SupportedLanguages
import com.hesamiq.srtmaker.core.model.TaskState
import com.hesamiq.srtmaker.core.model.TrackStatus
import com.hesamiq.srtmaker.core.model.TranslationCueInput
import com.hesamiq.srtmaker.core.model.TranslationCueOutput
import com.hesamiq.srtmaker.core.model.ValidationResult
import com.hesamiq.srtmaker.data.ai.ProviderError
import com.hesamiq.srtmaker.data.ai.SubtitleAiProvider
import com.hesamiq.srtmaker.data.ai.TranscriptionRequest
import com.hesamiq.srtmaker.data.ai.TranslationBatchRequest
import com.hesamiq.srtmaker.data.local.AudioChunkEntity
import com.hesamiq.srtmaker.data.local.SrtMakerDatabase
import com.hesamiq.srtmaker.data.local.SubtitleCueEntity
import com.hesamiq.srtmaker.data.local.TranslationBatchEntity
import com.hesamiq.srtmaker.data.local.TranslationTrackEntity
import com.hesamiq.srtmaker.data.preferences.AppPreferences
import com.hesamiq.srtmaker.data.security.ApiKeyVault
import com.hesamiq.srtmaker.data.storage.WorkspaceStorageManager
import com.hesamiq.srtmaker.media.LocalAudioExtractor
import com.hesamiq.srtmaker.media.MediaExtractionException
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class SubtitlePipelineOrchestrator(
  private val context: Context,
  private val database: SrtMakerDatabase,
  private val preferences: AppPreferences,
  private val apiKeyVault: ApiKeyVault,
  private val storage: WorkspaceStorageManager,
  private val extractor: LocalAudioExtractor,
  private val aiProvider: SubtitleAiProvider,
  private val merger: TranscriptMerger = TranscriptMerger(),
  private val batchPlanner: TranslationBatchPlanner = TranslationBatchPlanner(),
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val activeJobs = ConcurrentHashMap<String, Job>()
  private val pauseFlags = ConcurrentHashMap<String, Boolean>()
  private val translationQueueLock = Any()
  private val translationQueues = HashMap<String, ArrayDeque<String>>()
  private val activeTranslationWorkers = HashSet<String>()

  private val _extractionProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
  val extractionProgress: StateFlow<Map<String, Float>> = _extractionProgress.asStateFlow()

  private val notificationManager =
    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

  init {
    ensureNotificationChannel()
  }

  fun startTranscriptionJob(projectId: String) {
    if (activeJobs[projectId]?.isActive == true) return
    pauseFlags[projectId] = false
    val job =
      scope.launch {
        try {
          runTranscriptionPipeline(projectId)
        } catch (_: CancellationException) {
          // Handled explicitly via pause/cancel callers
        } finally {
          activeJobs.remove(projectId)
          clearNotification(projectId)
        }
      }
    activeJobs[projectId] = job
  }

  fun startTranslationJob(projectId: String, targetLanguages: List<String>) {
    val cleanCodes =
      targetLanguages
        .mapNotNull { SupportedLanguages.findByCodeOrName(it)?.code }
        .distinct()
    if (cleanCodes.isEmpty()) return

    val key = "tr_$projectId"
    pauseFlags[projectId] = false

    scope.launch {
      // Immediately mark requested languages as queued in Room so Home ribbon and progress list
      // reflect them right away, even if another language is currently translating.
      enqueueTrackRowsIfNeeded(projectId, cleanCodes)
      database.projectDao().updateState(projectId, TaskState.TRANSLATING.wireName)

      val shouldLaunchWorker: Boolean
      synchronized(translationQueueLock) {
        val queue = translationQueues.getOrPut(projectId) { ArrayDeque() }
        for (code in cleanCodes) {
          if (code !in queue) queue.addLast(code)
        }
        shouldLaunchWorker = activeTranslationWorkers.add(projectId)
      }

      if (!shouldLaunchWorker) return@launch

      val job =
        scope.launch {
          try {
            drainTranslationQueue(projectId)
          } catch (_: CancellationException) {
            // Handled via pause/cancel
          } finally {
            synchronized(translationQueueLock) {
              activeTranslationWorkers.remove(projectId)
            }
            activeJobs.remove(key)
            clearNotification(projectId)
          }
        }
      activeJobs[key] = job
    }
  }

  fun pauseProject(projectId: String) {
    pauseFlags[projectId] = true
    synchronized(translationQueueLock) {
      translationQueues.remove(projectId)
    }
    scope.launch {
      val trDao = database.translationDao()
      val tracks = trDao.getTracks(projectId)
      val now = System.currentTimeMillis()
      tracks
        .filter {
          it.status == TrackStatus.TRANSLATING.wireName || it.status == TrackStatus.QUEUED.wireName
        }
        .forEach { track ->
          trDao.upsertTrack(track.copy(status = TrackStatus.PAUSED.wireName, updatedAtMs = now))
        }
      database.projectDao().updateState(projectId, TaskState.PAUSED.wireName)
    }
  }

  suspend fun cancelAndCleanupProject(projectId: String) {
    pauseFlags[projectId] = true
    synchronized(translationQueueLock) {
      translationQueues.remove(projectId)
      activeTranslationWorkers.remove(projectId)
    }
    val wasTranscribing = activeJobs[projectId]?.isActive == true
    activeJobs[projectId]?.cancel()
    activeJobs["tr_$projectId"]?.cancel()
    activeJobs.remove(projectId)
    activeJobs.remove("tr_$projectId")
    clearNotification(projectId)

    val project = database.projectDao().getProject(projectId)
    if (project != null && !project.originalSrtUri.isNullOrBlank() && !wasTranscribing) {
      // Preserve the completed original SRT and finished translations; clear only unfinished tracks.
      val trDao = database.translationDao()
      trDao.getTracks(projectId)
        .filter { it.status != TrackStatus.COMPLETED.wireName }
        .forEach { track ->
          trDao.deleteBatchesForTrack(track.id)
          trDao.deleteTrack(track.id)
        }
      database.projectDao().updateState(projectId, TaskState.COMPLETED.wireName)
    } else {
      storage.clearProjectTempFiles(projectId)
      database.projectDao().updateState(projectId, TaskState.CANCELLED.wireName)
    }
  }

  private suspend fun enqueueTrackRowsIfNeeded(projectId: String, codes: List<String>) {
    val trDao = database.translationDao()
    val cueDao = database.subtitleCueDao()
    val originalCues =
      cueDao.getCues(projectId, "original").map {
        SubtitleCue(it.cueId, it.sequenceNumber, it.startTimeMs, it.endTimeMs, it.text, it.sourceChunkId)
      }
    val plannedCount = if (originalCues.isNotEmpty()) batchPlanner.createBatches(originalCues).size else 0
    val now = System.currentTimeMillis()
    for (code in codes) {
      val lang = SupportedLanguages.findByCodeOrName(code) ?: continue
      val trackId = "${projectId}_tr_${lang.code}"
      val existing = trDao.getTrack(projectId, lang.code)
      if (existing == null) {
        trDao.upsertTrack(
          TranslationTrackEntity(
            id = trackId,
            projectId = projectId,
            languageCode = lang.code,
            languageName = lang.englishName,
            status = TrackStatus.QUEUED.wireName,
            totalBatches = plannedCount,
            completedBatches = 0,
            updatedAtMs = now,
          )
        )
      } else if (existing.status != TrackStatus.TRANSLATING.wireName) {
        trDao.upsertTrack(
          existing.copy(
            status = TrackStatus.QUEUED.wireName,
            errorMessage = null,
            updatedAtMs = now,
          )
        )
      }
    }
  }

  private suspend fun drainTranslationQueue(projectId: String) {
    while (true) {
      val nextCode =
        synchronized(translationQueueLock) {
          val queue = translationQueues[projectId]
          if (queue == null || queue.isEmpty()) {
            translationQueues.remove(projectId)
            activeTranslationWorkers.remove(projectId)
            null
          } else {
            queue.removeFirst()
          }
        } ?: break

      if (pauseFlags[projectId] == true) {
        synchronized(translationQueueLock) {
          translationQueues.remove(projectId)
          activeTranslationWorkers.remove(projectId)
        }
        break
      }

      runTranslationPipeline(projectId, listOf(nextCode))

      if (pauseFlags[projectId] == true) {
        synchronized(translationQueueLock) {
          translationQueues.remove(projectId)
          activeTranslationWorkers.remove(projectId)
        }
        break
      }
    }

    if (pauseFlags[projectId] != true) {
      val project = database.projectDao().getProject(projectId)
      if (project != null && !project.originalSrtUri.isNullOrBlank()) {
        val currentState = TaskState.fromWire(project.taskState)
        if (currentState != TaskState.PAUSED && currentState != TaskState.CANCELLED) {
          database.projectDao().updateState(projectId, TaskState.COMPLETED.wireName)
        }
      }
    }
  }

  private suspend fun runTranscriptionPipeline(projectId: String) {
    val projectDao = database.projectDao()
    val chunkDao = database.audioChunkDao()
    val cueDao = database.subtitleCueDao()

    val project = projectDao.getProject(projectId) ?: return
    val prefs = preferences.snapshot.first()
    val apiKey = apiKeyVault.readKey()
    val transcriptionModel = project.transcriptionModelId ?: prefs.transcriptionModelId

    if (apiKey.isNullOrBlank() || transcriptionModel.isNullOrBlank()) {
      projectDao.updateState(
        projectId,
        TaskState.RETRYABLE_FAILURE.wireName,
        "Configure Gemini API key and transcription model first.",
      )
      return
    }

    var chunks = chunkDao.getChunks(projectId)
    val needsExtraction = chunks.isEmpty() || chunks.any {
      it.status != ChunkStatus.COMPLETED.wireName && !File(it.tempFilePath).exists()
    }

    if (needsExtraction) {
      projectDao.updateState(projectId, TaskState.EXTRACTING.wireName)
      updateProgressNotification(projectId, project.name, context.getString(R.string.state_extracting), 0, 100)

      val tempDir = storage.getProjectTempDir(projectId)
      val extractionOutcome =
        try {
          extractor.extractIntoChunks(
            videoUri = Uri.parse(project.sourceVideoUri),
            outputDir = tempDir,
            onProgress = { progress ->
              _extractionProgress.value = _extractionProgress.value + (projectId to progress)
              updateProgressNotification(
                projectId,
                project.name,
                context.getString(R.string.state_extracting),
                (progress * 100).toInt(),
                100,
              )
            },
          )
        } catch (e: MediaExtractionException.NoAudioTrack) {
          projectDao.updateState(
            projectId,
            TaskState.RETRYABLE_FAILURE.wireName,
            context.getString(R.string.workflow_no_audio_track),
          )
          return
        } catch (e: MediaExtractionException.UnsupportedCodec) {
          projectDao.updateState(
            projectId,
            TaskState.RETRYABLE_FAILURE.wireName,
            context.getString(R.string.workflow_unsupported_codec),
          )
          return
        } catch (e: Exception) {
          projectDao.updateState(
            projectId,
            TaskState.RETRYABLE_FAILURE.wireName,
            e.message ?: "Local audio extraction failed",
          )
          return
        }

      projectDao.updateState(projectId, TaskState.CHUNKING.wireName)
      val now = System.currentTimeMillis()
      val newChunks =
        extractionOutcome.chunks.map { extracted ->
          AudioChunkEntity(
            id = "${projectId}_chunk_${extracted.chunkIndex}",
            projectId = projectId,
            chunkIndex = extracted.chunkIndex,
            startOffsetMs = extracted.startOffsetMs,
            endOffsetMs = extracted.endOffsetMs,
            overlapBeforeMs = extracted.overlapBeforeMs,
            overlapAfterMs = extracted.overlapAfterMs,
            tempFilePath = extracted.file.absolutePath,
            mimeType = extracted.mimeType,
            byteSize = extracted.byteSize,
            status = ChunkStatus.WAITING.wireName,
            updatedAtMs = now,
          )
        }
      chunkDao.deleteForProject(projectId)
      chunkDao.upsertAll(newChunks)
      projectDao.update(
        project.copy(
          durationMs = extractionOutcome.totalDurationMs,
          totalChunks = newChunks.size,
          completedChunks = 0,
          transcriptionModelId = transcriptionModel,
          translationModelId = prefs.translationModelId,
          taskState = TaskState.TRANSCRIBING.wireName,
          lastErrorMessage = null,
          updatedAtMs = now,
        )
      )
      chunks = newChunks
    } else {
      projectDao.updateState(projectId, TaskState.TRANSCRIBING.wireName)
    }

    val total = chunks.size
    var completedCount = chunks.count { it.status == ChunkStatus.COMPLETED.wireName }
    projectDao.updateChunkProgress(projectId, completedCount, total)

    for (chunk in chunks.sortedBy { it.chunkIndex }) {
      if (pauseFlags[projectId] == true) {
        chunkDao.upsert(chunk.copy(status = ChunkStatus.PAUSED.wireName, updatedAtMs = System.currentTimeMillis()))
        projectDao.updateState(projectId, TaskState.PAUSED.wireName)
        return
      }
      if (chunk.status == ChunkStatus.COMPLETED.wireName && !chunk.rawTranscriptJson.isNullOrBlank()) {
        continue
      }

      val audioFile = File(chunk.tempFilePath)
      if (!audioFile.exists()) {
        chunkDao.upsert(
          chunk.copy(
            status = ChunkStatus.FAILED.wireName,
            errorMessage = "Temporary audio chunk missing",
            updatedAtMs = System.currentTimeMillis(),
          )
        )
        projectDao.updateState(
          projectId,
          TaskState.RETRYABLE_FAILURE.wireName,
          "Temporary audio chunk missing. Tap Retry to re-extract locally.",
        )
        return
      }

      updateProgressNotification(
        projectId,
        project.name,
        context.getString(R.string.home_chunk_progress, completedCount, total),
        completedCount,
        total,
      )

      var attempt = 0
      var succeeded = false
      var lastErr: Throwable? = null
      while (attempt < 3 && !succeeded) {
        if (pauseFlags[projectId] == true) {
          chunkDao.upsert(chunk.copy(status = ChunkStatus.PAUSED.wireName, updatedAtMs = System.currentTimeMillis()))
          projectDao.updateState(projectId, TaskState.PAUSED.wireName)
          return
        }
        attempt++
        chunkDao.upsert(
          chunk.copy(
            status = if (attempt == 1) ChunkStatus.UPLOADING.wireName else ChunkStatus.RETRYING.wireName,
            retryCount = chunk.retryCount + (if (attempt > 1) 1 else 0),
            updatedAtMs = System.currentTimeMillis(),
          )
        )

        val respResult =
          aiProvider.transcribeAudioChunk(
            apiKey = apiKey,
            request =
              TranscriptionRequest(
                modelId = transcriptionModel,
                audioFile = audioFile,
                mimeType = chunk.mimeType,
                chunkDurationMs = (chunk.endOffsetMs - chunk.startOffsetMs).coerceAtLeast(1_000L),
              ),
          )

        respResult.fold(
          onSuccess = { resp ->
            chunkDao.upsert(
              chunk.copy(
                status = ChunkStatus.COMPLETED.wireName,
                rawTranscriptJson = resp.rawJson,
                detectedLanguage = resp.detectedLanguage,
                providerRequestId = resp.requestId,
                errorMessage = null,
                updatedAtMs = System.currentTimeMillis(),
              )
            )
            completedCount++
            projectDao.updateChunkProgress(projectId, completedCount, total)
            succeeded = true
          },
          onFailure = { err ->
            lastErr = err
            val retryable = (err as? ProviderError)?.isRetryable ?: true
            if (!retryable || attempt >= 3) {
              break
            }
            delay(1_500L * attempt)
          },
        )
      }

      if (!succeeded) {
        val message = lastErr?.message ?: "Transcription request failed"
        chunkDao.upsert(
          chunk.copy(
            status = ChunkStatus.FAILED.wireName,
            errorMessage = message,
            updatedAtMs = System.currentTimeMillis(),
          )
        )
        projectDao.updateState(projectId, TaskState.RETRYABLE_FAILURE.wireName, message)
        return
      }
    }

    // All chunks completed -> merge, validate, save original SRT, read back & validate, THEN delete temp audio.
    projectDao.updateState(projectId, TaskState.MERGING.wireName)
    val finishedChunks = chunkDao.getChunks(projectId).sortedBy { it.chunkIndex }
    val transcriptResults =
      finishedChunks.map { ch ->
        ChunkTranscriptResult(
          chunkId = ch.id,
          chunkIndex = ch.chunkIndex,
          startOffsetMs = ch.startOffsetMs,
          endOffsetMs = ch.endOffsetMs,
          overlapBeforeMs = ch.overlapBeforeMs,
          detectedLanguage = ch.detectedLanguage,
          segments = decodeSegmentsFromRawJson(ch.rawTranscriptJson.orEmpty()),
        )
      }
    val merged = merger.merge(transcriptResults)

    projectDao.updateState(projectId, TaskState.VALIDATING.wireName)
    if (merged.cues.isEmpty()) {
      projectDao.updateState(
        projectId,
        TaskState.RETRYABLE_FAILURE.wireName,
        "No speech cues were returned from the audio.",
      )
      return
    }
    when (val validCheck = SrtCodec.validateCues(merged.cues)) {
      is ValidationResult.Invalid -> {
        projectDao.updateState(
          projectId,
          TaskState.RETRYABLE_FAILURE.wireName,
          validCheck.reasons.firstOrNull() ?: "Merged subtitle validation failed",
        )
        return
      }
      is ValidationResult.Valid -> Unit
    }

    projectDao.updateState(projectId, TaskState.SAVING_ORIGINAL_SRT.wireName)
    val srtContent = SrtCodec.serialize(merged.cues)
    val savedRef =
      storage.saveOriginalSrt(
        treeUriString = prefs.workspaceTreeUri,
        projectFolderName = project.folderName,
        srtContent = srtContent,
      )

    // Mandatory read-back verification before marking success or deleting temp audio!
    val readBack = storage.readTextFromUri(savedRef.uriString)
    when (val rtCheck = SrtCodec.validateRoundTrip(merged.cues, readBack)) {
      is ValidationResult.Invalid -> {
        projectDao.updateState(
          projectId,
          TaskState.RETRYABLE_FAILURE.wireName,
          "Saved SRT verification failed: ${rtCheck.reasons.firstOrNull()}",
        )
        return
      }
      is ValidationResult.Valid -> Unit
    }

    val detectedOption = SupportedLanguages.findByCodeOrName(merged.detectedLanguage)
    val cueEntities =
      merged.cues.map { cue ->
        SubtitleCueEntity(
          id = "${projectId}_orig_${cue.cueId}",
          projectId = projectId,
          trackLanguageCode = "original",
          cueId = cue.cueId,
          sequenceNumber = cue.sequenceNumber,
          startTimeMs = cue.startTimeMs,
          endTimeMs = cue.endTimeMs,
          text = cue.text,
          sourceChunkId = cue.sourceChunkId,
        )
      }
    cueDao.replaceTrackCues(projectId, "original", cueEntities)

    val latestProject = projectDao.getProject(projectId) ?: project
    val updatedProject =
      latestProject.copy(
        detectedLanguage = detectedOption?.englishName ?: merged.detectedLanguage,
        detectedLanguageCode = detectedOption?.code ?: merged.detectedLanguage?.lowercase(),
        originalSrtUri = savedRef.uriString,
        originalSrtFileName = savedRef.fileName,
        cueCount = merged.cues.size,
        taskState = TaskState.AWAITING_TRANSLATION_CHOICE.wireName,
        lastErrorMessage = null,
        updatedAtMs = System.currentTimeMillis(),
      )
    projectDao.update(updatedProject)

    storage.saveProjectManifest(
      treeUriString = prefs.workspaceTreeUri,
      projectFolderName = updatedProject.folderName,
      manifest =
        JSONObject().apply {
          put("projectId", updatedProject.id)
          put("name", updatedProject.name)
          put("sourceFileName", updatedProject.sourceFileName)
          put("durationMs", updatedProject.durationMs)
          put("detectedLanguage", updatedProject.detectedLanguage ?: "")
          put("originalSrtFileName", updatedProject.originalSrtFileName ?: "")
          put("cueCount", updatedProject.cueCount)
          put("transcriptionModelId", updatedProject.transcriptionModelId ?: "")
          put("updatedAtMs", updatedProject.updatedAtMs)
        },
    )

    // Safe cleanup gate: temp audio is removed ONLY after validated SRT write + read-back!
    storage.clearProjectTempFiles(projectId)
    _extractionProgress.value = _extractionProgress.value - projectId
  }

  private suspend fun runTranslationPipeline(projectId: String, targetLanguageCodes: List<String>) {
    val projectDao = database.projectDao()
    val cueDao = database.subtitleCueDao()
    val trDao = database.translationDao()

    val project = projectDao.getProject(projectId) ?: return
    val prefs = preferences.snapshot.first()
    val apiKey = apiKeyVault.readKey()
    val modelId = project.translationModelId ?: prefs.translationModelId
    if (apiKey.isNullOrBlank() || modelId.isNullOrBlank()) {
      projectDao.updateState(
        projectId,
        TaskState.RETRYABLE_FAILURE.wireName,
        "Configure Gemini API key and translation model first.",
      )
      return
    }

    val originalCues =
      cueDao.getCues(projectId, "original").map {
        SubtitleCue(it.cueId, it.sequenceNumber, it.startTimeMs, it.endTimeMs, it.text, it.sourceChunkId)
      }
    if (originalCues.isEmpty()) return

    val plannedBatches = batchPlanner.createBatches(originalCues)
    projectDao.updateState(projectId, TaskState.TRANSLATING.wireName)

    for (code in targetLanguageCodes) {
      val lang = SupportedLanguages.findByCodeOrName(code) ?: continue
      val trackId = "${projectId}_tr_${lang.code}"
      var track = trDao.getTrack(projectId, lang.code)
      if (track == null) {
        track =
          TranslationTrackEntity(
            id = trackId,
            projectId = projectId,
            languageCode = lang.code,
            languageName = lang.englishName,
            status = TrackStatus.TRANSLATING.wireName,
            totalBatches = plannedBatches.size,
            completedBatches = 0,
            updatedAtMs = System.currentTimeMillis(),
          )
        trDao.upsertTrack(track)
      } else {
        track =
          track.copy(
            status = TrackStatus.TRANSLATING.wireName,
            totalBatches = plannedBatches.size,
            errorMessage = null,
            updatedAtMs = System.currentTimeMillis(),
          )
        trDao.upsertTrack(track)
      }

      var existingBatches = trDao.getBatchesForTrack(trackId).sortedBy { it.batchIndex }
      if (existingBatches.isEmpty()) {
        val batchEntities =
          plannedBatches.map { plan ->
            TranslationBatchEntity(
              id = "${trackId}_b_${plan.batchIndex}",
              trackId = trackId,
              projectId = projectId,
              batchIndex = plan.batchIndex,
              cueIdsJson = JSONArray(plan.items.map { it.cueId }).toString(),
              status = ChunkStatus.WAITING.wireName,
              updatedAtMs = System.currentTimeMillis(),
            )
          }
        trDao.upsertBatches(batchEntities)
        existingBatches = batchEntities
      }
      val translatedMap = mutableMapOf<String, String>()
      var completedBatches = 0
      var trackFailed = false
      var trackError: String? = null

      for (batch in existingBatches) {
        if (pauseFlags[projectId] == true) {
          trDao.upsertTrack(track.copy(status = TrackStatus.PAUSED.wireName, updatedAtMs = System.currentTimeMillis()))
          projectDao.updateState(projectId, TaskState.PAUSED.wireName)
          return
        }

        if (batch.status == ChunkStatus.COMPLETED.wireName && !batch.translatedJson.isNullOrBlank()) {
          decodeTranslationMap(batch.translatedJson).forEach { (k, v) -> translatedMap[k] = v }
          completedBatches++
          continue
        }

        val plan = plannedBatches.firstOrNull { it.batchIndex == batch.batchIndex } ?: continue
        updateProgressNotification(
          projectId,
          "${project.name} → ${lang.englishName}",
          context.getString(R.string.home_batch_progress, completedBatches, existingBatches.size),
          completedBatches,
          existingBatches.size,
        )

        var attempt = 0
        var batchOk = false
        var lastErr: Throwable? = null
        while (attempt < 3 && !batchOk) {
          if (pauseFlags[projectId] == true) {
            trDao.upsertTrack(track.copy(status = TrackStatus.PAUSED.wireName, updatedAtMs = System.currentTimeMillis()))
            projectDao.updateState(projectId, TaskState.PAUSED.wireName)
            return
          }
          attempt++
          trDao.upsertBatch(
            batch.copy(
              status = if (attempt == 1) ChunkStatus.PROCESSING.wireName else ChunkStatus.RETRYING.wireName,
              retryCount = batch.retryCount + (if (attempt > 1) 1 else 0),
              updatedAtMs = System.currentTimeMillis(),
            )
          )

          val respResult =
            aiProvider.translateSubtitleBatch(
              apiKey = apiKey,
              request =
                TranslationBatchRequest(
                  modelId = modelId,
                  sourceLanguageHint = project.detectedLanguage,
                  targetLanguageName = lang.englishName,
                  targetLanguageCode = lang.code,
                  items = plan.items,
                ),
            )

          respResult.fold(
            onSuccess = { resp ->
              val mapped =
                batchPlanner.validateAndMapBatch(
                  expectedIds = plan.items.map { it.cueId },
                  returned = resp.items,
                )
              mapped.fold(
                onSuccess = { validMap ->
                  translatedMap.putAll(validMap)
                  val mapJson = JSONObject(validMap as Map<*, *>).toString()
                  trDao.upsertBatch(
                    batch.copy(
                      status = ChunkStatus.COMPLETED.wireName,
                      translatedJson = mapJson,
                      errorMessage = null,
                      updatedAtMs = System.currentTimeMillis(),
                    )
                  )
                  completedBatches++
                  trDao.upsertTrack(
                    track.copy(
                      completedBatches = completedBatches,
                      totalBatches = existingBatches.size,
                      updatedAtMs = System.currentTimeMillis(),
                    )
                  )
                  batchOk = true
                },
                onFailure = { valErr ->
                  lastErr = valErr
                  if (attempt < 3) delay(1_200L * attempt)
                },
              )
            },
            onFailure = { err ->
              lastErr = err
              val retryable = (err as? ProviderError)?.isRetryable ?: true
              if (!retryable || attempt >= 3) break
              delay(1_500L * attempt)
            },
          )
        }

        if (!batchOk) {
          trackFailed = true
          trackError = lastErr?.message ?: "Batch translation failed"
          trDao.upsertBatch(
            batch.copy(
              status = ChunkStatus.FAILED.wireName,
              errorMessage = trackError,
              updatedAtMs = System.currentTimeMillis(),
            )
          )
          break
        }
      }

      if (trackFailed) {
        // Isolate failure to this language; do NOT damage original SRT or other completed languages!
        trDao.upsertTrack(
          track.copy(
            status = TrackStatus.FAILED.wireName,
            errorMessage = trackError,
            completedBatches = completedBatches,
            updatedAtMs = System.currentTimeMillis(),
          )
        )
        continue
      }

      // Apply validated translations strictly preserving cue IDs, order, and exact timestamps
      val appliedResult = batchPlanner.applyTranslationsPreservingTiming(originalCues, translatedMap)
      appliedResult.fold(
        onSuccess = { translatedCues ->
          projectDao.updateState(projectId, TaskState.SAVING_TRANSLATION.wireName)
          val srt = SrtCodec.serialize(translatedCues)
          val savedRef =
            storage.saveTranslationSrt(
              treeUriString = prefs.workspaceTreeUri,
              projectFolderName = project.folderName,
              languageEnglishName = lang.englishName,
              srtContent = srt,
            )
          val readBack = storage.readTextFromUri(savedRef.uriString)
          when (val rt = SrtCodec.validateRoundTrip(translatedCues, readBack)) {
            is ValidationResult.Invalid -> {
              trDao.upsertTrack(
                track.copy(
                  status = TrackStatus.FAILED.wireName,
                  errorMessage = rt.reasons.firstOrNull(),
                  updatedAtMs = System.currentTimeMillis(),
                )
              )
            }
            is ValidationResult.Valid -> {
              val entities =
                translatedCues.map { cue ->
                  SubtitleCueEntity(
                    id = "${projectId}_${lang.code}_${cue.cueId}",
                    projectId = projectId,
                    trackLanguageCode = lang.code,
                    cueId = cue.cueId,
                    sequenceNumber = cue.sequenceNumber,
                    startTimeMs = cue.startTimeMs,
                    endTimeMs = cue.endTimeMs,
                    text = cue.text,
                    sourceChunkId = cue.sourceChunkId,
                  )
                }
              cueDao.replaceTrackCues(projectId, lang.code, entities)
              trDao.upsertTrack(
                track.copy(
                  status = TrackStatus.COMPLETED.wireName,
                  outputSrtUri = savedRef.uriString,
                  outputFileName = savedRef.fileName,
                  completedBatches = existingBatches.size,
                  totalBatches = existingBatches.size,
                  errorMessage = null,
                  updatedAtMs = System.currentTimeMillis(),
                )
              )
            }
          }
        },
        onFailure = { err ->
          trDao.upsertTrack(
            track.copy(
              status = TrackStatus.FAILED.wireName,
              errorMessage = err.message,
              updatedAtMs = System.currentTimeMillis(),
            )
          )
        },
      )
    }
  }

  private fun decodeSegmentsFromRawJson(rawJson: String): List<RawTranscriptSegment> {
    if (rawJson.isBlank()) return emptyList()
    return try {
      val obj = JSONObject(rawJson)
      val arr = obj.optJSONArray("segments") ?: return emptyList()
      val list = mutableListOf<RawTranscriptSegment>()
      for (i in 0 until arr.length()) {
        val seg = arr.optJSONObject(i) ?: continue
        val start = com.hesamiq.srtmaker.core.engine.SubtitleTime.parseFlexibleTimestamp(seg.optString("start_time")) ?: continue
        val end = com.hesamiq.srtmaker.core.engine.SubtitleTime.parseFlexibleTimestamp(seg.optString("end_time")) ?: (start + 2_000L)
        val text = seg.optString("text").trim()
        if (text.isNotEmpty()) list.add(RawTranscriptSegment(start, end.coerceAtLeast(start + 100L), text))
      }
      list
    } catch (_: Exception) {
      emptyList()
    }
  }

  private fun decodeTranslationMap(rawJson: String): Map<String, String> {
    return try {
      val obj = JSONObject(rawJson)
      val map = mutableMapOf<String, String>()
      val keys = obj.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        map[k] = obj.optString(k)
      }
      map
    } catch (_: Exception) {
      emptyMap()
    }
  }

  private fun ensureNotificationChannel() {
    val channel =
      NotificationChannel(
        CHANNEL_ID,
        context.getString(R.string.notification_channel_name),
        NotificationManager.IMPORTANCE_LOW,
      ).apply {
        description = context.getString(R.string.notification_channel_desc)
      }
    notificationManager.createNotificationChannel(channel)
  }

  private fun updateProgressNotification(
    projectId: String,
    title: String,
    text: String,
    progress: Int,
    max: Int,
  ) {
    try {
      val notif =
        NotificationCompat.Builder(context, CHANNEL_ID)
          .setSmallIcon(android.R.drawable.stat_sys_upload)
          .setContentTitle(title)
          .setContentText(text)
          .setOngoing(true)
          .setOnlyAlertOnce(true)
          .setProgress(max.coerceAtLeast(1), progress.coerceIn(0, max.coerceAtLeast(1)), max <= 0)
          .build()
      notificationManager.notify(projectId.hashCode(), notif)
    } catch (_: SecurityException) {
      // User declined POST_NOTIFICATIONS; in-app UI continues unaffected.
    }
  }

  private fun clearNotification(projectId: String) {
    try {
      notificationManager.cancel(projectId.hashCode())
    } catch (_: Exception) {}
  }

  companion object {
    const val CHANNEL_ID = "srt_maker_processing"

    fun createProjectId(): String = UUID.randomUUID().toString()
  }
}
