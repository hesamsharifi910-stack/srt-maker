package com.hesamiq.srtmaker.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.hesamiq.srtmaker.SrtMakerApp
import com.hesamiq.srtmaker.core.engine.SrtCodec
import com.hesamiq.srtmaker.core.engine.SubtitleTime
import com.hesamiq.srtmaker.core.model.SubtitleCue
import com.hesamiq.srtmaker.core.model.SupportedLanguages
import com.hesamiq.srtmaker.core.model.TaskState
import com.hesamiq.srtmaker.core.model.ValidationResult
import com.hesamiq.srtmaker.data.ai.DiscoveredModel
import com.hesamiq.srtmaker.data.ai.GeminiRestProvider
import com.hesamiq.srtmaker.data.ai.ProviderError
import com.hesamiq.srtmaker.data.local.AudioChunkEntity
import com.hesamiq.srtmaker.data.local.ProjectEntity
import com.hesamiq.srtmaker.data.local.SubtitleCueEntity
import com.hesamiq.srtmaker.data.local.TranslationBatchEntity
import com.hesamiq.srtmaker.data.local.TranslationTrackEntity
import com.hesamiq.srtmaker.data.preferences.AppPrefsSnapshot
import com.hesamiq.srtmaker.pipeline.SubtitlePipelineOrchestrator
import com.hesamiq.srtmaker.ui.components.ApiConfigStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ApiPanelUiState(
  val keyInput: String = "",
  val hasSavedKey: Boolean = false,
  val isFindingModels: Boolean = false,
  val isSaving: Boolean = false,
  val discoveredModels: List<DiscoveredModel> = emptyList(),
  val selectedTranscriptionModelId: String = "",
  val selectedTranslationModelId: String = "",
  val modelsRevealed: Boolean = false,
  val errorMessage: String? = null,
  val successMessage: String? = null,
  val keyChangedSinceVerification: Boolean = false,
  val lastDiscoveredKeyFingerprint: String? = null,
)

