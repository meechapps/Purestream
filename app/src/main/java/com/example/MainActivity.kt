package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.assistant.configureAppCheck
import com.example.navigation.PureStreamAppShell
import com.example.settings.data.DeveloperSettings
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamTheme
import com.example.ui.theme.TvModeState
import com.example.ui.theme.detectSystemTvMode
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val appContainer = (application as PureStreamApp).container
        if (savedInstanceState == null) {
            dispatchCommandIntent(appContainer, intent)
        }
        setContent {
            val developerSettings by appContainer.developerSettingsRepository.settings
                .collectAsStateWithLifecycle(initialValue = DeveloperSettings())
            val isSystemTv = remember { detectSystemTvMode(this@MainActivity) }
            val tvModeState = remember(isSystemTv, developerSettings.forceTvMode) {
                TvModeState(
                    isSystemTv = isSystemTv,
                    isForcedTvMode = developerSettings.forceTvMode,
                )
            }
            CompositionLocalProvider(LocalTvModeState provides tvModeState) {
                PureStreamTheme(isTvMode = tvModeState.isTvMode) {
                    PureStreamAppShell(appContainer = appContainer)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val appContainer = (application as PureStreamApp).container
        dispatchCommandIntent(appContainer, intent)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val isDpad = when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_BACK,
                KeyEvent.KEYCODE_MENU -> true
                else -> false
            }
            if (isDpad) {
                android.util.Log.d("PureStreamTV", "D-pad key press: ${KeyEvent.keyCodeToString(event.keyCode)}")
            }
        }
        if (event.action == KeyEvent.ACTION_DOWN &&
            (event.keyCode == KeyEvent.KEYCODE_ASSIST || event.keyCode == KeyEvent.KEYCODE_SEARCH)
        ) {
            val appContainer = (application as PureStreamApp).container
            appContainer.assistKeyEvents.tryEmit(Unit)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun dispatchCommandIntent(appContainer: AppContainer, intent: Intent?) {
        lifecycleScope.launch {
            appContainer.commandRouter.handleIntent(intent)
        }
    }
}
