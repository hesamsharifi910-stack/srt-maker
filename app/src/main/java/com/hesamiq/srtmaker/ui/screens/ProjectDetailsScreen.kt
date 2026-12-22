package com.hesamiq.srtmaker.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Translate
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.hesamiq.srtmaker.R
import com.hesamiq.srtmaker.core.engine.SubtitleTime
import com.hesamiq.srtmaker.core.model.SupportedLanguages
import com.hesamiq.srtmaker.core.model.TrackStatus
import com.hesamiq.srtmaker.data.local.ProjectEntity
import com.hesamiq.srtmaker.data.local.SubtitleCueEntity
import com.hesamiq.srtmaker.data.local.TranslationTrackEntity
import com.hesamiq.srtmaker.ui.components.SegmentedProgressBar
import com.hesamiq.srtmaker.ui.components.SrtSurfaceCard
import com.hesamiq.srtmaker.ui.theme.SrtTheme

@Composable
fun ProjectDetailsScreen(
  project: ProjectEntity?,
  tracks: List<TranslationTrackEntity>,
  activeTrackCode: String,
  cues: List<SubtitleCueEntity>,
  onSelectTrack: (String) -> Unit,
  onBack: () -> Unit,
  onAddTranslation: () -> Unit,
  onOpenTranslationProgress: () -> Unit,
  onShareTrack: (String) -> Unit,
  onExportTrack: (String) -> Unit,
  onSaveEditedCue: (
    cueId: String,
    startText: String,
    endText: String,
    newText: String,
    onResult: (Boolean, String?) -> Unit,
  ) -> Unit,
) {
  val palette = SrtTheme.palette
  var editingCue by remember { mutableStateOf<SubtitleCueEntity?>(null) }
  val trackIsRtl =
    remember(activeTrackCode, project?.detectedLanguageCode) {
      val code =
        if (activeTrackCode == "original") project?.detectedLanguageCode else activeTrackCode
      SupportedLanguages.findByCodeOrName(code)?.isRtl == true
    }
  val completedTracks =
    remember(tracks) { tracks.filter { it.status == "completed" } }
  val activeTranslationTrack =
    remember(tracks) {
      tracks.firstOrNull { it.status == TrackStatus.TRANSLATING.wireName }
        ?: tracks.firstOrNull { it.status == TrackStatus.QUEUED.wireName }
        ?: tracks.firstOrNull { it.status == TrackStatus.PAUSED.wireName }
    }
  val bgBrush =
    remember(palette.bgTopGlow, palette.bgDeep) {
      Brush.verticalGradient(listOf(palette.bgTopGlow, palette.bgDeep, palette.bgDeep))
    }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(bgBrush)
        .windowInsetsPadding(WindowInsets.safeDrawing),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(modifier = Modifier.fillMaxSize().widthIn(max = 600.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("details_back_button")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = palette.textMain)
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = project?.name ?: stringResource(R.string.project_details_title),
            style = MaterialTheme.typography.titleMedium,
            color = palette.textMain,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = stringResource(R.string.workflow_cues_count, cues.size),
            style = MaterialTheme.typography.labelSmall,
            color = palette.accentSoft,
          )
        }
        IconButton(
          onClick = { onShareTrack(activeTrackCode) },
          modifier = Modifier.testTag("details_share_button"),
        ) {
          Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share), tint = palette.accentSoft)
        }
        IconButton(
          onClick = { onExportTrack(activeTrackCode) },
          modifier = Modifier.testTag("details_export_button"),
        ) {
          Icon(Icons.Rounded.FileDownload, contentDescription = stringResource(R.string.action_export), tint = palette.accent)
        }
      }

      LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        item(key = "orig_chip", contentType = "track_chip") {
          TrackChip(
            label = stringResource(R.string.project_original_track),
            selected = activeTrackCode == "original",
            onClick = { onSelectTrack("original") },
            tag = "track_chip_original",
          )
        }
        items(completedTracks, key = { it.id }, contentType = { "track_chip" }) { track ->
          TrackChip(
            label = track.languageName,
            selected = activeTrackCode == track.languageCode,
            onClick = { onSelectTrack(track.languageCode) },
            tag = "track_chip_${track.languageCode}",
          )
        }
        item(key = "add_tr_chip", contentType = "action_chip") {
          Surface(
            modifier =
              Modifier.height(48.dp)
                .clickable(onClick = onAddTranslation)
                .testTag("details_add_translation_chip"),
            shape = RoundedCornerShape(14.dp),
            color = palette.surfaceInner,
            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.65f)),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Rounded.Translate, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.project_add_translation), style = MaterialTheme.typography.labelLarge, color = palette.accent)
            }
          }
        }
      }

      if (activeTranslationTrack != null) {
        val isTrackRunning = activeTranslationTrack.status != TrackStatus.PAUSED.wireName
        Surface(
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 6.dp)
              .clickable(onClick = onOpenTranslationProgress)
              .testTag("details_translation_progress_banner"),
          shape = RoundedCornerShape(14.dp),
          color = palette.accent.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.65f)),
        ) {
          Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Translate, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                  text = stringResource(R.string.project_translation_active_banner, activeTranslationTrack.languageName),
                  style = MaterialTheme.typography.labelLarge,
                  color = palette.textMain,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Spacer(Modifier.width(8.dp))
              Text(
                text = stringResource(R.string.project_translation_view_progress),
                style = MaterialTheme.typography.labelSmall,
                color = palette.accentSoft,
              )
            }
            Spacer(Modifier.height(8.dp))
            SegmentedProgressBar(
              completed = activeTranslationTrack.completedBatches,
              total = activeTranslationTrack.totalBatches.coerceAtLeast(1),
              activeIndex = if (isTrackRunning) activeTranslationTrack.completedBatches else -1,
            )
          }
        }
      }

      if (project != null) {
        Surface(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
          shape = RoundedCornerShape(14.dp),
          color = palette.cardPrimary,
          border = BorderStroke(1.dp, palette.border.copy(alpha = 0.75f)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = project.sourceFileName,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (project.durationMs > 0L) {
                Text(
                  text = "${SubtitleTime.formatCompactDuration(project.durationMs)} · ${formatBytes(project.sourceSizeBytes)}",
                  style = MaterialTheme.typography.labelMedium,
                  color = palette.accentSoft,
                )
              }
            }
            Text(
              text = stringResource(R.string.editor_unsaved_hint),
              style = MaterialTheme.typography.labelSmall,
              color = palette.textSecondary,
              modifier = Modifier.weight(1f).padding(start = 10.dp),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      if (cues.isEmpty()) {
        Box(
          modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(stringResource(R.string.project_no_cues), style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
        }
      } else {
        LazyColumn(
          modifier = Modifier.weight(1f).fillMaxWidth(),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(cues, key = { it.id }, contentType = { "cue_card" }) { cue ->
            val timeRange =
              remember(cue.sequenceNumber, cue.startTimeMs, cue.endTimeMs) {
                "#${cue.sequenceNumber}  ${SubtitleTime.formatSrtMs(cue.startTimeMs)} → ${SubtitleTime.formatSrtMs(cue.endTimeMs)}"
              }
            SrtSurfaceCard(
              borderColor = palette.border.copy(alpha = 0.78f),
              modifier = Modifier.clickable { editingCue = cue }.testTag("cue_card_${cue.sequenceNumber}"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = timeRange,
                  style = MaterialTheme.typography.labelMedium,
                  color = palette.accentSoft,
                )
                IconButton(
                  onClick = { editingCue = cue },
                  modifier = Modifier.testTag("cue_edit_${cue.sequenceNumber}"),
                ) {
                  Icon(
                    Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.editor_cue_title, cue.sequenceNumber),
                    tint = palette.textSecondary,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
              Spacer(Modifier.height(4.dp))
              CompositionLocalProvider(
                LocalLayoutDirection provides (if (trackIsRtl) LayoutDirection.Rtl else LayoutDirection.Ltr)
              ) {
                Text(
                  text = cue.text,
                  style = MaterialTheme.typography.bodyLarge,
                  color = palette.textMain,
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }
          }
        }
      }
    }
  }

  editingCue?.let { cue ->
    CueEditorDialog(
      cue = cue,
      isRtl = trackIsRtl,
      onSave = { startText, endText, newText, onError ->
        onSaveEditedCue(cue.cueId, startText, endText, newText) { ok, errKey ->
          if (ok) {
            editingCue = null
          } else {
            onError(errKey)
          }
        }
      },
      onDismiss = { editingCue = null },
    )
  }
}

@Composable
private fun TrackChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  tag: String,
) {
  val palette = SrtTheme.palette
  Surface(
    modifier = Modifier.height(48.dp).clickable(onClick = onClick).testTag(tag),
    shape = RoundedCornerShape(14.dp),
    color = if (selected) palette.accent.copy(alpha = 0.18f) else palette.cardPrimary,
    border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) palette.accent else palette.border),
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) palette.accentSoft else palette.textSecondary,
      )
    }
  }
}

