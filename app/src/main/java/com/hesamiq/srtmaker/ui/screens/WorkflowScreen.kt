package com.hesamiq.srtmaker.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hesamiq.srtmaker.R
import com.hesamiq.srtmaker.core.engine.SubtitleTime
import com.hesamiq.srtmaker.core.model.ChunkStatus
import com.hesamiq.srtmaker.core.model.TaskState
import com.hesamiq.srtmaker.data.local.AudioChunkEntity
import com.hesamiq.srtmaker.data.local.ProjectEntity
import com.hesamiq.srtmaker.ui.components.SectionHeader
import com.hesamiq.srtmaker.ui.components.SegmentedProgressBar
import com.hesamiq.srtmaker.ui.components.SrtConfirmationDialog
import com.hesamiq.srtmaker.ui.components.SrtSurfaceCard
import com.hesamiq.srtmaker.ui.components.StatusPill
import com.hesamiq.srtmaker.ui.theme.SrtTheme

@Composable
fun WorkflowScreen(
  project: ProjectEntity?,
  chunks: List<AudioChunkEntity>,
  extractionProgress: Float,
  onBack: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onCancel: () -> Unit,
  onDeclineTranslation: () -> Unit,
  onAcceptTranslation: () -> Unit,
  onOpenProjectDetails: () -> Unit,
) {
  val palette = SrtTheme.palette
  var showCancelDialog by remember { mutableStateOf(false) }

  if (project == null) {
    Box(
      modifier = Modifier.fillMaxSize().background(palette.bgDeep),
      contentAlignment = Alignment.Center,
    ) {
      Text(stringResource(R.string.state_queued), color = palette.textSecondary)
    }
    return
  }

  val taskState = TaskState.fromWire(project.taskState)
  val isExtracting = taskState == TaskState.QUEUED || taskState == TaskState.EXTRACTING || taskState == TaskState.CHUNKING
  val isOriginalReady =
    taskState == TaskState.AWAITING_TRANSLATION_CHOICE || taskState == TaskState.COMPLETED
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
        IconButton(onClick = onBack, modifier = Modifier.testTag("workflow_back_button")) {
          Icon(
            Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = stringResource(R.string.action_back),
            tint = palette.textMain,
          )
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
          Text(
            text = project.name,
            style = MaterialTheme.typography.titleMedium,
            color = palette.textMain,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = taskStateLabel(taskState),
            style = MaterialTheme.typography.labelSmall,
            color = if (taskState == TaskState.RETRYABLE_FAILURE) palette.error else palette.accentSoft,
          )
        }
        StatusPill(
          text =
            if (isOriginalReady) stringResource(R.string.chunk_completed)
            else stringResource(R.string.workflow_local_badge),
          color = if (isOriginalReady) palette.success else palette.accent,
        )
        Spacer(Modifier.width(8.dp))
      }

      AnimatedContent(
        targetState = if (isOriginalReady) "complete" else if (isExtracting) "extract" else "chunks",
        transitionSpec = {
          (slideInVertically(tween(340)) { it / 3 } + fadeIn(tween(260))) togetherWith
            (slideOutVertically(tween(280)) { -it / 3 } + fadeOut(tween(200)))
        },
        modifier = Modifier.weight(1f).fillMaxWidth(),
        label = "workflow_stage_transition",
      ) { stage ->
        when (stage) {
          "extract" -> ExtractionStagePanel(project = project, progress = extractionProgress)
          "complete" ->
            OriginalSrtCompletePanel(
              project = project,
              onDeclineTranslation = onDeclineTranslation,
              onAcceptTranslation = onAcceptTranslation,
              onViewOriginalSrt = onOpenProjectDetails,
            )
          else -> ChunksTranscriptionPanel(project = project, chunks = chunks)
        }
      }

      if (!isOriginalReady) {
        Surface(
          color = palette.cardPrimary,
          border = BorderStroke(1.dp, palette.border),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
              onClick = { showCancelDialog = true },
              modifier = Modifier.weight(1f).height(48.dp).testTag("workflow_cancel_button"),
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, palette.error.copy(alpha = 0.7f)),
            ) {
              Text(stringResource(R.string.action_cancel), color = palette.error)
            }
            if (taskState.isActiveWork) {
              Button(
                onClick = onPause,
                modifier = Modifier.weight(1f).height(48.dp).testTag("workflow_pause_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.warning, contentColor = palette.bgDeep),
              ) {
                Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_pause))
              }
            } else {
              Button(
                onClick = onResume,
                modifier = Modifier.weight(1f).height(48.dp).testTag("workflow_resume_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
              ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                  if (taskState == TaskState.RETRYABLE_FAILURE) stringResource(R.string.action_retry)
                  else stringResource(R.string.action_resume)
                )
              }
            }
          }
        }
      }
    }
  }

  if (showCancelDialog) {
    SrtConfirmationDialog(
      title = stringResource(R.string.workflow_cancel_confirm_title),
      body = stringResource(R.string.workflow_cancel_confirm_body),
      confirmLabel = stringResource(R.string.action_confirm),
      cancelLabel = stringResource(R.string.action_back),
      isDestructive = true,
      onConfirm = {
        showCancelDialog = false
        onCancel()
      },
      onDismiss = { showCancelDialog = false },
    )
  }
}

