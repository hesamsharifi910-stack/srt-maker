package com.hesamiq.srtmaker.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.srtMakerDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "srt_maker_prefs")

data class AppPrefsSnapshot(
  val languageCode: String = "en",
  val workspaceTreeUri: String? = null,
  val workspaceDisplayName: String? = null,
  val onboardingComplete: Boolean = false,
  val transcriptionModelId: String? = null,
  val transcriptionModelLabel: String? = null,
  val translationModelId: String? = null,
  val translationModelLabel: String? = null,
  val apiKeyVerified: Boolean = false,
  val verifiedKeyHash: String? = null,
  val paletteId: String = "dark_blue_blue",
  val keepScreenOn: Boolean = false,
) {
  val isPersian: Boolean
    get() = languageCode == "fa"
}

class AppPreferences(private val context: Context) {
  private object Keys {
    val LANGUAGE_CODE = stringPreferencesKey("language_code")
    val WORKSPACE_TREE_URI = stringPreferencesKey("workspace_tree_uri")
    val WORKSPACE_DISPLAY_NAME = stringPreferencesKey("workspace_display_name")
    val ONBOARDING_COMPLETE = booleanPreferencesKey("onboarding_complete")
    val TRANSCRIPTION_MODEL_ID = stringPreferencesKey("transcription_model_id")
    val TRANSCRIPTION_MODEL_LABEL = stringPreferencesKey("transcription_model_label")
    val TRANSLATION_MODEL_ID = stringPreferencesKey("translation_model_id")
    val TRANSLATION_MODEL_LABEL = stringPreferencesKey("translation_model_label")
    val API_KEY_VERIFIED = booleanPreferencesKey("api_key_verified")
    val VERIFIED_KEY_HASH = stringPreferencesKey("verified_key_hash")
    val PALETTE_ID = stringPreferencesKey("palette_id")
    val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
  }

  val snapshot: Flow<AppPrefsSnapshot> =
    context.srtMakerDataStore.data.map { prefs ->
      AppPrefsSnapshot(
        languageCode = prefs[Keys.LANGUAGE_CODE] ?: "en",
        workspaceTreeUri = prefs[Keys.WORKSPACE_TREE_URI],
        workspaceDisplayName = prefs[Keys.WORKSPACE_DISPLAY_NAME],
        onboardingComplete = prefs[Keys.ONBOARDING_COMPLETE] ?: false,
        transcriptionModelId = prefs[Keys.TRANSCRIPTION_MODEL_ID],
        transcriptionModelLabel = prefs[Keys.TRANSCRIPTION_MODEL_LABEL],
        translationModelId = prefs[Keys.TRANSLATION_MODEL_ID],
        translationModelLabel = prefs[Keys.TRANSLATION_MODEL_LABEL],
        apiKeyVerified = prefs[Keys.API_KEY_VERIFIED] ?: false,
        verifiedKeyHash = prefs[Keys.VERIFIED_KEY_HASH],
        paletteId = prefs[Keys.PALETTE_ID] ?: "dark_blue_blue",
        keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: false,
      )
    }

  suspend fun setPaletteId(paletteId: String) {
    context.srtMakerDataStore.edit { it[Keys.PALETTE_ID] = paletteId }
  }

  suspend fun setKeepScreenOn(enabled: Boolean) {
    context.srtMakerDataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
  }

  suspend fun setLanguageCode(code: String) {
    context.srtMakerDataStore.edit { it[Keys.LANGUAGE_CODE] = if (code == "fa") "fa" else "en" }
  }

  suspend fun setWorkspaceFolder(treeUri: String, displayName: String) {
    context.srtMakerDataStore.edit {
      it[Keys.WORKSPACE_TREE_URI] = treeUri
      it[Keys.WORKSPACE_DISPLAY_NAME] = displayName
      it[Keys.ONBOARDING_COMPLETE] = true
    }
  }

  suspend fun clearWorkspaceFolder() {
    context.srtMakerDataStore.edit {
      it.remove(Keys.WORKSPACE_TREE_URI)
      it.remove(Keys.WORKSPACE_DISPLAY_NAME)
    }
  }

  suspend fun markOnboardingComplete() {
    context.srtMakerDataStore.edit { it[Keys.ONBOARDING_COMPLETE] = true }
  }

  suspend fun saveModelSettings(
    transcriptionModelId: String,
    transcriptionModelLabel: String,
    translationModelId: String,
    translationModelLabel: String,
    verified: Boolean,
    keyHash: String,
  ) {
    context.srtMakerDataStore.edit {
      it[Keys.TRANSCRIPTION_MODEL_ID] = transcriptionModelId
      it[Keys.TRANSCRIPTION_MODEL_LABEL] = transcriptionModelLabel
      it[Keys.TRANSLATION_MODEL_ID] = translationModelId
      it[Keys.TRANSLATION_MODEL_LABEL] = translationModelLabel
      it[Keys.API_KEY_VERIFIED] = verified
      it[Keys.VERIFIED_KEY_HASH] = keyHash
    }
  }

  suspend fun invalidateApiVerification() {
    context.srtMakerDataStore.edit {
      it[Keys.API_KEY_VERIFIED] = false
      it.remove(Keys.TRANSCRIPTION_MODEL_ID)
      it.remove(Keys.TRANSCRIPTION_MODEL_LABEL)
      it.remove(Keys.TRANSLATION_MODEL_ID)
      it.remove(Keys.TRANSLATION_MODEL_LABEL)
      it.remove(Keys.VERIFIED_KEY_HASH)
    }
  }
}
