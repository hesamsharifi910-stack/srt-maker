package com.hesamiq.srtmaker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hesamiq.srtmaker.core.model.SupportedLanguages
import com.hesamiq.srtmaker.core.model.TaskState
import com.hesamiq.srtmaker.core.model.TrackStatus
import com.hesamiq.srtmaker.ui.screens.ApiKeySettingsSheet
import com.hesamiq.srtmaker.ui.screens.AppInfoSheet
import com.hesamiq.srtmaker.ui.screens.FirstRunFolderDialog
import com.hesamiq.srtmaker.ui.screens.HomeScreen
import com.hesamiq.srtmaker.ui.screens.ProjectDetailsScreen
import com.hesamiq.srtmaker.ui.screens.TranslationLanguageSelectionScreen
import com.hesamiq.srtmaker.ui.screens.TranslationProgressScreen
import com.hesamiq.srtmaker.ui.screens.WorkflowScreen
import com.hesamiq.srtmaker.ui.theme.AppPaletteId
import com.hesamiq.srtmaker.ui.theme.SrtMakerTheme
import com.hesamiq.srtmaker.ui.theme.SrtTheme
import com.hesamiq.srtmaker.ui.theme.paletteFor
import com.hesamiq.srtmaker.ui.viewmodel.MainViewModel
import java.util.Locale
import kotlinx.coroutines.launch

sealed interface AppScreen {
  data object Home : AppScreen
  data class Workflow(val projectId: String) : AppScreen
  data class SelectTranslationLanguages(val projectId: String) : AppScreen
  data class TranslationProgress(val projectId: String) : AppScreen
  data class ProjectDetails(val projectId: String) : AppScreen
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
      navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
    )
    setContent {
      val vm: MainViewModel = viewModel()
      val prefs by vm.appPrefs.collectAsStateWithLifecycle()
      val paletteId = remember(prefs.paletteId) { AppPaletteId.fromId(prefs.paletteId) }
      val isLightTheme = remember(paletteId) { paletteFor(paletteId).isLight }

      // Update status/navigation bar icon brightness smoothly for light (White & Gray) vs dark palettes
      LaunchedEffect(isLightTheme) {
        val barStyle =
          if (isLightTheme) {
            SystemBarStyle.light(Color.Transparent.toArgb(), Color.Transparent.toArgb())
          } else {
            SystemBarStyle.dark(Color.Transparent.toArgb())
          }
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
      }

      // Apply Keep Screen On window flag reactively while inside the app
      DisposableEffect(prefs.keepScreenOn) {
        if (prefs.keepScreenOn) {
          window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
          window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
          window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
      }

      // Keep LocalContext as the real MainActivity so ActivityResultRegistry, BackHandler, Dialogs,
      // and ModalBottomSheet always keep a valid Activity window token. Override only Configuration,
      // Resources, and LayoutDirection for instant, crash-free EN <-> FA RTL switching.
      val baseContext = LocalContext.current
      val localizedPair =
        remember(prefs.languageCode, baseContext) {
          val locale = Locale.forLanguageTag(prefs.languageCode)
          Locale.setDefault(locale)
          val config = Configuration(baseContext.resources.configuration)
          config.setLocale(locale)
          config.setLayoutDirection(locale)
          val localizedRes = baseContext.createConfigurationContext(config).resources
          config to localizedRes
        }

      val layoutDirection = if (prefs.isPersian) LayoutDirection.Rtl else LayoutDirection.Ltr
      CompositionLocalProvider(
        LocalConfiguration provides localizedPair.first,
        LocalResources provides localizedPair.second,
        LocalLayoutDirection provides layoutDirection,
      ) {
        SrtMakerTheme(paletteId = paletteId, isPersian = prefs.isPersian) {
          SrtMakerRootApp(vm = vm, activity = this)
        }
      }
    }
  }
}

