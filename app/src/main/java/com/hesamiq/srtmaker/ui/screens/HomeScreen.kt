package com.hesamiq.srtmaker.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hesamiq.srtmaker.R
import com.hesamiq.srtmaker.core.engine.SubtitleTime
import com.hesamiq.srtmaker.core.model.TaskState
import com.hesamiq.srtmaker.core.model.TrackStatus
import com.hesamiq.srtmaker.data.local.ProjectEntity
import com.hesamiq.srtmaker.data.local.TranslationTrackEntity
import com.hesamiq.srtmaker.ui.components.ApiConfigStatus
import com.hesamiq.srtmaker.ui.components.SectionHeader
import com.hesamiq.srtmaker.ui.components.SegmentedProgressBar
import com.hesamiq.srtmaker.ui.components.SrtConfirmationDialog
import com.hesamiq.srtmaker.ui.components.SrtSurfaceCard
import com.hesamiq.srtmaker.ui.components.StatusPill
import com.hesamiq.srtmaker.ui.components.TopIconControl
import com.hesamiq.srtmaker.ui.components.statusColor
import com.hesamiq.srtmaker.ui.theme.SrtTheme
import java.text.DateFormat
import java.util.Date

@Composable
fun HomeScreen(
  projects: List<ProjectEntity>,
  tracks: List<TranslationTrackEntity>,
  apiStatus: ApiConfigStatus,
  folderAccessible: Boolean,
  onOpenInfo: () -> Unit,
  onOpenApiSettings: () -> Unit,
  onPickVideo: () -> Unit,
  onReselectFolder: () -> Unit,
  onOpenProject: (ProjectEntity) -> Unit,
  onOpenWorkflow: (String) -> Unit,
  onPauseProject: (String) -> Unit,
  onResumeProject: (String) -> Unit,
  onCancelProject: (String) -> Unit,
  onRenameProject: (String, String) -> Unit,
  onDeleteProject: (String) -> Unit,
) {
  val palette = SrtTheme.palette
  val isImportUnlocked = apiStatus == ApiConfigStatus.READY

  val tracksByProject =
    remember(tracks) {
      tracks.groupBy { it.projectId }
    }
  val activeOps by remember(projects, tracksByProject) {
    derivedStateOf {
      projects.filter { proj ->
        val state = TaskState.fromWire(proj.taskState)
        val hasPendingTranslation =
          tracksByProject[proj.id].orEmpty().any {
            val ts = TrackStatus.fromWire(it.status)
            ts == TrackStatus.TRANSLATING || ts == TrackStatus.QUEUED || ts == TrackStatus.PAUSED
          }
        state.isActiveWork || state.isResumable || hasPendingTranslation
      }
    }
  }
  val previousProjects by remember(projects, activeOps) {
    derivedStateOf {
      val activeIds = activeOps.map { it.id }.toSet()
      projects.filter { it.id !in activeIds }
    }
  }
  val completedTranslationsByProject =
    remember(tracks) {
      tracks.filter { it.status == "completed" }.groupingBy { it.projectId }.eachCount()
    }
  val dateFormatter = remember {
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
  }

  var renameTarget by remember { mutableStateOf<ProjectEntity?>(null) }
  var deleteTarget by remember { mutableStateOf<ProjectEntity?>(null) }
  var cancelTarget by remember { mutableStateOf<ProjectEntity?>(null) }

  var settingsRotation by remember { mutableStateOf(0f) }

  val backgroundBrush =
    remember(palette.bgTopGlow, palette.bgDeep) {
      Brush.verticalGradient(listOf(palette.bgTopGlow, palette.bgDeep, palette.bgDeep))
    }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(backgroundBrush)
        .windowInsetsPadding(WindowInsets.safeDrawing),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 600.dp),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item(key = "top_controls", contentType = "header") {
        Row(
          modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TopIconControl(
            icon = Icons.Rounded.Settings,
            contentDesc = stringResource(R.string.cd_info_button),
            onClick = {
              settingsRotation += 90f
              onOpenInfo()
            },
            borderColor = palette.border,
            iconTint = palette.accentSoft,
            iconRotation = settingsRotation,
            tag = "home_settings_button",
          )
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleMedium,
            color = palette.textMain,
          )
          TopIconControl(
            icon = Icons.Rounded.Key,
            contentDesc = stringResource(R.string.cd_api_key_button),
            onClick = onOpenApiSettings,
            borderColor = apiStatus.statusColor(),
            iconTint = apiStatus.statusColor(),
            showGlowDot = true,
            tag = "home_api_key_button",
          )
        }
      }

      if (!folderAccessible) {
        item(key = "folder_lost_banner", contentType = "banner") {
          SrtSurfaceCard(borderColor = palette.warning) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Rounded.FolderOff, contentDescription = null, tint = palette.warning, modifier = Modifier.size(22.dp))
              Spacer(Modifier.width(10.dp))
              Text(
                text = stringResource(R.string.home_folder_access_lost),
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMain,
                modifier = Modifier.weight(1f),
              )
            }
            Spacer(Modifier.height(10.dp))
            Button(
              onClick = onReselectFolder,
              colors = ButtonDefaults.buttonColors(containerColor = palette.warning, contentColor = palette.bgDeep),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("home_reselect_folder_button"),
            ) {
              Text(stringResource(R.string.home_folder_pick_button))
            }
          }
        }
      }

      // Prominent Video Import Area — FULLY DISABLED & LOCKED until API key + models are saved
      item(key = "video_import_card", contentType = "import_card") {
        val cardModifier =
          if (isImportUnlocked) {
            Modifier.fillMaxWidth()
              .clickable(onClick = onPickVideo)
              .testTag("home_import_video_card")
          } else {
            Modifier.fillMaxWidth()
              .alpha(0.68f)
              .testTag("home_import_video_card_locked")
          }

        Surface(
          modifier = cardModifier,
          shape = RoundedCornerShape(22.dp),
          color = palette.cardPrimary,
          border =
            BorderStroke(
              width = 1.5.dp,
              color = if (isImportUnlocked) palette.accent.copy(alpha = 0.78f) else palette.border,
            ),
        ) {
          Column(
            modifier =
              Modifier.fillMaxWidth()
                .background(
                  Brush.verticalGradient(
                    listOf(palette.surfaceInner.copy(alpha = if (isImportUnlocked) 0.72f else 0.35f), palette.cardPrimary)
                  )
                )
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Box(
              modifier =
                Modifier.size(64.dp)
                  .clip(RoundedCornerShape(18.dp))
                  .background(
                    if (isImportUnlocked) palette.accent.copy(alpha = 0.14f)
                    else palette.surfaceInner
                  )
                  .border(
                    width = 1.dp,
                    color = if (isImportUnlocked) palette.accent.copy(alpha = 0.65f) else palette.border,
                    shape = RoundedCornerShape(18.dp),
                  ),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = if (isImportUnlocked) Icons.Rounded.VideoLibrary else Icons.Rounded.Lock,
                contentDescription = null,
                tint = if (isImportUnlocked) palette.accent else palette.textSecondary,
                modifier = Modifier.size(30.dp),
              )
            }
            Spacer(Modifier.height(14.dp))
            Text(
              text =
                if (isImportUnlocked) stringResource(R.string.home_import_title)
                else stringResource(R.string.home_import_locked_title),
              style = MaterialTheme.typography.headlineSmall,
              color = palette.textMain,
              textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
              text =
                if (isImportUnlocked) stringResource(R.string.home_import_subtitle)
                else stringResource(R.string.home_import_locked_body),
              style = MaterialTheme.typography.bodySmall,
              color = palette.textSecondary,
              textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
              text = stringResource(R.string.home_import_hint),
              style = MaterialTheme.typography.labelMedium,
              color = if (isImportUnlocked) palette.accentSoft else palette.textSecondary,
            )
            Spacer(Modifier.height(16.dp))
            Button(
              onClick = onPickVideo,
              enabled = isImportUnlocked,
              shape = RoundedCornerShape(14.dp),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = palette.accent,
                  contentColor = palette.onAccent,
                  disabledContainerColor = palette.surfaceInner,
                  disabledContentColor = palette.textSecondary,
                ),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("home_pick_video_button"),
            ) {
              if (!isImportUnlocked) {
                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
              }
              Text(
                text =
                  if (isImportUnlocked) stringResource(R.string.home_import_pick_button)
                  else stringResource(R.string.home_import_locked_title),
              )
            }
          }
        }
      }

      if (activeOps.isNotEmpty()) {
        item(key = "active_ops_header", contentType = "section_header") {
          SectionHeader(
            title = stringResource(R.string.home_active_operations),
            trailingCount = activeOps.size.toString(),
          )
        }
        items(activeOps, key = { "op_${it.id}" }, contentType = { "active_op" }) { project ->
          val projectTracks = tracksByProject[project.id].orEmpty()
          val isTranslationOp = isProjectTranslating(project, projectTracks)
          ActiveOperationCard(
            project = project,
            projectTracks = projectTracks,
            isTranslationOp = isTranslationOp,
            onOpen = {
              if (isTranslationOp) onOpenProject(project) else onOpenWorkflow(project.id)
            },
            onPause = { onPauseProject(project.id) },
            onResume = { onResumeProject(project.id) },
            onCancel = { cancelTarget = project },
          )
        }
      }

      item(key = "projects_header", contentType = "section_header") {
        SectionHeader(
          title = stringResource(R.string.home_previous_projects),
          trailingCount = previousProjects.size.toString(),
        )
      }

      if (previousProjects.isEmpty()) {
        item(key = "empty_projects", contentType = "empty_state") {
          SrtSurfaceCard(borderColor = palette.border.copy(alpha = 0.7f)) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Icon(
                imageVector = Icons.Rounded.Subtitles,
                contentDescription = null,
                tint = palette.textSecondary.copy(alpha = 0.7f),
                modifier = Modifier.size(38.dp),
              )
              Spacer(Modifier.height(10.dp))
              Text(
                text = stringResource(R.string.home_empty_projects_title),
                style = MaterialTheme.typography.titleSmall,
                color = palette.textMain,
              )
              Spacer(Modifier.height(4.dp))
              Text(
                text = stringResource(R.string.home_empty_projects_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
              )
            }
          }
        }
      } else {
        items(previousProjects, key = { "proj_${it.id}" }, contentType = { "project_card" }) { project ->
          val langCount = completedTranslationsByProject[project.id] ?: 0
          val formattedDate = remember(project.updatedAtMs) { dateFormatter.format(Date(project.updatedAtMs)) }
          PreviousProjectCard(
            project = project,
            formattedDate = formattedDate,
            translationCount = langCount,
            onOpen = { onOpenProject(project) },
            onRename = { renameTarget = project },
            onDelete = { deleteTarget = project },
          )
        }
      }
    }
  }

  renameTarget?.let { target ->
    RenameProjectDialog(
      initialName = target.name,
      onConfirm = { newName ->
        onRenameProject(target.id, newName)
        renameTarget = null
      },
      onDismiss = { renameTarget = null },
    )
  }

  deleteTarget?.let { target ->
    SrtConfirmationDialog(
      title = stringResource(R.string.dialog_delete_title),
      body = stringResource(R.string.dialog_delete_body, target.name),
      confirmLabel = stringResource(R.string.action_delete),
      cancelLabel = stringResource(R.string.action_cancel),
      isDestructive = true,
      onConfirm = {
        onDeleteProject(target.id)
        deleteTarget = null
      },
      onDismiss = { deleteTarget = null },
    )
  }

  cancelTarget?.let { target ->
    val isTrCancel = isProjectTranslating(target, tracksByProject[target.id].orEmpty())
    SrtConfirmationDialog(
      title =
        stringResource(
          if (isTrCancel) R.string.translate_cancel_confirm_title
          else R.string.workflow_cancel_confirm_title
        ),
      body =
        stringResource(
          if (isTrCancel) R.string.translate_cancel_confirm_body
          else R.string.workflow_cancel_confirm_body
        ),
      confirmLabel = stringResource(R.string.action_confirm),
      cancelLabel = stringResource(R.string.action_back),
      isDestructive = true,
      onConfirm = {
        onCancelProject(target.id)
        cancelTarget = null
      },
      onDismiss = { cancelTarget = null },
    )
  }
}

