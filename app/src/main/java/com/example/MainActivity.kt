package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.preferences.UserPreferences
import com.example.ui.navigation.EdgeDocRoot
import com.example.ui.theme.EdgeDocTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as EdgeDocApp).container

        setContent {
            val prefs by container.preferencesRepository.userPreferences
                .collectAsStateWithLifecycle(initialValue = UserPreferences())

            EdgeDocTheme(
                themeMode = prefs.themeMode,
                dynamicColor = prefs.dynamicColor,
                accentPalette = prefs.accentPalette,
                customAccentColorArgb = prefs.customAccentColorArgb,
                animationsEnabled = prefs.animationsEnabled,
                reducedMotion = prefs.reducedMotion
            ) {
                EdgeDocRoot(container = container)
            }
        }
    }
}
