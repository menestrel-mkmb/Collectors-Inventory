package com.collector.inventory

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.collector.inventory.ui.navigation.AppNavHost
import com.collector.inventory.ui.theme.CollectorTheme
import com.collector.inventory.ui.theme.LocalThemeController
import com.collector.inventory.ui.theme.ThemeController
import com.collector.inventory.ui.theme.ThemeMode
import com.collector.inventory.ui.theme.isDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as App
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val initialDark = if (app.startupError == null) {
            app.container.themeMode().isDark(systemDark)
        } else {
            systemDark
        }
        applySystemBars(initialDark)

        setContent {
            val error = app.startupError
            if (error != null) {
                CollectorTheme {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        StartupErrorScreen(app.startupOpId)
                    }
                }
                return@setContent
            }

            val container = app.container
            var themeMode by remember { mutableStateOf(container.themeMode()) }
            val darkTheme = themeMode.isDark(isSystemInDarkTheme())
            val appliedDark = remember { mutableStateOf(initialDark) }
            LaunchedEffect(darkTheme) {
                if (darkTheme != appliedDark.value) {
                    applySystemBars(darkTheme)
                    appliedDark.value = darkTheme
                }
            }
            val onModeChange: (ThemeMode) -> Unit = remember(container) {
                { mode ->
                    container.setThemeMode(mode)
                    themeMode = mode
                }
            }
            val controller = remember(themeMode, onModeChange) { ThemeController(themeMode, onModeChange) }
            CollectorTheme(mode = themeMode) {
                CompositionLocalProvider(LocalThemeController provides controller) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        LaunchedEffect(Unit) {
                            withContext(Dispatchers.IO) { runCatching { container.maintenanceService.runSweep() } }
                        }
                        AppNavHost(container)
                    }
                }
            }
        }
    }

    private fun applySystemBars(darkTheme: Boolean) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
        )
    }
}

@Composable
private fun StartupErrorScreen(opId: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Não foi possível abrir o acervo", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Os dados não foram apagados. Feche e abra o app novamente; se persistir, guarde o código $opId.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}
