package com.hesamiq.srtmaker.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hesamiq.srtmaker.ui.theme.SrtTheme

enum class ApiConfigStatus {
  UNCONFIGURED_OR_FAILED,
  NEEDS_MODELS,
  READY,
}

@Composable
fun SrtSurfaceCard(
  modifier: Modifier = Modifier,
  borderColor: Color = SrtTheme.palette.border,
  containerColor: Color = SrtTheme.palette.cardPrimary,
  content: @Composable ColumnScope.() -> Unit,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(18.dp),
    color = containerColor,
    border = BorderStroke(1.dp, borderColor),
    tonalElevation = if (SrtTheme.palette.isLight) 1.dp else 2.dp,
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      content = content,
    )
  }
}

@Composable
fun TopIconControl(
  icon: ImageVector,
  contentDesc: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  borderColor: Color = SrtTheme.palette.border,
  iconTint: Color = SrtTheme.palette.accentSoft,
  iconRotation: Float = 0f,
  showGlowDot: Boolean = false,
  tag: String = "",
) {
  val palette = SrtTheme.palette
  val animatedBorder by animateColorAsState(borderColor, tween(220), label = "border")
  val animatedTint by animateColorAsState(iconTint, tween(220), label = "tint")
  val animatedRotation by
    animateFloatAsState(
      targetValue = iconRotation,
      animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
      label = "icon_rotation",
    )

  Box(
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .size(width = 52.dp, height = 48.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(palette.cardPrimary)
        .border(1.5.dp, animatedBorder, RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
        .semantics { contentDescription = contentDesc }
        .then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = animatedTint,
      modifier = Modifier.size(22.dp).rotate(animatedRotation),
    )
    if (showGlowDot) {
      Box(
        modifier =
          Modifier.align(Alignment.TopEnd)
            .padding(7.dp)
            .size(7.dp)
            .clip(CircleShape)
            .background(animatedBorder)
      )
    }
  }
}

@Composable
fun ApiConfigStatus.statusColor(): Color {
  val palette = SrtTheme.palette
  return when (this) {
    ApiConfigStatus.UNCONFIGURED_OR_FAILED -> palette.error
    ApiConfigStatus.NEEDS_MODELS -> palette.warning
    ApiConfigStatus.READY -> palette.success
  }
}

@Composable
fun SegmentedProgressBar(
  completed: Int,
  total: Int,
  modifier: Modifier = Modifier,
  activeIndex: Int = -1,
  failedIndices: Set<Int> = emptySet(),
  accentColor: Color = SrtTheme.palette.accent,
) {
  val palette = SrtTheme.palette
  val safeTotal = total.coerceAtLeast(1)
  val displayCount = safeTotal.coerceAtMost(40)
  Row(
    modifier = modifier.fillMaxWidth().height(8.dp),
    horizontalArrangement = Arrangement.spacedBy(3.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    for (i in 0 until displayCount) {
      val mappedStart = (i * safeTotal) / displayCount
      val isCompleted =
        if (total <= 0) false
        else if (displayCount == safeTotal) i < completed
        else mappedStart < completed
      val isFailed = failedIndices.contains(i)
      val isActive = i == activeIndex && !isCompleted && !isFailed
      val segmentColor by
        animateColorAsState(
          targetValue =
            when {
              isFailed -> palette.error
              isCompleted -> palette.success
              isActive -> accentColor
              else -> palette.surfaceInner
            },
          animationSpec = tween(200),
          label = "segment_$i",
        )
      Box(
        modifier =
          Modifier.weight(1f)
            .height(if (isActive) 8.dp else 6.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(segmentColor)
      )
    }
  }
}

@Composable
fun StatusPill(
  text: String,
  color: Color,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier =
      modifier
        .clip(RoundedCornerShape(999.dp))
        .background(color.copy(alpha = 0.14f))
        .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
        .padding(horizontal = 10.dp, vertical = 4.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = color,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun DeepAtmosphereBackground(
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val palette = SrtTheme.palette
  Box(
    modifier =
      modifier.background(
        Brush.verticalGradient(
          colors = listOf(palette.bgTopGlow, palette.bgDeep, palette.bgDeep),
        )
      )
  ) {
    Column(content = content)
  }
}

@Composable
fun SrtConfirmationDialog(
  title: String,
  body: String,
  confirmLabel: String,
  cancelLabel: String,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
  isDestructive: Boolean = false,
) {
  val palette = SrtTheme.palette
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = palette.cardPrimary,
    titleContentColor = palette.textMain,
    textContentColor = palette.textSecondary,
    title = { Text(text = title, style = MaterialTheme.typography.headlineSmall) },
    text = { Text(text = body, style = MaterialTheme.typography.bodyMedium) },
    confirmButton = {
      Button(
        onClick = onConfirm,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = if (isDestructive) palette.error else palette.accent,
            contentColor = if (isDestructive) Color.White else palette.onAccent,
          ),
        modifier = Modifier.testTag("dialog_confirm_button"),
      ) {
        Text(confirmLabel)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("dialog_cancel_button"),
      ) {
        Text(cancelLabel, color = palette.textSecondary)
      }
    },
  )
}

@Composable
fun SectionHeader(
  title: String,
  trailingCount: String? = null,
  modifier: Modifier = Modifier,
) {
  val palette = SrtTheme.palette
  Row(
    modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleSmall,
      color = palette.accentSoft,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (trailingCount != null) {
      Spacer(Modifier.width(8.dp))
      Text(
        text = trailingCount,
        style = MaterialTheme.typography.labelMedium,
        color = palette.textSecondary,
      )
    }
  }
}