class MainViewModel(
  application: Application,
  private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {
  private val app = application as SrtMakerApp
  private val db = app.database
  private val prefs = app.preferences
  private val vault = app.apiKeyVault
  private val storage = app.storageManager
  private val provider = app.aiProvider
  private val orchestrator = app.orchestrator

  val appPrefs: StateFlow<AppPrefsSnapshot> =
    prefs.snapshot.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = AppPrefsSnapshot(),
    )

  val allProjects: StateFlow<List<ProjectEntity>> =
    db.projectDao().observeAllProjects().stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = emptyList(),
    )

  val allTracks: StateFlow<List<TranslationTrackEntity>> =
    db.translationDao().observeAllTracks().stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = emptyList(),
    )

  val extractionProgress: StateFlow<Map<String, Float>> = orchestrator.extractionProgress

  private val _apiPanel = MutableStateFlow(ApiPanelUiState())
  val apiPanel: StateFlow<ApiPanelUiState> = _apiPanel.asStateFlow()

  private val _apiStatus = MutableStateFlow(ApiConfigStatus.UNCONFIGURED_OR_FAILED)
  val apiStatus: StateFlow<ApiConfigStatus> = _apiStatus.asStateFlow()

  private val _folderAccessible = MutableStateFlow(true)
  val folderAccessible: StateFlow<Boolean> = _folderAccessible.asStateFlow()

  private val _snackbarEvents = MutableSharedFlow<String>()
  val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

  val navScreenType: StateFlow<String> =
    savedStateHandle.getStateFlow(KEY_NAV_SCREEN, SCREEN_HOME)
  val navProjectId: StateFlow<String?> =
    savedStateHandle.getStateFlow(KEY_NAV_PROJECT_ID, null)
  val activeTrackCode: StateFlow<String> =
    savedStateHandle.getStateFlow(KEY_ACTIVE_TRACK, "original")
  val showInfoSheet: StateFlow<Boolean> =
    savedStateHandle.getStateFlow(KEY_SHOW_INFO_SHEET, false)
  val showApiSheet: StateFlow<Boolean> =
    savedStateHandle.getStateFlow(KEY_SHOW_API_SHEET, false)
  val pendingExportProjectId: StateFlow<String?> =
    savedStateHandle.getStateFlow(KEY_EXPORT_PROJECT_ID, null)
  val pendingExportTrackCode: StateFlow<String?> =
    savedStateHandle.getStateFlow(KEY_EXPORT_TRACK_CODE, null)

  fun navigateHome() {
    savedStateHandle[KEY_NAV_SCREEN] = SCREEN_HOME
    savedStateHandle[KEY_NAV_PROJECT_ID] = null
  }

  fun navigateWorkflow(projectId: String) {
    savedStateHandle[KEY_NAV_SCREEN] = SCREEN_WORKFLOW
    savedStateHandle[KEY_NAV_PROJECT_ID] = projectId
  }

  fun navigateSelectTranslation(projectId: String) {
    savedStateHandle[KEY_NAV_SCREEN] = SCREEN_SELECT_TRANSLATION
    savedStateHandle[KEY_NAV_PROJECT_ID] = projectId
  }

  fun navigateTranslationProgress(projectId: String) {
    savedStateHandle[KEY_NAV_SCREEN] = SCREEN_TRANSLATION_PROGRESS
    savedStateHandle[KEY_NAV_PROJECT_ID] = projectId
  }

  fun navigateProjectDetails(projectId: String, trackCode: String = "original") {
    savedStateHandle[KEY_ACTIVE_TRACK] = trackCode
    savedStateHandle[KEY_NAV_SCREEN] = SCREEN_PROJECT_DETAILS
    savedStateHandle[KEY_NAV_PROJECT_ID] = projectId
  }

  fun setActiveTrackCode(trackCode: String) {
    savedStateHandle[KEY_ACTIVE_TRACK] = trackCode
  }

  fun setInfoSheetVisible(visible: Boolean) {
    savedStateHandle[KEY_SHOW_INFO_SHEET] = visible
  }

  fun setApiSheetVisible(visible: Boolean) {
    savedStateHandle[KEY_SHOW_API_SHEET] = visible
  }

  fun setPendingExport(projectId: String?, trackCode: String?) {
    savedStateHandle[KEY_EXPORT_PROJECT_ID] = projectId
    savedStateHandle[KEY_EXPORT_TRACK_CODE] = trackCode
  }

  init {
    viewModelScope.launch {
      prefs.snapshot.collect { snap ->
        val hasKey = vault.hasStoredKey()
        val storedKey = vault.readKey()
        val status = computeApiStatus(hasKey, storedKey, snap)
        _apiStatus.value = status
        _folderAccessible.value =
          snap.workspaceTreeUri.isNullOrBlank() || storage.isTreeUriAccessible(snap.workspaceTreeUri)
      }
    }
  }

  private fun computeApiStatus(
    hasKey: Boolean,
    storedKey: String?,
    snap: AppPrefsSnapshot,
  ): ApiConfigStatus {
    if (!hasKey || storedKey.isNullOrBlank()) return ApiConfigStatus.UNCONFIGURED_OR_FAILED
    val hashMatches = vault.computeKeyFingerprint(storedKey) == snap.verifiedKeyHash
    val modelsComplete =
      !snap.transcriptionModelId.isNullOrBlank() && !snap.translationModelId.isNullOrBlank()
    return when {
      snap.apiKeyVerified && hashMatches && modelsComplete -> ApiConfigStatus.READY
      !modelsComplete -> ApiConfigStatus.NEEDS_MODELS
      else -> ApiConfigStatus.UNCONFIGURED_OR_FAILED
    }
  }

  fun prepareApiPanelForOpen() {
    viewModelScope.launch {
      val snap = prefs.snapshot.first()
      val storedKey = vault.readKey().orEmpty()
      val existingModels =
        if (!snap.transcriptionModelId.isNullOrBlank() || !snap.translationModelId.isNullOrBlank()) {
          buildList {
            snap.transcriptionModelId?.let { id ->
              add(
                DiscoveredModel(
                  modelId = id,
                  displayName = snap.transcriptionModelLabel ?: id,
                  description = "",
                  inputTokenLimit = 0,
                  outputTokenLimit = 0,
                  supportsGenerateContent = true,
                )
              )
            }
            snap.translationModelId?.let { id ->
              if (none { it.modelId == id }) {
                add(
                  DiscoveredModel(
                    modelId = id,
                    displayName = snap.translationModelLabel ?: id,
                    description = "",
                    inputTokenLimit = 0,
                    outputTokenLimit = 0,
                    supportsGenerateContent = true,
                  )
                )
              }
            }
          }
        } else emptyList()

      _apiPanel.value =
        ApiPanelUiState(
          keyInput = storedKey,
          hasSavedKey = storedKey.isNotBlank(),
          discoveredModels = existingModels,
          selectedTranscriptionModelId = snap.transcriptionModelId.orEmpty(),
          selectedTranslationModelId = snap.translationModelId.orEmpty(),
          modelsRevealed = existingModels.isNotEmpty(),
          lastDiscoveredKeyFingerprint = if (snap.apiKeyVerified) snap.verifiedKeyHash else null,
        )
    }
  }

  fun onApiKeyChanged(newKey: String) {
    val sanitizedNew = GeminiRestProvider.sanitizeApiKey(newKey)
    _apiPanel.update { current ->
      val changed = sanitizedNew != GeminiRestProvider.sanitizeApiKey(current.keyInput)
      current.copy(
        keyInput = newKey,
        errorMessage = null,
        successMessage = null,
        keyChangedSinceVerification = if (changed) true else current.keyChangedSinceVerification,
        modelsRevealed = if (changed && sanitizedNew.isEmpty()) false else current.modelsRevealed,
        discoveredModels = if (changed) emptyList() else current.discoveredModels,
        selectedTranscriptionModelId = if (changed) "" else current.selectedTranscriptionModelId,
        selectedTranslationModelId = if (changed) "" else current.selectedTranslationModelId,
        lastDiscoveredKeyFingerprint = if (changed) null else current.lastDiscoveredKeyFingerprint,
      )
    }
  }

  fun findModels() {
    val key = GeminiRestProvider.sanitizeApiKey(_apiPanel.value.keyInput)
    if (key.isEmpty()) {
      _apiPanel.update { it.copy(errorMessage = "Please enter a valid Gemini API key.") }
      return
    }
    viewModelScope.launch {
      _apiPanel.update {
        it.copy(
          keyInput = key,
          isFindingModels = true,
          errorMessage = null,
          successMessage = null,
        )
      }
      val result = provider.listAvailableModels(key)
      result.fold(
        onSuccess = { models ->
          if (models.isEmpty()) {
            _apiPanel.update {
              it.copy(
                isFindingModels = false,
                modelsRevealed = false,
                lastDiscoveredKeyFingerprint = null,
                errorMessage = "No compatible generateContent models were returned for this key.",
              )
            }
          } else {
            val preferredDefault =
              models.firstOrNull { it.modelId.contains("2.5-flash") }?.modelId
                ?: models.firstOrNull { it.modelId.contains("flash") }?.modelId
                ?: models.first().modelId
            val fingerprint = vault.computeKeyFingerprint(key)
            _apiPanel.update { current ->
              val txId =
                current.selectedTranscriptionModelId.takeIf { id -> models.any { it.modelId == id } }
                  ?: preferredDefault
              val trId =
                current.selectedTranslationModelId.takeIf { id -> models.any { it.modelId == id } }
                  ?: preferredDefault
              current.copy(
                isFindingModels = false,
                discoveredModels = models,
                modelsRevealed = true,
                selectedTranscriptionModelId = txId,
                selectedTranslationModelId = trId,
                keyChangedSinceVerification = false,
                lastDiscoveredKeyFingerprint = fingerprint,
                errorMessage = null,
              )
            }
          }
        },
        onFailure = { err ->
          val detail = err.message?.takeIf { it.isNotBlank() }?.let { GeminiRestProvider.scrubSecret(it, key) }
          val msg =
            when (err) {
              is ProviderError.InvalidApiKey ->
                detail ?: "API key was rejected or lacks permission."
              is ProviderError.RateLimited ->
                detail ?: "Rate limit reached. Wait briefly and retry."
              is ProviderError.NetworkUnavailable ->
                detail ?: "Network unavailable. Check your connection."
              else -> detail ?: "Could not fetch models."
            }
          _apiPanel.update {
            it.copy(
              isFindingModels = false,
              modelsRevealed = false,
              lastDiscoveredKeyFingerprint = null,
              errorMessage = msg,
            )
          }
        },
      )
    }
  }

  fun selectTranscriptionModel(modelId: String) {
    _apiPanel.update { it.copy(selectedTranscriptionModelId = modelId, successMessage = null, errorMessage = null) }
  }

  fun selectTranslationModel(modelId: String) {
    _apiPanel.update { it.copy(selectedTranslationModelId = modelId, successMessage = null, errorMessage = null) }
  }

  fun saveApiSettings(onSaved: () -> Unit = {}) {
    val state = _apiPanel.value
    val key = GeminiRestProvider.sanitizeApiKey(state.keyInput)
    if (key.isEmpty()) {
      _apiPanel.update { it.copy(errorMessage = "Please enter a valid Gemini API key.") }
      return
    }
    if (state.selectedTranscriptionModelId.isBlank() || state.selectedTranslationModelId.isBlank()) {
      _apiPanel.update {
        it.copy(errorMessage = "Please discover and select both transcription and translation models.")
      }
      return
    }
    viewModelScope.launch {
      _apiPanel.update { it.copy(keyInput = key, isSaving = true, errorMessage = null, successMessage = null) }
      val currentFingerprint = vault.computeKeyFingerprint(key)
      val alreadyVerifiedWithLiveDiscovery =
        !state.keyChangedSinceVerification &&
          state.lastDiscoveredKeyFingerprint == currentFingerprint &&
          state.discoveredModels.any { it.modelId == state.selectedTranscriptionModelId } &&
          state.discoveredModels.any { it.modelId == state.selectedTranslationModelId }

      val validation =
        if (alreadyVerifiedWithLiveDiscovery) {
          Result.success(Unit)
        } else {
          provider.validateModels(
            apiKey = key,
            transcriptionModelId = state.selectedTranscriptionModelId,
            translationModelId = state.selectedTranslationModelId,
          )
        }

      validation.fold(
        onSuccess = {
          try {
            withContext(Dispatchers.IO) { vault.saveKey(key) }
            val txLabel =
              state.discoveredModels.firstOrNull { it.modelId == state.selectedTranscriptionModelId }?.displayName
                ?: state.selectedTranscriptionModelId
            val trLabel =
              state.discoveredModels.firstOrNull { it.modelId == state.selectedTranslationModelId }?.displayName
                ?: state.selectedTranslationModelId
            prefs.saveModelSettings(
              transcriptionModelId = state.selectedTranscriptionModelId,
              transcriptionModelLabel = txLabel,
              translationModelId = state.selectedTranslationModelId,
              translationModelLabel = trLabel,
              verified = true,
              keyHash = currentFingerprint,
            )
            _apiPanel.update {
              it.copy(
                isSaving = false,
                hasSavedKey = true,
                keyChangedSinceVerification = false,
                lastDiscoveredKeyFingerprint = currentFingerprint,
                successMessage = "API key encrypted and settings verified.",
              )
            }
            onSaved()
          } catch (e: Exception) {
            _apiPanel.update {
              it.copy(isSaving = false, errorMessage = "Failed to save encrypted settings: ${e.message}")
            }
          }
        },
        onFailure = { err ->
          if (err is ProviderError.InvalidApiKey || err is ProviderError.ModelUnavailable) {
            prefs.invalidateApiVerification()
          }
          val msg =
            err.message?.takeIf { it.isNotBlank() }?.let { GeminiRestProvider.scrubSecret(it, key) }
              ?: "Model verification failed."
          _apiPanel.update {
            it.copy(
              isSaving = false,
              errorMessage = msg,
            )
          }
        },
      )
    }
  }

  fun clearSavedApiKey() {
    viewModelScope.launch {
      withContext(Dispatchers.IO) { vault.clearKey() }
      prefs.invalidateApiVerification()
      _apiPanel.value = ApiPanelUiState(successMessage = "Saved API key removed.")
    }
  }

  fun setLanguage(code: String) {
    viewModelScope.launch { prefs.setLanguageCode(code) }
  }

  fun setPalette(paletteId: String) {
    viewModelScope.launch { prefs.setPaletteId(paletteId) }
  }

  fun setKeepScreenOn(enabled: Boolean) {
    viewModelScope.launch { prefs.setKeepScreenOn(enabled) }
  }

  fun onWorkspaceFolderSelected(treeUri: Uri) {
    viewModelScope.launch {
      val name = withContext(Dispatchers.IO) { storage.takePersistablePermission(treeUri) }
      prefs.setWorkspaceFolder(treeUri.toString(), name)
      _folderAccessible.value = true
    }
  }

  fun skipFolderSetupForNow() {
    viewModelScope.launch { prefs.markOnboardingComplete() }
  }

  fun createProjectAndStart(videoUri: Uri, onCreated: (String) -> Unit) {
    viewModelScope.launch {
      // Attempt persistable read permission for resuming later if device allows it
      try {
        app.contentResolver.takePersistableUriPermission(
          videoUri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
      } catch (_: Exception) {
        // Photo Picker URIs remain readable for this job even if not persistable.
      }
      val meta = withContext(Dispatchers.IO) { storage.readVideoMetadata(videoUri) }
      val snap = prefs.snapshot.first()
      val projectId = SubtitlePipelineOrchestrator.createProjectId()
      val cleanBase = meta.displayName.substringBeforeLast('.').ifBlank { "Untitled_Video" }
      val folderName = storage.sanitizeFileName("${cleanBase}_${projectId.take(6)}")
      val now = System.currentTimeMillis()
      val entity =
        ProjectEntity(
          id = projectId,
          name = cleanBase,
          folderName = folderName,
          sourceVideoUri = videoUri.toString(),
          sourceFileName = meta.displayName,
          sourceSizeBytes = meta.sizeBytes,
          durationMs = 0L,
          taskState = TaskState.QUEUED.wireName,
          transcriptionModelId = snap.transcriptionModelId,
          translationModelId = snap.translationModelId,
          createdAtMs = now,
          updatedAtMs = now,
        )
      db.projectDao().upsert(entity)
      onCreated(projectId)
      orchestrator.startTranscriptionJob(projectId)
    }
  }

  fun observeProject(projectId: String) = db.projectDao().observeProject(projectId)
  fun observeChunks(projectId: String) = db.audioChunkDao().observeChunks(projectId)
  fun observeCues(projectId: String, trackCode: String) = db.subtitleCueDao().observeCues(projectId, trackCode)
  fun observeTracks(projectId: String) = db.translationDao().observeTracks(projectId)
  fun observeBatchesForProject(projectId: String) = db.translationDao().observeBatchesForProject(projectId)

  fun pauseProject(projectId: String) = orchestrator.pauseProject(projectId)

  fun resumeProject(projectId: String) {
    viewModelScope.launch {
      val proj = db.projectDao().getProject(projectId) ?: return@launch
      val tracks = db.translationDao().getTracks(projectId)
      val pendingLangs =
        tracks.filter { it.status != "completed" }.map { it.languageCode }
      if (!proj.originalSrtUri.isNullOrBlank() && pendingLangs.isNotEmpty()) {
        orchestrator.startTranslationJob(projectId, pendingLangs)
      } else {
        orchestrator.startTranscriptionJob(projectId)
      }
    }
  }

  fun cancelProject(projectId: String) {
    viewModelScope.launch { orchestrator.cancelAndCleanupProject(projectId) }
  }

  fun renameProject(projectId: String, newName: String) {
    val clean = newName.trim()
    if (clean.isEmpty()) return
    viewModelScope.launch { db.projectDao().renameProject(projectId, clean) }
  }

  fun deleteProject(projectId: String) {
    viewModelScope.launch {
      val proj = db.projectDao().getProject(projectId)
      orchestrator.cancelAndCleanupProject(projectId)
      if (proj != null) {
        val snap = prefs.snapshot.first()
        storage.deleteProjectArtifacts(snap.workspaceTreeUri, projectId, proj.folderName)
      }
      db.projectDao().deleteById(projectId)
    }
  }

  fun startTranslation(projectId: String, languageCodes: List<String>) {
    if (languageCodes.isEmpty()) return
    orchestrator.startTranslationJob(projectId, languageCodes)
  }

  fun retrySingleLanguage(projectId: String, languageCode: String) {
    orchestrator.startTranslationJob(projectId, listOf(languageCode))
  }

  fun saveEditedCue(
    projectId: String,
    trackCode: String,
    cueId: String,
    startText: String,
    endText: String,
    newText: String,
    onResult: (Boolean, String?) -> Unit,
  ) {
    val startMs = SubtitleTime.parseSrtStrict(startText.trim())
    if (startMs == null) {
      onResult(false, "invalid_ts")
      return
    }
    val endMs = SubtitleTime.parseSrtStrict(endText.trim())
    if (endMs == null) {
      onResult(false, "invalid_ts")
      return
    }
    if (endMs <= startMs) {
      onResult(false, "end_before_start")
      return
    }
    val cleanText = newText.trim()
    if (cleanText.isEmpty()) {
      onResult(false, "empty_text")
      return
    }
    viewModelScope.launch {
      val entities = db.subtitleCueDao().getCues(projectId, trackCode)
      val updatedModels =
        entities
          .map { e ->
            if (e.cueId == cueId) {
              SubtitleCue(e.cueId, e.sequenceNumber, startMs, endMs, cleanText, e.sourceChunkId)
            } else {
              SubtitleCue(e.cueId, e.sequenceNumber, e.startTimeMs, e.endTimeMs, e.text, e.sourceChunkId)
            }
          }
          .sortedBy { it.startTimeMs }
          .mapIndexed { idx, cue -> cue.copy(sequenceNumber = idx + 1) }

      when (val check = SrtCodec.validateCues(updatedModels)) {
        is ValidationResult.Invalid -> {
          onResult(false, check.reasons.firstOrNull())
          return@launch
        }
        is ValidationResult.Valid -> Unit
      }

      val proj = db.projectDao().getProject(projectId) ?: return@launch
      val snap = prefs.snapshot.first()
      val serialized = SrtCodec.serialize(updatedModels)

      if (trackCode == "original") {
        storage.saveOriginalSrt(snap.workspaceTreeUri, proj.folderName, serialized)
      } else {
        val langName = SupportedLanguages.findByCodeOrName(trackCode)?.englishName ?: trackCode
        storage.saveTranslationSrt(snap.workspaceTreeUri, proj.folderName, langName, serialized)
      }

      val updatedEntities =
        updatedModels.map { cue ->
          SubtitleCueEntity(
            id = "${projectId}_${if (trackCode == "original") "orig" else trackCode}_${cue.cueId}",
            projectId = projectId,
            trackLanguageCode = trackCode,
            cueId = cue.cueId,
            sequenceNumber = cue.sequenceNumber,
            startTimeMs = cue.startTimeMs,
            endTimeMs = cue.endTimeMs,
            text = cue.text,
            sourceChunkId = cue.sourceChunkId,
          )
        }
      db.subtitleCueDao().replaceTrackCues(projectId, trackCode, updatedEntities)
      onResult(true, null)
    }
  }

  fun shareTrackSrt(projectId: String, trackCode: String, onReady: (Intent, String) -> Unit) {
    viewModelScope.launch {
      val proj = db.projectDao().getProject(projectId) ?: return@launch
      val cues =
        db.subtitleCueDao().getCues(projectId, trackCode).map {
          SubtitleCue(it.cueId, it.sequenceNumber, it.startTimeMs, it.endTimeMs, it.text)
        }
      if (cues.isEmpty()) return@launch
      val content = SrtCodec.serialize(cues)
      val fileName =
        if (trackCode == "original") "${proj.name}_original.srt"
        else {
          val langName = SupportedLanguages.findByCodeOrName(trackCode)?.englishName ?: trackCode
          "${proj.name}_$langName.srt"
        }
      val tempShareRef =
        withContext(Dispatchers.IO) {
          val dir = java.io.File(app.cacheDir, "exports").apply { mkdirs() }
          val safe = storage.sanitizeFileName(fileName.removeSuffix(".srt")) + ".srt"
          val file = java.io.File(dir, safe)
          file.writeText(content, Charsets.UTF_8)
          androidx.core.content.FileProvider.getUriForFile(
            app,
            "${app.packageName}.fileprovider",
            file,
          )
        }
      val intent =
        Intent(Intent.ACTION_SEND).apply {
          type = "application/x-subrip"
          putExtra(Intent.EXTRA_STREAM, tempShareRef)
          putExtra(Intent.EXTRA_TITLE, fileName)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      onReady(intent, fileName)
    }
  }

  fun exportTrackToUri(projectId: String, trackCode: String, destinationUri: Uri) {
    viewModelScope.launch {
      val cues =
        db.subtitleCueDao().getCues(projectId, trackCode).map {
          SubtitleCue(it.cueId, it.sequenceNumber, it.startTimeMs, it.endTimeMs, it.text)
        }
      if (cues.isEmpty()) return@launch
      storage.exportSrtToUri(destinationUri, SrtCodec.serialize(cues))
      _snackbarEvents.emit("SRT exported successfully.")
    }
  }

  companion object {
    const val SCREEN_HOME = "home"
    const val SCREEN_WORKFLOW = "workflow"
    const val SCREEN_SELECT_TRANSLATION = "select_translation"
    const val SCREEN_TRANSLATION_PROGRESS = "translation_progress"
    const val SCREEN_PROJECT_DETAILS = "project_details"

    private const val KEY_NAV_SCREEN = "nav_screen"
    private const val KEY_NAV_PROJECT_ID = "nav_project_id"
    private const val KEY_ACTIVE_TRACK = "active_track_code"
    private const val KEY_SHOW_INFO_SHEET = "show_info_sheet"
    private const val KEY_SHOW_API_SHEET = "show_api_sheet"
    private const val KEY_EXPORT_PROJECT_ID = "export_project_id"
    private const val KEY_EXPORT_TRACK_CODE = "export_track_code"
  }
}