@Composable
private fun ExtractionStagePanel(
  project: ProjectEntity,
  progress: Float,
) {
  val palette = SrtTheme.palette
  val infinite = rememberInfiniteTransition(label = "wave")
  val phase by
    infinite.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(tween(1_200, easing = LinearEasing), RepeatMode.Reverse),
      label = "wave_phase",
    )

  Column(
    modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    SrtSurfaceCard(borderColor = palette.accent.copy(alpha = 0.6f)) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.height(54.dp),
        ) {
          val heights = listOf(0.4f, 0.9f, 0.55f, 1f, 0.7f, 0.45f, 0.85f)
          heights.forEachIndexed { idx, base ->
            val pulse = ((phase + idx * 0.17f) % 1f)
            val factor = 0.35f + (base * (0.4f + pulse * 0.6f)).coerceAtMost(1f)
            Box(
              modifier =
                Modifier.width(7.dp)
                  .height((50f * factor).dp)
                  .clip(RoundedCornerShape(4.dp))
                  .background(if (idx % 2 == 0) palette.accent else palette.accentSoft)
            )
          }
        }
        Spacer(Modifier.height(18.dp))
        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = palette.accentSoft, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(8.dp))
        Text(
          text = stringResource(R.string.workflow_extraction_title),
          style = MaterialTheme.typography.headlineSmall,
          color = palette.textMain,
        )
        Spacer(Modifier.height(8.dp))
        Text(
          text = stringResource(R.string.workflow_extraction_subtitle),
          style = MaterialTheme.typography.bodySmall,
          color = palette.textSecondary,
        )
        Spacer(Modifier.height(18.dp))
        LinearProgressIndicator(
          progress = { progress.coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
          color = palette.accent,
          trackColor = palette.surfaceInner,
        )
        Spacer(Modifier.height(8.dp))
        Text(
          text = project.sourceFileName,
          style = MaterialTheme.typography.labelMedium,
          color = palette.accentSoft,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun ChunksTranscriptionPanel(
  project: ProjectEntity,
  chunks: List<AudioChunkEntity>,
) {
  val palette = SrtTheme.palette
  val completed = remember(chunks) { chunks.count { it.status == ChunkStatus.COMPLETED.wireName } }
  val activeIdx =
    remember(chunks) {
      chunks.indexOfFirst {
        val s = ChunkStatus.fromWire(it.status)
        s == ChunkStatus.UPLOADING || s == ChunkStatus.PROCESSING || s == ChunkStatus.RETRYING
      }
    }
  val failedSet =
    remember(chunks) {
      chunks.mapIndexedNotNull { idx, c -> if (c.status == ChunkStatus.FAILED.wireName) idx else null }.toSet()
    }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item(key = "privacy_and_progress", contentType = "summary") {
      SrtSurfaceCard(borderColor = palette.border) {
        Text(
          text = stringResource(R.string.workflow_privacy_active, "Google Gemini"),
          style = MaterialTheme.typography.bodySmall,
          color = palette.accentSoft,
        )
        Spacer(Modifier.height(10.dp))
        SegmentedProgressBar(
          completed = completed,
          total = chunks.size.coerceAtLeast(project.totalChunks),
          activeIndex = activeIdx,
          failedIndices = failedSet,
        )
        Spacer(Modifier.height(8.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = stringResource(R.string.home_chunk_progress, completed, chunks.size.coerceAtLeast(project.totalChunks)),
            style = MaterialTheme.typography.labelMedium,
            color = palette.textMain,
          )
          Text(
            text = project.transcriptionModelId.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(Modifier.height(4.dp))
        Text(
          text = stringResource(R.string.workflow_chunk_timing_note),
          style = MaterialTheme.typography.labelSmall,
          color = palette.textSecondary,
        )
        if (!project.lastErrorMessage.isNullOrBlank()) {
          Spacer(Modifier.height(8.dp))
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = palette.error, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
              text = project.lastErrorMessage,
              style = MaterialTheme.typography.bodySmall,
              color = palette.error,
            )
          }
        }
      }
    }

    item(key = "chunks_header", contentType = "section_header") {
      SectionHeader(
        title = stringResource(R.string.workflow_audio_chunks_title),
        trailingCount = "$completed/${chunks.size}",
      )
    }

    items(chunks, key = { it.id }, contentType = { "chunk_card" }) { chunk ->
      val status = ChunkStatus.fromWire(chunk.status)
      val color =
        when (status) {
          ChunkStatus.COMPLETED -> palette.success
          ChunkStatus.UPLOADING, ChunkStatus.PROCESSING -> palette.accent
          ChunkStatus.RETRYING, ChunkStatus.PAUSED -> palette.warning
          ChunkStatus.FAILED -> palette.error
          ChunkStatus.WAITING -> palette.textSecondary
        }
      SrtSurfaceCard(borderColor = if (status == ChunkStatus.COMPLETED) palette.success.copy(alpha = 0.55f) else palette.border) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.chunk_label, chunk.chunkIndex + 1),
              style = MaterialTheme.typography.titleSmall,
              color = palette.textMain,
            )
            Spacer(Modifier.height(2.dp))
            Text(
              text = "${SubtitleTime.formatCompactDuration(chunk.startOffsetMs)} → ${SubtitleTime.formatCompactDuration(chunk.endOffsetMs)} · ${formatBytes(chunk.byteSize)}",
              style = MaterialTheme.typography.labelMedium,
              color = palette.textSecondary,
            )
          }
          StatusPill(text = chunkStatusLabel(status), color = color)
        }
        AnimatedVisibility(visible = !chunk.errorMessage.isNullOrBlank()) {
          Text(
            text = chunk.errorMessage.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = palette.error,
            modifier = Modifier.padding(top = 6.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun OriginalSrtCompletePanel(
  project: ProjectEntity,
  onDeclineTranslation: () -> Unit,
  onAcceptTranslation: () -> Unit,
  onViewOriginalSrt: () -> Unit,
) {
  val palette = SrtTheme.palette
  Column(
    modifier = Modifier.fillMaxSize().padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    SrtSurfaceCard(borderColor = palette.success.copy(alpha = 0.75f)) {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(
          imageVector = Icons.Rounded.CheckCircle,
          contentDescription = null,
          tint = palette.success,
          modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
          text = stringResource(R.string.complete_title),
          style = MaterialTheme.typography.headlineSmall,
          color = palette.textMain,
        )
        Spacer(Modifier.height(6.dp))
        Text(
          text = stringResource(R.string.complete_subtitle),
          style = MaterialTheme.typography.bodySmall,
          color = palette.textSecondary,
        )
        Spacer(Modifier.height(14.dp))
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(palette.surfaceInner)
              .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          CompleteInfoRow(stringResource(R.string.complete_file_label), project.originalSrtFileName ?: "original.srt")
          CompleteInfoRow(stringResource(R.string.complete_cues_label), project.cueCount.toString())
          CompleteInfoRow(
            stringResource(R.string.complete_detected_lang_label),
            project.detectedLanguage ?: stringResource(R.string.complete_unknown_lang),
          )
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
          onClick = onViewOriginalSrt,
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("complete_view_srt_button"),
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, palette.border),
        ) {
          Text(stringResource(R.string.complete_view_srt), color = palette.accentSoft)
        }
      }
    }

    SrtSurfaceCard(borderColor = palette.accent.copy(alpha = 0.65f)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Translate, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(
          text = stringResource(R.string.complete_translate_prompt_title),
          style = MaterialTheme.typography.titleMedium,
          color = palette.textMain,
        )
      }
      Spacer(Modifier.height(6.dp))
      Text(
        text = stringResource(R.string.complete_translate_prompt_body),
        style = MaterialTheme.typography.bodySmall,
        color = palette.textSecondary,
      )
      Spacer(Modifier.height(14.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = onDeclineTranslation,
          modifier = Modifier.weight(1f).height(48.dp).testTag("translate_prompt_no"),
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, palette.border),
        ) {
          Text(stringResource(R.string.action_no), color = palette.textSecondary)
        }
        Button(
          onClick = onAcceptTranslation,
          modifier = Modifier.weight(1f).height(48.dp).testTag("translate_prompt_yes"),
          shape = RoundedCornerShape(14.dp),
          colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
        ) {
          Text(stringResource(R.string.action_yes))
        }
      }
    }
  }
}

@Composable
private fun CompleteInfoRow(label: String, value: String) {
  val palette = SrtTheme.palette
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
    Text(value, style = MaterialTheme.typography.labelMedium, color = palette.textMain)
  }
}

@Composable
private fun chunkStatusLabel(status: ChunkStatus): String =
  when (status) {
    ChunkStatus.WAITING -> stringResource(R.string.chunk_waiting)
    ChunkStatus.UPLOADING -> stringResource(R.string.chunk_uploading)
    ChunkStatus.PROCESSING -> stringResource(R.string.chunk_processing)
    ChunkStatus.COMPLETED -> stringResource(R.string.chunk_completed)
    ChunkStatus.RETRYING -> stringResource(R.string.chunk_retrying)
    ChunkStatus.PAUSED -> stringResource(R.string.chunk_paused)
    ChunkStatus.FAILED -> stringResource(R.string.chunk_failed)
  }