@Composable
private fun SrtMakerRootApp(vm: MainViewModel, activity: ComponentActivity) {
  val resources = LocalResources.current
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }

  val prefs by vm.appPrefs.collectAsStateWithLifecycle()
  val projects by vm.allProjects.collectAsStateWithLifecycle()
  val allTracks by vm.allTracks.collectAsStateWithLifecycle()
  val apiStatus by vm.apiStatus.collectAsStateWithLifecycle()
  val apiPanelState by vm.apiPanel.collectAsStateWithLifecycle()
  val folderAccessible by vm.folderAccessible.collectAsStateWithLifecycle()
  val extractionProgressMap by vm.extractionProgress.collectAsStateWithLifecycle()

  val navScreenType by vm.navScreenType.collectAsStateWithLifecycle()
  val navProjectId by vm.navProjectId.collectAsStateWithLifecycle()
  val activeTrackCode by vm.activeTrackCode.collectAsStateWithLifecycle()
  val showInfoSheet by vm.showInfoSheet.collectAsStateWithLifecycle()
  val showApiSheet by vm.showApiSheet.collectAsStateWithLifecycle()
  val pendingExportProjectId by vm.pendingExportProjectId.collectAsStateWithLifecycle()
  val pendingExportTrackCode by vm.pendingExportTrackCode.collectAsStateWithLifecycle()

  val currentScreen =
    remember(navScreenType, navProjectId) {
      val id = navProjectId
      when {
        navScreenType == MainViewModel.SCREEN_WORKFLOW && !id.isNullOrBlank() -> AppScreen.Workflow(id)
        navScreenType == MainViewModel.SCREEN_SELECT_TRANSLATION && !id.isNullOrBlank() ->
          AppScreen.SelectTranslationLanguages(id)
        navScreenType == MainViewModel.SCREEN_TRANSLATION_PROGRESS && !id.isNullOrBlank() ->
          AppScreen.TranslationProgress(id)
        navScreenType == MainViewModel.SCREEN_PROJECT_DETAILS && !id.isNullOrBlank() ->
          AppScreen.ProjectDetails(id)
        else -> AppScreen.Home
      }
    }

  LaunchedEffect(Unit) {
    vm.snackbarEvents.collect { msg -> snackbarHostState.showSnackbar(msg) }
  }

  val notifLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

  val folderPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      uri?.let { vm.onWorkspaceFolderSelected(it) }
    }

  val mediaPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        if (
          ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
          notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        vm.createProjectAndStart(uri) { projectId ->
          vm.navigateWorkflow(projectId)
        }
      }
    }

  val exportLauncher =
    rememberLauncherForActivityResult(
      ActivityResultContracts.CreateDocument("application/x-subrip")
    ) { destUri ->
      val pId = pendingExportProjectId
      val tCode = pendingExportTrackCode
      if (destUri != null && !pId.isNullOrBlank() && !tCode.isNullOrBlank()) {
        vm.exportTrackToUri(pId, tCode, destUri)
      }
      vm.setPendingExport(null, null)
    }

  BackHandler(enabled = currentScreen !is AppScreen.Home) {
    when (val s = currentScreen) {
      is AppScreen.Home -> Unit
      is AppScreen.Workflow -> vm.navigateHome()
      is AppScreen.SelectTranslationLanguages -> vm.navigateProjectDetails(s.projectId, activeTrackCode)
      is AppScreen.TranslationProgress -> vm.navigateHome()
      is AppScreen.ProjectDetails -> vm.navigateHome()
    }
  }

  Scaffold(
    containerColor = SrtTheme.palette.bgDeep,
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { _ ->
    Box(modifier = Modifier.fillMaxSize()) {
      when (val screen = currentScreen) {
        is AppScreen.Home -> {
          HomeScreen(
            projects = projects,
            tracks = allTracks,
            apiStatus = apiStatus,
            folderAccessible = folderAccessible,
            onOpenInfo = { vm.setInfoSheetVisible(true) },
            onOpenApiSettings = {
              vm.prepareApiPanelForOpen()
              vm.setApiSheetVisible(true)
            },
            onPickVideo = {
              mediaPickerLauncher.launch(arrayOf("video/*", "audio/*"))
            },
            onReselectFolder = { folderPickerLauncher.launch(null) },
            onOpenProject = { proj ->
              val st = TaskState.fromWire(proj.taskState)
              val projTracks = allTracks.filter { it.projectId == proj.id }
              val hasPendingTranslation =
                !proj.originalSrtUri.isNullOrBlank() &&
                  projTracks.any {
                    val ts = TrackStatus.fromWire(it.status)
                    ts == TrackStatus.TRANSLATING || ts == TrackStatus.QUEUED || ts == TrackStatus.PAUSED
                  }
              when {
                st.isTranslationWork || hasPendingTranslation -> vm.navigateTranslationProgress(proj.id)
                st.isActiveWork || st.isResumable -> vm.navigateWorkflow(proj.id)
                else -> vm.navigateProjectDetails(proj.id, "original")
              }
            },
            onOpenWorkflow = { projectId -> vm.navigateWorkflow(projectId) },
            onPauseProject = { vm.pauseProject(it) },
            onResumeProject = { vm.resumeProject(it) },
            onCancelProject = { vm.cancelProject(it) },
            onRenameProject = { id, newName -> vm.renameProject(id, newName) },
            onDeleteProject = { id -> vm.deleteProject(id) },
          )
        }

        is AppScreen.Workflow -> {
          val project by vm.observeProject(screen.projectId).collectAsStateWithLifecycle(initialValue = null)
          val chunks by vm.observeChunks(screen.projectId).collectAsStateWithLifecycle(initialValue = emptyList())
          WorkflowScreen(
            project = project,
            chunks = chunks,
            extractionProgress = extractionProgressMap[screen.projectId] ?: 0f,
            onBack = { vm.navigateHome() },
            onPause = { vm.pauseProject(screen.projectId) },
            onResume = { vm.resumeProject(screen.projectId) },
            onCancel = {
              vm.cancelProject(screen.projectId)
              vm.navigateHome()
            },
            onDeclineTranslation = { vm.navigateHome() },
            onAcceptTranslation = {
              vm.navigateSelectTranslation(screen.projectId)
            },
            onOpenProjectDetails = {
              vm.navigateProjectDetails(screen.projectId, "original")
            },
          )
        }

        is AppScreen.SelectTranslationLanguages -> {
          val project by vm.observeProject(screen.projectId).collectAsStateWithLifecycle(initialValue = null)
          val tracks by vm.observeTracks(screen.projectId).collectAsStateWithLifecycle(initialValue = emptyList())
          val completedCodes =
            remember(tracks) {
              tracks.filter { it.status == "completed" }.map { it.languageCode }.toSet()
            }
          TranslationLanguageSelectionScreen(
            project = project,
            existingCompletedCodes = completedCodes,
            onBack = { vm.navigateProjectDetails(screen.projectId, activeTrackCode) },
            onStartTranslation = { selectedCodes ->
              vm.startTranslation(screen.projectId, selectedCodes)
              vm.navigateTranslationProgress(screen.projectId)
            },
          )
        }

        is AppScreen.TranslationProgress -> {
          val project by vm.observeProject(screen.projectId).collectAsStateWithLifecycle(initialValue = null)
          val tracks by vm.observeTracks(screen.projectId).collectAsStateWithLifecycle(initialValue = emptyList())
          val batches by
            vm.observeBatchesForProject(screen.projectId).collectAsStateWithLifecycle(initialValue = emptyList())
          TranslationProgressScreen(
            project = project,
            tracks = tracks,
            batches = batches,
            onBack = { vm.navigateHome() },
            onPause = { vm.pauseProject(screen.projectId) },
            onResume = { vm.resumeProject(screen.projectId) },
            onRetryLanguage = { code -> vm.retrySingleLanguage(screen.projectId, code) },
            onOpenProject = {
              vm.navigateProjectDetails(screen.projectId, "original")
            },
          )
        }

        is AppScreen.ProjectDetails -> {
          val project by vm.observeProject(screen.projectId).collectAsStateWithLifecycle(initialValue = null)
          val tracks by vm.observeTracks(screen.projectId).collectAsStateWithLifecycle(initialValue = emptyList())
          val cuesFlow =
            remember(screen.projectId, activeTrackCode) {
              vm.observeCues(screen.projectId, activeTrackCode)
            }
          val cues by cuesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
          ProjectDetailsScreen(
            project = project,
            tracks = tracks,
            activeTrackCode = activeTrackCode,
            cues = cues,
            onSelectTrack = { vm.setActiveTrackCode(it) },
            onBack = { vm.navigateHome() },
            onAddTranslation = {
              vm.navigateSelectTranslation(screen.projectId)
            },
            onOpenTranslationProgress = {
              vm.navigateTranslationProgress(screen.projectId)
            },
            onShareTrack = { trackCode ->
              vm.shareTrackSrt(screen.projectId, trackCode) { shareIntent, _ ->
                activity.startActivity(
                  Intent.createChooser(shareIntent, resources.getString(R.string.project_share_chooser))
                )
              }
            },
            onExportTrack = { trackCode ->
              val projName = project?.name ?: "subtitle"
              val fileSuffix =
                if (trackCode == "original") "original"
                else SupportedLanguages.findByCodeOrName(trackCode)?.englishName ?: trackCode
              vm.setPendingExport(screen.projectId, trackCode)
              exportLauncher.launch("${projName}_${fileSuffix}.srt")
            },
            onSaveEditedCue = { cueId, startStr, endStr, newText, onResult ->
              vm.saveEditedCue(
                projectId = screen.projectId,
                trackCode = activeTrackCode,
                cueId = cueId,
                startText = startStr,
                endText = endStr,
                newText = newText,
                onResult = { ok, err ->
                  if (ok) {
                    scope.launch {
                      snackbarHostState.showSnackbar(resources.getString(R.string.editor_saved))
                    }
                  }
                  onResult(ok, err)
                },
              )
            },
          )
        }
      }
    }
  }

  if (!prefs.onboardingComplete && currentScreen is AppScreen.Home) {
    FirstRunFolderDialog(
      onChooseFolder = { folderPickerLauncher.launch(null) },
      onSkipForNow = { vm.skipFolderSetupForNow() },
    )
  }

  if (showInfoSheet) {
    AppInfoSheet(
      prefs = prefs,
      onSelectLanguage = { code -> vm.setLanguage(code) },
      onSelectPalette = { id -> vm.setPalette(id) },
      onSetKeepScreenOn = { enabled -> vm.setKeepScreenOn(enabled) },
      onChangeFolder = {
        vm.setInfoSheetVisible(false)
        folderPickerLauncher.launch(null)
      },
      onDismiss = { vm.setInfoSheetVisible(false) },
    )
  }

  if (showApiSheet) {
    ApiKeySettingsSheet(
      state = apiPanelState,
      onKeyChange = { vm.onApiKeyChanged(it) },
      onFindModels = { vm.findModels() },
      onSelectTranscriptionModel = { vm.selectTranscriptionModel(it) },
      onSelectTranslationModel = { vm.selectTranslationModel(it) },
      onSave = { vm.saveApiSettings() },
      onClearKey = { vm.clearSavedApiKey() },
      onDismiss = { vm.setApiSheetVisible(false) },
    )
  }
}
