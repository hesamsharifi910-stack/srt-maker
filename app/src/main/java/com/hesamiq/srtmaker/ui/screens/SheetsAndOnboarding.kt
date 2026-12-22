package com.hesamiq.srtmaker.ui.screens

import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.hesamiq.srtmaker.R
import com.hesamiq.srtmaker.data.ai.DiscoveredModel
import com.hesamiq.srtmaker.data.ai.GeminiRestProvider
import com.hesamiq.srtmaker.data.preferences.AppPrefsSnapshot
import com.hesamiq.srtmaker.ui.theme.AppPaletteId
import com.hesamiq.srtmaker.ui.theme.SrtTheme
import com.hesamiq.srtmaker.ui.viewmodel.ApiPanelUiState

@Composable
fun FirstRunFolderDialog(
  onChooseFolder: () -> Unit,
  onSkipForNow: () -> Unit,
) {
  val palette = SrtTheme.palette
  Dialog(onDismissRequest = {}) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = palette.cardPrimary,
      border = BorderStroke(1.dp, palette.border),
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(
          modifier =
            Modifier.size(64.dp)
              .clip(RoundedCornerShape(18.dp))
              .background(palette.surfaceInner)
              .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(18.dp)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.FolderOpen,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(32.dp),
          )
        }
        Spacer(Modifier.height(16.dp))
        Text(
          text = stringResource(R.string.onboarding_title),
          style = MaterialTheme.typography.headlineSmall,
          color = palette.textMain,
        )
        Spacer(Modifier.height(10.dp))
        Text(
          text = stringResource(R.string.onboarding_body),
          style = MaterialTheme.typography.bodyMedium,
          color = palette.textSecondary,
        )
        Spacer(Modifier.height(22.dp))
        Button(
          onClick = onChooseFolder,
          modifier = Modifier.fillMaxWidth().height(50.dp).testTag("onboarding_choose_folder"),
          shape = RoundedCornerShape(14.dp),
          colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
        ) {
          Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text(stringResource(R.string.onboarding_select_button))
        }
        Spacer(Modifier.height(8.dp))
        TextButton(
          onClick = onSkipForNow,
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("onboarding_skip_folder"),
        ) {
          Text(stringResource(R.string.onboarding_skip_private), color = palette.textSecondary)
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppInfoSheet(
  prefs: AppPrefsSnapshot,
  onSelectLanguage: (String) -> Unit,
  onSelectPalette: (String) -> Unit,
  onSetKeepScreenOn: (Boolean) -> Unit,
  onChangeFolder: () -> Unit,
  onDismiss: () -> Unit,
) {
  val palette = SrtTheme.palette
  val context = LocalContext.current
  val versionName =
    remember {
      try {
        val info =
          context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(0),
          )
        info.versionName ?: "v1.2"
      } catch (_: Exception) {
        "v1.2"
      }
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = palette.cardPrimary,
    contentColor = palette.textMain,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier =
              Modifier.size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surfaceInner)
                .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Settings,
              contentDescription = null,
              tint = palette.accent,
              modifier = Modifier.size(22.dp),
            )
          }
          Spacer(Modifier.width(12.dp))
          Text(
            text = stringResource(R.string.info_title),
            style = MaterialTheme.typography.headlineSmall,
            color = palette.textMain,
          )
        }
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("settings_close_button")) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = palette.textSecondary)
        }
      }

      Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceInner,
        border = BorderStroke(1.dp, palette.border),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
              painter = painterResource(R.drawable.ic_srt_maker_logo),
              contentDescription = stringResource(R.string.app_name),
              modifier = Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)),
            )
            Spacer(Modifier.width(10.dp))
            Text(
              text = stringResource(R.string.app_name),
              style = MaterialTheme.typography.titleSmall,
              color = palette.textMain,
            )
          }
          HorizontalDivider(color = palette.border.copy(alpha = 0.55f))
          InfoRow(stringResource(R.string.info_version_label), versionName)
          HorizontalDivider(color = palette.border.copy(alpha = 0.55f))
          InfoRow(
            stringResource(R.string.info_workspace_label),
            prefs.workspaceDisplayName ?: stringResource(R.string.info_workspace_not_selected),
          )
        }
      }

      OutlinedButton(
        onClick = onChangeFolder,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("info_change_folder"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, palette.border),
      ) {
        Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = palette.accentSoft, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.info_change_folder), color = palette.textMain)
      }

      // Two-Color Palette Selector Box (first color = primary, second color = secondary)
      Text(
        text = stringResource(R.string.info_palette_label),
        style = MaterialTheme.typography.titleSmall,
        color = palette.accentSoft,
      )
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceInner,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          AppPaletteId.entries.forEach { option ->
            val isSelected = prefs.paletteId == option.id
            CircularPaletteSwatch(
              option = option,
              label = paletteLabel(option),
              selected = isSelected,
              onClick = { onSelectPalette(option.id) },
            )
          }
        }
      }

      Text(
        text = stringResource(R.string.info_language_label),
        style = MaterialTheme.typography.titleSmall,
        color = palette.accentSoft,
      )
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceInner,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(4.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          LanguageToggleChip(
            label = stringResource(R.string.language_english),
            selected = prefs.languageCode == "en",
            onClick = { onSelectLanguage("en") },
            modifier = Modifier.weight(1f).testTag("lang_en_button"),
          )
          LanguageToggleChip(
            label = stringResource(R.string.language_persian),
            selected = prefs.languageCode == "fa",
            onClick = { onSelectLanguage("fa") },
            modifier = Modifier.weight(1f).testTag("lang_fa_button"),
          )
        }
      }

      // Keep Screen On toggle row
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceInner,
        border = BorderStroke(1.dp, palette.border),
        modifier =
          Modifier.fillMaxWidth()
            .clickable { onSetKeepScreenOn(!prefs.keepScreenOn) }
            .testTag("settings_keep_screen_on_row"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
              imageVector = Icons.Rounded.BrightnessHigh,
              contentDescription = null,
              tint = if (prefs.keepScreenOn) palette.accent else palette.textSecondary,
              modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column {
              Text(
                text = stringResource(R.string.settings_keep_screen_on),
                style = MaterialTheme.typography.titleSmall,
                color = palette.textMain,
              )
              Text(
                text = stringResource(R.string.settings_keep_screen_on_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
              )
            }
          }
          Spacer(Modifier.width(10.dp))
          Switch(
            checked = prefs.keepScreenOn,
            onCheckedChange = onSetKeepScreenOn,
            colors =
              SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.textSecondary,
                uncheckedTrackColor = palette.cardPrimary,
                uncheckedBorderColor = palette.border,
              ),
            modifier = Modifier.testTag("settings_keep_screen_on_toggle"),
          )
        }
      }

      HorizontalDivider(color = palette.border.copy(alpha = 0.5f))

      // Footer attribution requested by user
      Column(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = stringResource(R.string.info_project_by_nine),
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
          color = palette.textMain,
          textAlign = TextAlign.Center,
        )
        Text(
          text = stringResource(R.string.info_made_with_love),
          style = MaterialTheme.typography.bodySmall,
          color = palette.textSecondary,
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}

