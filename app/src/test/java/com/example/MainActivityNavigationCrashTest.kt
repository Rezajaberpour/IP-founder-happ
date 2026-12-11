package com.example

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.data.access.AccessCodeCodec
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityNavigationCrashTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `navigating across all tabs and interactive controls does not crash`() {
        composeTestRule.waitForIdle()

        // If app starts locked, activate with a fresh one-time code
        if (composeTestRule.onAllNodesWithTag("otp_code_input").fetchSemanticsNodes().isNotEmpty()) {
            val freshCode = AccessCodeCodec.generateCode(50)
            composeTestRule.onNodeWithTag("otp_code_input").performTextInput(freshCode)
            composeTestRule.onNodeWithTag("activate_code_button").performClick()
            composeTestRule.waitUntil(timeoutMillis = 5000) {
                composeTestRule.onAllNodesWithTag("scan_toggle_button").fetchSemanticsNodes().isNotEmpty()
            }
        }

        // Start and immediately stop radar scan
        composeTestRule.onNodeWithTag("scan_toggle_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("scan_toggle_button").performClick()
        composeTestRule.waitForIdle()

        // Scanner mode chips & tuning toggle
        composeTestRule.onNodeWithTag("mode_cdn_chip").performClick()
        composeTestRule.onNodeWithTag("mode_relay_chip").performClick()
        composeTestRule.onNodeWithTag("mode_adaptive_chip").performClick()
        composeTestRule.onNodeWithTag("tuning_toggle_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tuning_toggle_button").performClick()

        // Toggle language button
        composeTestRule.onNodeWithTag("language_toggle_button").performClick()
        composeTestRule.waitForIdle()

        // Navigate to Panel tab, open Manual Happ Config dialog, save node, and toggle raw paste
        composeTestRule.onNodeWithTag("nav_panel").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("open_manual_happ_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("manual_save_panel_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("toggle_raw_paste_button").performClick()
        composeTestRule.waitForIdle()

        // Navigate to Configuration Generator tab and switch formats
        composeTestRule.onNodeWithTag("nav_generator").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("gen_format_happ_xray_json").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("gen_format_happ_routing_json").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("gen_format_f0rc3run_json").performClick()
        composeTestRule.waitForIdle()

        // Navigate to Inspector tab, scroll to Add CIDR button, open dialog, add a valid CIDR
        composeTestRule.onNodeWithTag("nav_inspector").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("inspector_list")
            .performScrollToNode(hasTestTag("add_cidr_button"))
        composeTestRule.onNodeWithTag("add_cidr_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dialog_cidr_input").performTextInput("104.20.0.0/16")
        composeTestRule.onNodeWithTag("dialog_cidr_confirm").performClick()
        composeTestRule.waitForIdle()

        // Navigate to Vault tab and switch all subtabs
        composeTestRule.onNodeWithTag("nav_vault").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("vault_tab_1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("vault_tab_2").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("vault_list")
            .performScrollToNode(hasTestTag("lang_fa_chip"))
        composeTestRule.onNodeWithTag("lang_fa_chip").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("vault_list")
            .performScrollToNode(hasTestTag("vault_tab_0"))
        composeTestRule.onNodeWithTag("vault_tab_0").performClick()
        composeTestRule.waitForIdle()

        // Return to Scanner tab
        composeTestRule.onNodeWithTag("nav_scanner").performClick()
        composeTestRule.waitForIdle()

        // Lock app and verify ActivationScreen appears cleanly
        composeTestRule.onNodeWithTag("lock_app_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5000) {
            composeTestRule.onAllNodesWithTag("otp_code_input").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("otp_code_input").assertExists()
    }
}
