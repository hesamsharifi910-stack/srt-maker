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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hesamiq.srtmaker.R
import com.hesamiq.srtmaker.core.model.SupportedLanguages
import com.hesamiq.srtmaker.core.model.TaskState
import com.hesamiq.srtmaker.core.model.TrackStatus
import com.hesamiq.srtmaker.data.local.ProjectEntity
import com.hesamiq.srtmaker.data.local.TranslationBatchEntity
import com.hesamiq.srtmaker.data.local.TranslationTrackEntity
import com.hesamiq.srtmaker.ui.components.SegmentedProgressBar
import com.hesamiq.srtmaker.ui.components.SrtSurfaceCard
import com.hesamiq.srtmaker.ui.components.StatusPill
import com.hesamiq.srtmaker.ui.theme.SrtTheme

@Composable
fun TranslationLanguageSelectionScreen(
  project: ProjectEntity?,
  existingCompletedCodes: Set<String>,
  onBack: () -> Unit,
  onStartTranslation: (List<String>) -> Unit,
) {
  val palette = SrtTheme.palette
  val selected = remember { mutableStateListOf<String>() }
  val sourceCode = project?.detectedLanguageCode?.lowercase()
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
        IconButton(onClick = onBack, modifier = Modifier.testTag("translate_select_back")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = palette.textMain)
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.translate_select_title),
            style = MaterialTheme.typography.titleMedium,
            color = palette.textMain,
          )
          Text(
            text = project?.name.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = palette.accentSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        Text(
          text = stringResource(R.string.translate_select_subtitle),
          style = MaterialTheme.typography.bodyMedium,
          color = palette.textSecondary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
          text = stringResource(R.string.translate_best_effort_note),
          style = MaterialTheme.typography.labelSmall,
          color = palette.warning.copy(alpha = 0.95f),
        )
      }

      Spacer(Modifier.height(12.dp))

      LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
      ) {
        items(SupportedLanguages.catalog, key = { it.code }, contentType = { "lang_tile" }) { lang ->
          val isSource = sourceCode != null && lang.code.equals(sourceCode, ignoreCase = true)
          val alreadyDone = lang.code in existingCompletedCodes
          val isChecked = lang.code in selected
          val enabled = !isSource

          Surface(
            modifier =
              Modifier.fillMaxWidth()
                .height(68.dp)
                .clickable(enabled = enabled) {
                  if (isChecked) selected.remove(lang.code) else selected.add(lang.code)
                }
                .testTag("lang_option_${lang.code}"),
            shape = RoundedCornerShape(16.dp),
            color =
              when {
                isChecked -> palette.accent.copy(alpha = 0.16f)
                isSource -> palette.surfaceInner.copy(alpha = 0.45f)
                else -> palette.cardPrimary
              },
            border =
              BorderStroke(
                width = if (isChecked) 1.5.dp else 1.dp,
                color =
                  when {
                    isChecked -> palette.accent
                    alreadyDone -> palette.success.copy(alpha = 0.6f)
                    else -> palette.border
                  },
              ),
          ) {
            Row(
              modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = lang.nativeName,
                  style = MaterialTheme.typography.titleSmall,
                  color = if (isSource) palette.textSecondary else palette.textMain,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = lang.englishName,
                  style = MaterialTheme.typography.labelSmall,
                  color = palette.textSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              when {
                isSource -> StatusPill(stringResource(R.string.translate_source_badge), palette.textSecondary)
                isChecked -> Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                alreadyDone -> Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = palette.success, modifier = Modifier.size(18.dp))
              }
            }
          }
        }
      }

      Surface(
        color = palette.cardPrimary,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Box(modifier = Modifier.padding(16.dp)) {
          Button(
            onClick = { onStartTranslation(selected.toList()) },
            enabled = selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("translate_start_button"),
            shape = RoundedCornerShape(14.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = palette.onAccent,
                disabledContainerColor = palette.surfaceInner,
                disabledContentColor = palette.textSecondary,
              ),
          ) {
            Text(
              if (selected.isEmpty()) stringResource(R.string.translate_start_button_empty)
              else stringResource(R.string.translate_start_button, selected.size)
            )
          }
        }
      }
    }
  }
}