@Composable
private fun CircularPaletteSwatch(
  option: AppPaletteId,
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
) {
  val palette = SrtTheme.palette
  Box(
    modifier =
      Modifier.size(48.dp)
        .clip(CircleShape)
        .clickable(onClick = onClick)
        .semantics {
          contentDescription = label
          semanticsSelected = selected
        }
        .testTag("palette_option_${option.id}"),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier =
        Modifier.size(42.dp)
          .clip(CircleShape)
          .border(
            width = if (selected) 2.5.dp else 1.dp,
            color = if (selected) palette.accent else palette.border.copy(alpha = 0.55f),
            shape = CircleShape,
          )
          .padding(if (selected) 4.dp else 2.dp),
      contentAlignment = Alignment.Center,
    ) {
      Row(
        modifier =
          Modifier.fillMaxSize()
            .clip(CircleShape)
            .border(1.dp, palette.border.copy(alpha = 0.65f), CircleShape),
      ) {
        Box(modifier = Modifier.weight(1f).fillMaxHeight().background(option.primarySwatch))
        Box(modifier = Modifier.weight(1f).fillMaxHeight().background(option.secondarySwatch))
      }
    }
  }
}

@Composable
private fun paletteLabel(option: AppPaletteId): String =
  when (option) {
    AppPaletteId.DARK_BLUE_BLUE -> stringResource(R.string.palette_dark_blue_blue)
    AppPaletteId.PURPLE_ORANGE -> stringResource(R.string.palette_purple_orange)
    AppPaletteId.RED_BLACK -> stringResource(R.string.palette_red_black)
    AppPaletteId.GREEN_YELLOW -> stringResource(R.string.palette_green_yellow)
    AppPaletteId.WHITE_GRAY -> stringResource(R.string.palette_white_gray)
  }

