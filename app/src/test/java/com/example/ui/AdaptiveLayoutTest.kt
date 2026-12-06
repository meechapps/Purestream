package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.assistant.AssistantSheet
import com.example.assistant.AssistantUiState
import com.example.core.database.ChannelEntity
import com.example.player.PlayerChannelListOverlay
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.PureStreamTheme
import com.example.ui.theme.rememberAdaptiveLayoutInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class AdaptiveLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun windowSizeClassBreakpointsClassifyCompactMediumExpanded() {
        var compact: WindowWidthSizeClass? = null
        var medium: WindowWidthSizeClass? = null
        var expanded: WindowWidthSizeClass? = null

        composeRule.setContent {
            compact = rememberAdaptiveLayoutInfo(412.dp, 915.dp).widthSizeClass
            medium = rememberAdaptiveLayoutInfo(700.dp, 900.dp).widthSizeClass
            expanded = rememberAdaptiveLayoutInfo(1000.dp, 700.dp).widthSizeClass
        }

        assertEquals(WindowWidthSizeClass.Compact, compact)
        assertEquals(WindowWidthSizeClass.Medium, medium)
        assertEquals(WindowWidthSizeClass.Expanded, expanded)
    }

    @Test
    @Config(qualifiers = "w1000dp-h700dp")
    fun assistantUsesSidePanelOnWideScreensAndBottomSheetOnCompact() {
        composeRule.setContent {
            PureStreamTheme {
                val wideInfo = rememberAdaptiveLayoutInfo(1000.dp, 700.dp)
                assertTrue(wideInfo.isWideScreen)
                CompositionLocalProvider(LocalAdaptiveLayoutInfo provides wideInfo) {
                    Box(modifier = Modifier.size(1000.dp, 700.dp)) {
                        AssistantSheet(
                            uiState = AssistantUiState(isEnabled = true, hasAcknowledgedDisclosure = true),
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

        composeRule.onNodeWithTag("assistant_side_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("assistant_side_panel").assertWidthIsEqualTo(400.dp)
        composeRule.onNodeWithTag("assistant_sheet").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun assistantUsesBottomSheetOnCompactScreens() {
        composeRule.setContent {
            PureStreamTheme {
                val compactInfo = rememberAdaptiveLayoutInfo(412.dp, 915.dp)
                assertFalse(compactInfo.isWideScreen)
                CompositionLocalProvider(LocalAdaptiveLayoutInfo provides compactInfo) {
                    Box(modifier = Modifier.size(412.dp, 915.dp)) {
                        AssistantSheet(
                            uiState = AssistantUiState(isEnabled = true, hasAcknowledgedDisclosure = true),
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

        composeRule.onNodeWithTag("assistant_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("assistant_side_panel").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w960dp-h640dp")
    fun playerChannelListOpensAsSidePanelOnWideScreens() {
        val sampleChannels = listOf(
            ChannelEntity(
                id = 1L,
                playlistId = 1L,
                name = "Sports 1 HD",
                groupTitle = "Sports",
                streamUrl = "http://example.com/1.m3u8",
                sortOrder = 0,
            ),
        )

        composeRule.setContent {
            PureStreamTheme {
                val wideInfo = rememberAdaptiveLayoutInfo(960.dp, 640.dp)
                CompositionLocalProvider(LocalAdaptiveLayoutInfo provides wideInfo) {
                    Box(modifier = Modifier.size(960.dp, 640.dp)) {
                        PlayerChannelListOverlay(
                            channels = sampleChannels,
                            currentChannelId = 1L,
                            isLoading = false,
                            hasMore = false,
                            onLoadMore = {},
                            onSelectChannel = {},
                            onDismiss = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("player_channel_side_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("player_channel_item_1").assertIsDisplayed()
        composeRule.onNodeWithTag("player_channel_bottom_sheet").assertDoesNotExist()
    }
}
