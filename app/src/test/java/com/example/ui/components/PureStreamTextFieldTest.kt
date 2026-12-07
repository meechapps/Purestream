package com.example.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.input.ImeAction
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamTheme
import com.example.ui.theme.TvModeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PureStreamTextFieldTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private class FakeKeyboardController : SoftwareKeyboardController {
        var showCalls = 0
        var hideCalls = 0

        override fun show() {
            showCalls++
        }

        override fun hide() {
            hideCalls++
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `tv mode field stays locked on focus, activates on OK with keyboard show, and locks on Done`() {
        val fakeKeyboard = FakeKeyboardController()
        val fieldFocusRequester = FocusRequester()
        var currentText = ""

        composeRule.setContent {
            PureStreamTheme(isTvMode = true) {
                CompositionLocalProvider(
                    LocalTvModeState provides TvModeState(isForcedTvMode = true),
                    LocalSoftwareKeyboardController provides fakeKeyboard,
                ) {
                    var value by remember { mutableStateOf("") }
                    PureStreamTextField(
                        value = value,
                        onValueChange = {
                            value = it
                            currentText = it
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier
                            .focusRequester(fieldFocusRequester)
                            .testTag("tv_field"),
                    )
                }
            }
        }

        composeRule.runOnUiThread {
            fieldFocusRequester.requestFocus()
        }
        composeRule.waitForIdle()

        // Focused in TV mode: locked, shows "Press OK to edit", keyboard NOT shown yet
        composeRule.onNodeWithTag("tv_field").assertIsFocused()
        composeRule.onNodeWithText("Press OK to edit").assertExists()
        assertEquals(0, fakeKeyboard.showCalls)

        // Press OK/Enter -> unlocks field, cycles focus for input session, shows keyboard
        composeRule.onNodeWithTag("tv_field").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 3_000) { fakeKeyboard.showCalls > 0 }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tv_field").assertIsFocused()
        composeRule.onNodeWithTag("tv_field").performTextInput("News")
        composeRule.waitForIdle()
        assertEquals("News", currentText)

        // Pressing Done locks field again and hides keyboard
        composeRule.onNodeWithTag("tv_field").performImeAction()
        composeRule.waitForIdle()
        assertTrue(fakeKeyboard.hideCalls > 0)
    }

    @Test
    fun `tv mode field also activates and shows keyboard when clicked or tapped`() {
        val fakeKeyboard = FakeKeyboardController()
        var currentText = ""

        composeRule.setContent {
            PureStreamTheme(isTvMode = true) {
                CompositionLocalProvider(
                    LocalTvModeState provides TvModeState(isForcedTvMode = true),
                    LocalSoftwareKeyboardController provides fakeKeyboard,
                ) {
                    var value by remember { mutableStateOf("") }
                    PureStreamTextField(
                        value = value,
                        onValueChange = {
                            value = it
                            currentText = it
                        },
                        singleLine = true,
                        modifier = Modifier.testTag("tv_tap_field"),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("tv_tap_field").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) { fakeKeyboard.showCalls > 0 }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tv_tap_field").assertIsFocused()
        composeRule.onNodeWithTag("tv_tap_field").performTextInput("HBO")
        composeRule.waitForIdle()
        assertEquals("HBO", currentText)
    }

    @Test
    fun `tv mode field moves focus to next item on Next IME action`() {
        val fakeKeyboard = FakeKeyboardController()
        val firstFieldFocus = FocusRequester()

        composeRule.setContent {
            PureStreamTheme(isTvMode = true) {
                CompositionLocalProvider(
                    LocalTvModeState provides TvModeState(isForcedTvMode = true),
                    LocalSoftwareKeyboardController provides fakeKeyboard,
                ) {
                    var value by remember { mutableStateOf("") }
                    Column {
                        PureStreamTextField(
                            value = value,
                            onValueChange = { value = it },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            modifier = Modifier
                                .focusRequester(firstFieldFocus)
                                .testTag("first_field"),
                        )
                        Button(
                            onClick = {},
                            modifier = Modifier.testTag("next_button"),
                        ) {
                            Text("Save")
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("first_field").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) { fakeKeyboard.showCalls > 0 }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("first_field").performImeAction()
        composeRule.waitForIdle()

        assertTrue(fakeKeyboard.hideCalls > 0)
        composeRule.onNodeWithTag("next_button").assertIsFocused()
    }
}