@Composable
private fun CueEditorDialog(
  cue: SubtitleCueEntity,
  isRtl: Boolean,
  onSave: (String, String, String, (String?) -> Unit) -> Unit,
  onDismiss: () -> Unit,
) {
  val palette = SrtTheme.palette
  var startStr by remember(cue.id) { mutableStateOf(SubtitleTime.formatSrtMs(cue.startTimeMs)) }
  var endStr by remember(cue.id) { mutableStateOf(SubtitleTime.formatSrtMs(cue.endTimeMs)) }
  var text by remember(cue.id) { mutableStateOf(cue.text) }
  var errMsg by remember { mutableStateOf<String?>(null) }

  val invalidTsMsg = stringResource(R.string.editor_invalid_timestamp)
  val endBeforeStartMsg = stringResource(R.string.editor_end_before_start)

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = palette.cardPrimary,
    title = { Text(stringResource(R.string.editor_cue_title, cue.sequenceNumber), color = palette.textMain) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = startStr,
          onValueChange = { startStr = it; errMsg = null },
          singleLine = true,
          label = { Text(stringResource(R.string.editor_start_label)) },
          textStyle = MaterialTheme.typography.labelMedium,
          colors = editorFieldColors(),
          modifier = Modifier.fillMaxWidth().testTag("editor_start_input"),
        )
        OutlinedTextField(
          value = endStr,
          onValueChange = { endStr = it; errMsg = null },
          singleLine = true,
          label = { Text(stringResource(R.string.editor_end_label)) },
          textStyle = MaterialTheme.typography.labelMedium,
          colors = editorFieldColors(),
          modifier = Modifier.fillMaxWidth().testTag("editor_end_input"),
        )
        CompositionLocalProvider(
          LocalLayoutDirection provides (if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr)
        ) {
          OutlinedTextField(
            value = text,
            onValueChange = { text = it; errMsg = null },
            minLines = 3,
            maxLines = 6,
            label = { Text(stringResource(R.string.editor_text_label)) },
            colors = editorFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("editor_text_input"),
          )
        }
        if (errMsg != null) {
          Text(errMsg.orEmpty(), style = MaterialTheme.typography.bodySmall, color = palette.error)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(startStr, endStr, text) { code ->
            errMsg =
              when (code) {
                "invalid_ts" -> invalidTsMsg
                "end_before_start" -> endBeforeStartMsg
                else -> code ?: invalidTsMsg
              }
          }
        },
        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
        modifier = Modifier.testTag("editor_save_button"),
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
private fun editorFieldColors() =
  OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SrtTheme.palette.accent,
    unfocusedBorderColor = SrtTheme.palette.border,
    focusedLabelColor = SrtTheme.palette.accentSoft,
    unfocusedLabelColor = SrtTheme.palette.textSecondary,
    focusedTextColor = SrtTheme.palette.textMain,
    unfocusedTextColor = SrtTheme.palette.textMain,
    focusedContainerColor = SrtTheme.palette.surfaceInner,
    unfocusedContainerColor = SrtTheme.palette.surfaceInner,
  )