@Composable
private fun InfoRow(label: String, value: String) {
  val palette = SrtTheme.palette
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
    Text(value, style = MaterialTheme.typography.labelMedium, color = palette.textMain)
  }
}

@Composable
private fun LanguageToggleChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = SrtTheme.palette
  val bgColor by
    animateColorAsState(
      targetValue = if (selected) palette.accent else palette.surfaceInner,
      animationSpec = tween(180),
      label = "lang_bg",
    )
  val contentColor by
    animateColorAsState(
      targetValue = if (selected) palette.onAccent else palette.textSecondary,
      animationSpec = tween(180),
      label = "lang_fg",
    )
  Box(
    modifier =
      modifier
        .height(48.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(bgColor)
        .clickable(onClick = onClick)
        .semantics { semanticsSelected = selected },
    contentAlignment = Alignment.Center,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
      modifier = Modifier.padding(horizontal = 12.dp),
    ) {
      if (selected) {
        Icon(
          imageVector = Icons.Rounded.Check,
          contentDescription = null,
          tint = contentColor,
          modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge.copy(
          fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        ),
        color = contentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApiKeySettingsSheet(
  state: ApiPanelUiState,
  onKeyChange: (String) -> Unit,
  onFindModels: () -> Unit,
  onSelectTranscriptionModel: (String) -> Unit,
  onSelectTranslationModel: (String) -> Unit,
  onSave: () -> Unit,
  onClearKey: () -> Unit,
  onDismiss: () -> Unit,
) {
  val palette = SrtTheme.palette
  var showKey by remember { mutableStateOf(false) }
  val hasKeyText = GeminiRestProvider.sanitizeApiKey(state.keyInput).isNotEmpty()
  val canFindModels = hasKeyText && !state.isFindingModels && !state.isSaving

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = palette.cardPrimary,
    contentColor = palette.textMain,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Rounded.Key, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
          Spacer(Modifier.width(10.dp))
          Text(
            text = stringResource(R.string.api_panel_title),
            style = MaterialTheme.typography.headlineSmall,
            color = palette.textMain,
          )
        }
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("api_close_button")) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = palette.textSecondary)
        }
      }

      OutlinedTextField(
        value = state.keyInput,
        onValueChange = onKeyChange,
        modifier = Modifier.fillMaxWidth().testTag("api_key_input"),
        label = { Text(stringResource(R.string.api_key_label)) },
        placeholder = { Text(stringResource(R.string.api_key_placeholder)) },
        singleLine = true,
        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
          IconButton(
            onClick = { showKey = !showKey },
            modifier = Modifier.testTag("api_toggle_visibility"),
          ) {
            Icon(
              imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
              contentDescription = stringResource(R.string.cd_toggle_key_visibility),
              tint = palette.textSecondary,
            )
          }
        },
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.border,
            focusedLabelColor = palette.accentSoft,
            unfocusedLabelColor = palette.textSecondary,
            focusedTextColor = palette.textMain,
            unfocusedTextColor = palette.textMain,
            cursorColor = palette.accent,
            focusedContainerColor = palette.surfaceInner,
            unfocusedContainerColor = palette.surfaceInner,
          ),
        shape = RoundedCornerShape(14.dp),
      )

      Button(
        onClick = onFindModels,
        enabled = canFindModels,
        modifier =
          Modifier.fillMaxWidth()
            .height(50.dp)
            .alpha(if (hasKeyText) 1f else 0.48f)
            .testTag("api_find_models_button"),
        shape = RoundedCornerShape(14.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = palette.surfaceInner,
            contentColor = palette.accent,
            disabledContainerColor = palette.surfaceInner.copy(alpha = 0.6f),
            disabledContentColor = palette.textSecondary,
          ),
        border = BorderStroke(1.dp, if (canFindModels) palette.accent else palette.border),
      ) {
        if (state.isFindingModels) {
          CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = palette.accent)
          Spacer(Modifier.width(10.dp))
          Text(stringResource(R.string.api_finding_models))
        } else {
          Text(stringResource(R.string.api_find_models))
        }
      }

      AnimatedVisibility(
        visible = state.modelsRevealed && state.discoveredModels.isNotEmpty(),
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
      ) {
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(16.dp))
              .background(palette.surfaceInner.copy(alpha = 0.6f))
              .border(1.dp, palette.border, RoundedCornerShape(16.dp))
              .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.api_models_section_title),
              style = MaterialTheme.typography.titleSmall,
              color = palette.accentSoft,
            )
            Text(
              text = stringResource(R.string.api_models_found_count, state.discoveredModels.size),
              style = MaterialTheme.typography.labelSmall,
              color = palette.success,
            )
          }

          ModelDropdownField(
            label = stringResource(R.string.api_transcription_model),
            models = state.discoveredModels,
            selectedModelId = state.selectedTranscriptionModelId,
            onSelect = onSelectTranscriptionModel,
            tag = "api_transcription_model_dropdown",
          )

          ModelDropdownField(
            label = stringResource(R.string.api_translation_model),
            models = state.discoveredModels,
            selectedModelId = state.selectedTranslationModelId,
            onSelect = onSelectTranslationModel,
            tag = "api_translation_model_dropdown",
          )
        }
      }

      if (state.errorMessage != null) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = palette.error.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, palette.error.copy(alpha = 0.6f)),
        ) {
          Text(
            text = state.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = palette.error,
            modifier = Modifier.padding(12.dp),
          )
        }
      }

      if (state.successMessage != null) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = palette.success.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, palette.success.copy(alpha = 0.6f)),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = palette.success, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(text = state.successMessage, style = MaterialTheme.typography.bodySmall, color = palette.success)
          }
        }
      }

      val canSave =
        state.keyInput.isNotBlank() &&
          state.selectedTranscriptionModelId.isNotBlank() &&
          state.selectedTranslationModelId.isNotBlank() &&
          !state.isSaving &&
          !state.isFindingModels
      Button(
        onClick = onSave,
        enabled = canSave,
        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("api_save_button"),
        shape = RoundedCornerShape(14.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = palette.accent,
            contentColor = palette.onAccent,
            disabledContainerColor = palette.surfaceInner,
            disabledContentColor = palette.textSecondary,
          ),
      ) {
        if (state.isSaving) {
          CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = palette.onAccent)
          Spacer(Modifier.width(10.dp))
          Text(stringResource(R.string.api_saving))
        } else {
          Text(stringResource(R.string.api_save_settings))
        }
      }

      if (state.hasSavedKey) {
        TextButton(
          onClick = onClearKey,
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("api_clear_key_button"),
        ) {
          Text(stringResource(R.string.api_clear_key), color = palette.error)
        }
      }

      Text(
        text = stringResource(R.string.api_security_note),
        style = MaterialTheme.typography.bodySmall,
        color = palette.textSecondary,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelDropdownField(
  label: String,
  models: List<DiscoveredModel>,
  selectedModelId: String,
  onSelect: (String) -> Unit,
  tag: String,
) {
  val palette = SrtTheme.palette
  var expanded by remember { mutableStateOf(false) }
  val selected = models.firstOrNull { it.modelId == selectedModelId }

  ExposedDropdownMenuBox(
    expanded = expanded,
    onExpandedChange = { expanded = !expanded },
  ) {
    OutlinedTextField(
      value = selected?.let { "${it.displayName} (${it.modelId})" } ?: "",
      onValueChange = {},
      readOnly = true,
      label = { Text(label) },
      placeholder = { Text(stringResource(R.string.api_select_model)) },
      trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
      singleLine = true,
      modifier = Modifier.menuAnchor().fillMaxWidth().testTag(tag),
      colors =
        OutlinedTextFieldDefaults.colors(
          focusedBorderColor = palette.accent,
          unfocusedBorderColor = palette.border,
          focusedLabelColor = palette.accentSoft,
          unfocusedLabelColor = palette.textSecondary,
          focusedTextColor = palette.textMain,
          unfocusedTextColor = palette.textMain,
          focusedContainerColor = palette.cardPrimary,
          unfocusedContainerColor = palette.cardPrimary,
        ),
      shape = RoundedCornerShape(12.dp),
    )

    ExposedDropdownMenu(
      expanded = expanded,
      onDismissRequest = { expanded = false },
      modifier = Modifier.background(palette.cardPrimary),
    ) {
      models.forEach { model ->
        DropdownMenuItem(
          text = {
            Column {
              Text(
                text = model.displayName,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = model.modelId,
                style = MaterialTheme.typography.labelMedium,
                color = palette.accentSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          onClick = {
            onSelect(model.modelId)
            expanded = false
          },
        )
      }
    }
  }
}