@Composable
fun TranslationProgressScreen(
  project: ProjectEntity?,
  tracks: List<TranslationTrackEntity>,
  batches: List<TranslationBatchEntity>,
  onBack: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onRetryLanguage: (String) -> Unit,
  onOpenProject: () -> Unit,
) {
  val palette = SrtTheme.palette
  val taskState = project?.let { TaskState.fromWire(it.taskState) } ?: TaskState.TRANSLATING
  val hasActiveTrack =
    remember(tracks) {
      tracks.any {
        val ts = TrackStatus.fromWire(it.status)
        ts == TrackStatus.TRANSLATING || ts == TrackStatus.QUEUED
      }
    }
  val isRunning = taskState.isActiveWork || hasActiveTrack
  val allFinished =
    remember(tracks) {
      tracks.isNotEmpty() &&
        tracks.all { it.status == TrackStatus.COMPLETED.wireName || it.status == TrackStatus.FAILED.wireName }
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
        IconButton(onClick = onBack, modifier = Modifier.testTag("translate_progress_back")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = palette.textMain)
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.translate_progress_title),
            style = MaterialTheme.typography.titleMedium,
            color = palette.textMain,
          )
          Text(
            text = project?.name.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = palette.accentSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      LazyColumn(
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item(key = "header_note", contentType = "note") {
          Text(
            text = stringResource(R.string.translate_progress_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary,
          )
        }

        items(tracks, key = { it.id }, contentType = { "track_card" }) { track ->
          val st = TrackStatus.fromWire(track.status)
          val failedIndices =
            remember(batches, track.id) {
              batches
                .filter { it.trackId == track.id }
                .sortedBy { it.batchIndex }
                .mapIndexedNotNull { idx, b -> if (b.status == "failed") idx else null }
                .toSet()
            }
          val color =
            when (st) {
              TrackStatus.COMPLETED -> palette.success
              TrackStatus.TRANSLATING -> palette.accent
              TrackStatus.PAUSED -> palette.warning
              TrackStatus.FAILED -> palette.error
              TrackStatus.QUEUED -> palette.textSecondary
            }

          SrtSurfaceCard(borderColor = color.copy(alpha = 0.65f)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(track.languageName, style = MaterialTheme.typography.titleMedium, color = palette.textMain)
                if (!track.outputFileName.isNullOrBlank()) {
                  Text(track.outputFileName, style = MaterialTheme.typography.labelSmall, color = palette.success)
                }
              }
              StatusPill(text = trackStatusLabel(st), color = color)
            }
            Spacer(Modifier.height(10.dp))
            SegmentedProgressBar(
              completed = track.completedBatches,
              total = track.totalBatches.coerceAtLeast(1),
              activeIndex = if (st == TrackStatus.TRANSLATING) track.completedBatches else -1,
              failedIndices = failedIndices,
            )
            Spacer(Modifier.height(6.dp))
            Text(
              text = stringResource(R.string.home_batch_progress, track.completedBatches, track.totalBatches),
              style = MaterialTheme.typography.labelMedium,
              color = palette.textSecondary,
            )
            if (st == TrackStatus.FAILED) {
              Spacer(Modifier.height(8.dp))
              Text(
                text = track.errorMessage ?: stringResource(R.string.translate_language_failed),
                style = MaterialTheme.typography.bodySmall,
                color = palette.error,
              )
              Spacer(Modifier.height(8.dp))
              OutlinedButton(
                onClick = { onRetryLanguage(track.languageCode) },
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("retry_lang_${track.languageCode}"),
                border = BorderStroke(1.dp, palette.error),
              ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = palette.error, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_retry), color = palette.error)
              }
            }
          }
        }
      }

      Surface(
        color = palette.cardPrimary,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (!allFinished) {
            if (isRunning) {
              Button(
                onClick = onPause,
                modifier = Modifier.weight(1f).height(48.dp).testTag("translate_pause_button"),
                colors = ButtonDefaults.buttonColors(containerColor = palette.warning, contentColor = palette.bgDeep),
                shape = RoundedCornerShape(14.dp),
              ) {
                Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_pause))
              }
            } else {
              Button(
                onClick = onResume,
                modifier = Modifier.weight(1f).height(48.dp).testTag("translate_resume_button"),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                shape = RoundedCornerShape(14.dp),
              ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_resume))
              }
            }
          }
          Button(
            onClick = onOpenProject,
            modifier = Modifier.weight(1f).height(48.dp).testTag("translate_open_project_button"),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = if (allFinished) palette.accent else palette.surfaceInner,
                contentColor = if (allFinished) palette.onAccent else palette.textMain,
              ),
            shape = RoundedCornerShape(14.dp),
          ) {
            Text(stringResource(R.string.translate_done_button))
          }
        }
      }
    }
  }
}

@Composable
private fun trackStatusLabel(status: TrackStatus): String =
  when (status) {
    TrackStatus.QUEUED -> stringResource(R.string.track_status_queued)
    TrackStatus.TRANSLATING -> stringResource(R.string.track_status_translating)
    TrackStatus.PAUSED -> stringResource(R.string.track_status_paused)
    TrackStatus.COMPLETED -> stringResource(R.string.track_status_completed)
    TrackStatus.FAILED -> stringResource(R.string.track_status_failed)
  }
