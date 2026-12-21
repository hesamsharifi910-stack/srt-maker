package com.hesamiq.srtmaker

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MainActivityLaunchTest {
  @get:Rule
  val composeRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun launchesAndOpensSettingsAndApiSheetWithoutCrash() {
    composeRule.waitUntil(5_000) {
      composeRule.onAllNodes(hasText("Choose Folder")).fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("onboarding_skip_folder").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("home_settings_button").performClick()
    composeRule.waitUntil(5_000) {
      composeRule.onAllNodes(hasText("Settings")).fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithText("Settings").assertIsDisplayed()
    composeRule.onNodeWithText("Dark Blue & Blue").assertDoesNotExist()
    composeRule.onNodeWithText("Build Code").assertDoesNotExist()
    composeRule.onNodeWithText("Video-to-audio extraction runs locally on this device", substring = true).assertDoesNotExist()
    composeRule.onNodeWithText("Made with ❤️ for you").assertExists()
    composeRule.onNodeWithTag("palette_option_purple_orange").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("lang_fa_button").performScrollTo().performClick()
    composeRule.waitUntil(5_000) {
      composeRule.onAllNodes(hasText("تنظیمات")).fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithText("تنظیمات").assertExists()
    composeRule.onNodeWithTag("lang_en_button").performScrollTo().performClick()
    composeRule.waitUntil(5_000) {
      composeRule.onAllNodes(hasText("Settings")).fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithText("Settings").assertExists()
    composeRule.onNodeWithTag("settings_close_button").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("home_api_key_button").performClick()
    composeRule.waitUntil(5_000) {
      composeRule.onAllNodes(hasText("Gemini API Key")).fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("api_key_input").assertIsDisplayed()
  }
}
