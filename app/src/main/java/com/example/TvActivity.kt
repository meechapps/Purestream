package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.example.assistant.configureAppCheck
import com.example.navigation.PureStreamAppShell
import com.example.ui.theme.PureStreamTheme
import kotlinx.coroutines.launch

/**
 * Android TV / Leanback launcher and deep-link entry activity.
 */
class TvActivity : ComponentActivity() {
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
            PureStreamTheme {
                PureStreamAppShell(appContainer = appContainer)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val appContainer = (application as PureStreamApp).container
        dispatchCommandIntent(appContainer, intent)
    }

    private fun dispatchCommandIntent(appContainer: AppContainer, intent: Intent?) {
        lifecycleScope.launch {
            appContainer.commandRouter.handleIntent(intent)
        }
    }
}