private fun isProjectTranslating(
  project: ProjectEntity,
  tracks: List<TranslationTrackEntity>,
): Boolean {
  val state = TaskState.fromWire(project.taskState)
  if (state.isTranslationWork) return true
  if (project.originalSrtUri.isNullOrBlank()) return false
  return tracks.any {
    val ts = TrackStatus.fromWire(it.status)
    ts == TrackStatus.TRANSLATING || ts == TrackStatus.QUEUED || ts == TrackStatus.PAUSED
  }
}

@Composable
private fun ActiveOperationCard(
  project: ProjectEntity,
  projectTracks: List<TranslationTrackEntity>,
  isTranslationOp: Boolean,
  onOpen: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onCancel: () -> Unit,
) {
  val palette = SrtTheme.palette
  val state = TaskState.fromWire(project.taskState)
  val activeTrack =
    projectTracks.firstOrNull { it.status == TrackStatus.TRANSLATING.wireName }
      ?: projectTracks.firstOrNull { it.status == TrackStatus.QUEUED.wireName }
      ?: projectTracks.firstOrNull { it.status == TrackStatus.PAUSED.wireName }
  val queuedCount =
    projectTracks.count {
      it.status == TrackStatus.QUEUED.wireName && it.id != activeTrack?.id
    }
  val isRunning =
    state.isActiveWork || projectTracks.any { it.status == TrackStatus.TRANSLATING.wireName }
  val displayState =
    when {
      isTranslationOp && isRunning -> TaskState.TRANSLATING
      isTranslationOp && state == TaskState.PAUSED -> TaskState.PAUSED
      else -> state
    }
  val pillColor =
    when (displayState) {
      TaskState.RETRYABLE_FAILURE -> palette.error
      TaskState.PAUSED -> palette.warning
      else -> palette.accent
    }
  SrtSurfaceCard(
    borderColor = pillColor.copy(alpha = 0.65f),
    modifier =
      Modifier.clickable(onClick = onOpen)
        .testTag(if (isTranslationOp) "active_translation_card_${project.id}" else "active_task_card_${project.id}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = project.name,
        style = MaterialTheme.typography.titleMedium,
        color = palette.textMain,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Spacer(Modifier.width(8.dp))
      StatusPill(text = taskStateLabel(displayState), color = pillColor)
    }

    if (isTranslationOp && activeTrack != null) {
      Spacer(Modifier.height(6.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text =
            if (isRunning) stringResource(R.string.home_translation_ribbon_label, activeTrack.languageName)
            else stringResource(R.string.home_translation_paused_label, activeTrack.languageName),
          style = MaterialTheme.typography.bodySmall,
          color = palette.accentSoft,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        if (queuedCount > 0) {
          Spacer(Modifier.width(8.dp))
          Text(
            text = stringResource(R.string.home_translation_queued_count, queuedCount),
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary,
          )
        }
      }
      val totalBatches = activeTrack.totalBatches.coerceAtLeast(1)
      Spacer(Modifier.height(10.dp))
      SegmentedProgressBar(
        completed = activeTrack.completedBatches,
        total = totalBatches,
        activeIndex = if (isRunning) activeTrack.completedBatches else -1,
      )
      Spacer(Modifier.height(6.dp))
      Text(
        text = stringResource(R.string.home_batch_progress, activeTrack.completedBatches, activeTrack.totalBatches),
        style = MaterialTheme.typography.labelMedium,
        color = palette.textSecondary,
      )
    } else if (project.totalChunks > 0) {
      Spacer(Modifier.height(10.dp))
      SegmentedProgressBar(
        completed = project.completedChunks,
        total = project.totalChunks,
        activeIndex = if (state.isActiveWork) project.completedChunks else -1,
      )
      Spacer(Modifier.height(6.dp))
      Text(
        text = stringResource(R.string.home_chunk_progress, project.completedChunks, project.totalChunks),
        style = MaterialTheme.typography.labelMedium,
        color = palette.textSecondary,
      )
    }

    if (!project.lastErrorMessage.isNullOrBlank()) {
      Spacer(Modifier.height(6.dp))
      Text(
        text = project.lastErrorMessage,
        style = MaterialTheme.typography.bodySmall,
        color = palette.error,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }

    Spacer(Modifier.height(8.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.End,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (isRunning) {
        IconButton(onClick = onPause, modifier = Modifier.testTag("task_pause_${project.id}")) {
          Icon(Icons.Rounded.Pause, contentDescription = stringResource(R.string.action_pause), tint = palette.warning)
        }
      } else {
        IconButton(onClick = onResume, modifier = Modifier.testTag("task_resume_${project.id}")) {
          Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_resume), tint = palette.success)
        }
      }
      IconButton(onClick = onCancel, modifier = Modifier.testTag("task_cancel_${project.id}")) {
        Icon(Icons.Rounded.Cancel, contentDescription = stringResource(R.string.action_cancel), tint = palette.error)
      }
    }
  }
}

@Composable
private fun PreviousProjectCard(
  project: ProjectEntity,
  formattedDate: String,
  translationCount: Int,
  onOpen: () -> Unit,
  onRename: () -> Unit,
  onDelete: () -> Unit,
) {
  val palette = SrtTheme.palette
  val state = TaskState.fromWire(project.taskState)
  val sizeText = remember(project.sourceSizeBytes) { formatBytes(project.sourceSizeBytes) }

  SrtSurfaceCard(
    modifier = Modifier.clickable(onClick = onOpen).testTag("project_card_${project.id}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = project.name,
        style = MaterialTheme.typography.titleMedium,
        color = palette.textMain,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Spacer(Modifier.width(8.dp))
      StatusPill(
        text = taskStateLabel(state),
        color =
          when (state) {
            TaskState.COMPLETED, TaskState.AWAITING_TRANSLATION_CHOICE -> palette.success
            TaskState.CANCELLED -> palette.textSecondary
            else -> palette.accentSoft
          },
      )
    }

    Spacer(Modifier.height(6.dp))
    Text(
      text = project.sourceFileName,
      style = MaterialTheme.typography.bodySmall,
      color = palette.textSecondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )

    Spacer(Modifier.height(8.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (sizeText.isNotEmpty()) {
        Text(sizeText, style = MaterialTheme.typography.labelMedium, color = palette.accentSoft)
      }
      if (project.durationMs > 0L) {
        Text(SubtitleTime.formatCompactDuration(project.durationMs), style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
      }
      if (project.cueCount > 0) {
        Text(
          stringResource(R.string.workflow_cues_count, project.cueCount),
          style = MaterialTheme.typography.labelSmall,
          color = palette.textSecondary,
        )
      }
      if (translationCount > 0) {
        Text("+$translationCount", style = MaterialTheme.typography.labelMedium, color = palette.success)
      }
    }

    Spacer(Modifier.height(6.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(formattedDate, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
      Row {
        IconButton(onClick = onRename, modifier = Modifier.testTag("project_rename_${project.id}")) {
          Icon(
            Icons.Rounded.DriveFileRenameOutline,
            contentDescription = stringResource(R.string.action_rename),
            tint = palette.accentSoft,
            modifier = Modifier.size(20.dp),
          )
        }
        IconButton(onClick = onDelete, modifier = Modifier.testTag("project_delete_${project.id}")) {
          Icon(
            Icons.Rounded.DeleteOutline,
            contentDescription = stringResource(R.string.action_delete),
            tint = palette.error,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun RenameProjectDialog(
  initialName: String,
  onConfirm: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val palette = SrtTheme.palette
  var name by remember(initialName) { mutableStateOf(initialName) }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = palette.cardPrimary,
    title = { Text(stringResource(R.string.dialog_rename_title), color = palette.textMain) },
    text = {
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        singleLine = true,
        label = { Text(stringResource(R.string.dialog_rename_label)) },
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.border,
            focusedTextColor = palette.textMain,
            unfocusedTextColor = palette.textMain,
            focusedContainerColor = palette.surfaceInner,
            unfocusedContainerColor = palette.surfaceInner,
          ),
        modifier = Modifier.fillMaxWidth().testTag("rename_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = { if (name.isNotBlank()) onConfirm(name) },
        enabled = name.isNotBlank(),
        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
        modifier = Modifier.testTag("rename_confirm_button"),
      ) {
        Text(stringResource(R.string.action_save))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.action_cancel), color = palette.textSecondary)
      }
    },
  )
}

@Composable
fun taskStateLabel(state: TaskState): String =
  when (state) {
    TaskState.QUEUED -> stringResource(R.string.state_queued)
    TaskState.EXTRACTING -> stringResource(R.string.state_extracting)
    TaskState.CHUNKING -> stringResource(R.string.state_chunking)
    TaskState.TRANSCRIBING -> stringResource(R.string.state_transcribing)
    TaskState.MERGING -> stringResource(R.string.state_merging)
    TaskState.VALIDATING -> stringResource(R.string.state_validating)
    TaskState.SAVING_ORIGINAL_SRT -> stringResource(R.string.state_saving_original_srt)
    TaskState.AWAITING_TRANSLATION_CHOICE -> stringResource(R.string.state_awaiting_translation_choice)
    TaskState.SELECTING_LANGUAGES -> stringResource(R.string.state_selecting_languages)
    TaskState.TRANSLATING -> stringResource(R.string.state_translating)
    TaskState.SAVING_TRANSLATION -> stringResource(R.string.state_saving_translation)
    TaskState.COMPLETED -> stringResource(R.string.state_completed)
    TaskState.PAUSED -> stringResource(R.string.state_paused)
    TaskState.RETRYABLE_FAILURE -> stringResource(R.string.state_retryable_failure)
    TaskState.CANCELLED -> stringResource(R.string.state_cancelled)
  }

fun formatBytes(bytes: Long): String {
  if (bytes <= 0L) return ""
  val kb = 1024.0
  val mb = kb * 1024.0
  val gb = mb * 1024.0
  return when {
    bytes >= gb -> "%.1f GB".format(bytes / gb)
    bytes >= mb -> "%.1f MB".format(bytes / mb)
    bytes >= kb -> "%.0f KB".format(bytes / kb)
    else -> "$bytes B"
  }
}
