package com.hesamiq.srtmaker

import android.app.Application
import com.hesamiq.srtmaker.data.ai.GeminiRestProvider
import com.hesamiq.srtmaker.data.ai.SubtitleAiProvider
import com.hesamiq.srtmaker.data.local.SrtMakerDatabase
import com.hesamiq.srtmaker.data.preferences.AppPreferences
import com.hesamiq.srtmaker.data.security.ApiKeyVault
import com.hesamiq.srtmaker.data.storage.WorkspaceStorageManager
import com.hesamiq.srtmaker.media.LocalAudioExtractor
import com.hesamiq.srtmaker.pipeline.SubtitlePipelineOrchestrator

class SrtMakerApp : Application() {
  lateinit var database: SrtMakerDatabase
    private set
  lateinit var preferences: AppPreferences
    private set
  lateinit var apiKeyVault: ApiKeyVault
    private set
  lateinit var storageManager: WorkspaceStorageManager
    private set
  lateinit var aiProvider: SubtitleAiProvider
    private set
  lateinit var audioExtractor: LocalAudioExtractor
    private set
  lateinit var orchestrator: SubtitlePipelineOrchestrator
    private set

  override fun onCreate() {
    super.onCreate()
    database = SrtMakerDatabase.getInstance(this)
    preferences = AppPreferences(this)
    apiKeyVault = ApiKeyVault(this)
    storageManager = WorkspaceStorageManager(this)
    aiProvider = GeminiRestProvider()
    audioExtractor = LocalAudioExtractor(this)
    orchestrator =
      SubtitlePipelineOrchestrator(
        context = this,
        database = database,
        preferences = preferences,
        apiKeyVault = apiKeyVault,
        storage = storageManager,
        extractor = audioExtractor,
        aiProvider = aiProvider,
      )
  }
}
