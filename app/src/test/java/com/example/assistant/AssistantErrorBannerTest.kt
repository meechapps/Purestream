package com.example.assistant

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.PureStreamTheme
import com.example.ui.theme.rememberAdaptiveLayoutInfo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class AssistantErrorBannerTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun showDetailsToggleRevealsAndHidesSanitizedExceptionDetails() {
        composeRule.setContent {
            PureStreamTheme {
                val info = rememberAdaptiveLayoutInfo(412.dp, 915.dp)
                CompositionLocalProvider(LocalAdaptiveLayoutInfo provides info) {
                    Box(modifier = Modifier.size(412.dp, 915.dp)) {
                        AssistantSheet(
                            uiState = AssistantUiState(
                                isEnabled = true,
                                hasAcknowledgedDisclosure = true,
                                noticeMessageResId = R.string.assistant_error_app_check,
                                noticeErrorDetails = "ServerException: 403 App attestation failed",
                            ),
                            onDismiss = {},
                            onInputChanged = {},
                            onSendClick = {},
                            onVoiceResult = {},
                            onSetListening = {},
                            onShowNotice = {},
                            onClearNotice = {},
                            onClearChat = {},
                            onAcknowledgeDisclosure = {},
                            onChannelChipClick = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("assistant_notice_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("assistant_error_details_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("assistant_error_details_text").assertDoesNotExist()

        composeRule.onNodeWithTag("assistant_error_details_toggle").performClick()

        composeRule.onNodeWithTag("assistant_error_details_text")
            .assertIsDisplayed()
            .assertTextContains("ServerException: 403 App attestation failed")

        composeRule.onNodeWithTag("assistant_error_details_toggle").performClick()

        composeRule.onNodeWithTag("assistant_error_details_text").assertDoesNotExist()
    }
}
