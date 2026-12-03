package com.example.ui.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SlowMotionVideo
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.ViewCompact
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.preferences.AccentPalette
import com.example.data.preferences.ThemeMode
import com.example.data.preferences.UiDensity

private val CustomAccentSwatches = listOf(
    0xFF4CAF50L, // Sage Green
    0xFF0EA5E9L, // Sky Blue
    0xFF6366F1L, // Electric Indigo
    0xFF8B5CF6L, // Violet
    0xFFEC4899L, // Berry Pink
    0xFFEF4444L, // Crimson
    0xFFF97316L, // Tangerine
    0xFF14B8A6L  // Seafoam Teal
)

@Composable
fun AppearanceSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences
    val snackbarHostState = remember { SnackbarHostState() }
    var showCustomColorDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    Scaffold(
        topBar = {
            PreferencesTopBar(
                title = "Appearance",
                onBack = onBack,
                backButtonTestTag = "appearance_back_button"
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .testTag("appearance_settings_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                item(key = "appearance_theme_colors") {
                    PreferencesGroup(
                        title = "Theme & Colors",
                        testTagName = "settings_appearance_theme_group"
                    ) {
                        PreferencesChipsSection(
                            title = "Theme Mode",
                            subtitle = "Choose light, dark or system theme",
                            icon = Icons.Outlined.DarkMode
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                val label = when (mode) {
                                    ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                                    ThemeMode.DARK -> stringResource(R.string.theme_dark)
                                    ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                                }
                                FilterChip(
                                    selected = prefs.themeMode == mode,
                                    onClick = { viewModel.setThemeMode(mode) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                                )
                            }
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            PreferencesDivider()
                            PreferencesSwitchRow(
                                title = stringResource(R.string.settings_dynamic_color),
                                subtitle = stringResource(R.string.settings_dynamic_color_desc),
                                checked = prefs.dynamicColor,
                                onCheckedChange = viewModel::setDynamicColor,
                                testTagName = "dynamic_color_switch",
                                icon = Icons.Outlined.AutoAwesome
                            )
                        }

                        PreferencesDivider()
                        PreferencesChipsSection(
                            title = "Accent Color",
                            subtitle = "Pick a preset palette or custom accent color",
                            icon = Icons.Outlined.Palette
                        ) {
                            AccentPalette.entries.forEach { palette ->
                                val showPalette = palette != AccentPalette.MONET_DYNAMIC ||
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                                if (showPalette) {
                                    val swatchColor = when (palette) {
                                        AccentPalette.MONET_DYNAMIC -> MaterialTheme.colorScheme.primary
                                        AccentPalette.INDIGO -> Color(0xFF1A4B8C)
                                        AccentPalette.TEAL -> Color(0xFF0F766E)
                                        AccentPalette.ROSE -> Color(0xFFBE123C)
                                        AccentPalette.AMBER -> Color(0xFFB45309)
                                        AccentPalette.CUSTOM -> Color(prefs.customAccentColorArgb.toInt())
                                    }
                                    FilterChip(
                                        selected = prefs.accentPalette == palette,
                                        onClick = {
                                            if (palette == AccentPalette.CUSTOM) {
                                                viewModel.setAccentPalette(AccentPalette.CUSTOM)
                                                showCustomColorDialog = true
                                            } else {
                                                viewModel.setAccentPalette(palette)
                                            }
                                        },
                                        leadingIcon = {
                                            Box(
                                                modifier = Modifier
                                                    .size(12.dp)
                                                    .clip(CircleShape)
                                                    .background(swatchColor)
                                            )
                                        },
                                        label = { Text(palette.label) },
                                        modifier = Modifier.testTag("accent_chip_${palette.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        if (prefs.accentPalette == AccentPalette.CUSTOM) {
                            PreferencesDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(prefs.customAccentColorArgb.toInt()))
                                    )
                                    Column {
                                        Text(
                                            text = "Custom Accent Hue",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Tap to customize your accent color",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { showCustomColorDialog = true },
                                    modifier = Modifier.testTag("open_custom_accent_picker")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Colorize,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Customize")
                                }
                            }
                        }
                    }
                }

                item(key = "appearance_interface_motion") {
                    PreferencesGroup(
                        title = "Interface & Motion",
                        testTagName = "settings_appearance_interface_group"
                    ) {
                        PreferencesChipsSection(
                            title = "UI Density",
                            subtitle = "Adjust spacing across lists and cards",
                            icon = Icons.Outlined.ViewCompact
                        ) {
                            UiDensity.entries.forEach { density ->
                                FilterChip(
                                    selected = prefs.uiDensity == density,
                                    onClick = { viewModel.setUiDensity(density) },
                                    label = { Text(density.label) },
                                    modifier = Modifier.testTag("ui_density_chip_${density.name.lowercase()}")
                                )
                            }
                        }

                        PreferencesDivider()
                        PreferencesSwitchRow(
                            title = "Fluid Motion",
                            subtitle = "Smooth spring animations across tabs, sheets, and previews",
                            checked = prefs.animationsEnabled,
                            onCheckedChange = viewModel::setAnimationsEnabled,
                            testTagName = "animations_enabled_switch",
                            icon = Icons.Outlined.Animation
                        )

                        PreferencesDivider()
                        PreferencesSwitchRow(
                            title = "Reduce Motion",
                            subtitle = "Minimize transitions and visual bounce",
                            checked = prefs.reducedMotion,
                            onCheckedChange = viewModel::setReducedMotion,
                            testTagName = "reduce_motion_switch",
                            icon = Icons.Outlined.SlowMotionVideo
                        )

                        PreferencesDivider()
                        PreferencesSwitchRow(
                            title = stringResource(R.string.settings_dock_haptics),
                            subtitle = stringResource(R.string.settings_dock_haptics_desc),
                            checked = prefs.dockSwipeHaptics,
                            onCheckedChange = viewModel::setDockSwipeHaptics,
                            testTagName = "dock_haptics_switch",
                            icon = Icons.Outlined.TouchApp
                        )
                    }
                }

                item(key = "appearance_app_icon") {
                    PreferencesGroup(
                        title = "App Icon",
                        testTagName = "settings_appearance_icon_group"
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 18.dp)
                        ) {
                            Text(
                                text = "Launcher Icon Style",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Active: ${prefs.appIconVariant.title}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("active_app_icon_label")
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            AppIconSelectorRow(
                                selectedVariant = prefs.appIconVariant,
                                onSelectVariant = viewModel::setAppIconVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCustomColorDialog) {
        CustomAccentColorDialog(
            initialArgb = prefs.customAccentColorArgb,
            onApply = { chosenArgb ->
                viewModel.setCustomAccentColor(chosenArgb)
                showCustomColorDialog = false
            },
            onDismiss = { showCustomColorDialog = false }
        )
    }
}

@Composable
private fun CustomAccentColorDialog(
    initialArgb: Long,
    onApply: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val initialHsl = remember(initialArgb) {
        FloatArray(3).also { ColorUtils.colorToHSL(initialArgb.toInt(), it) }
    }
    var hue by remember { mutableFloatStateOf(initialHsl[0]) }
    var saturation by remember { mutableFloatStateOf(initialHsl[1].coerceIn(0.35f, 0.90f)) }
    val previewColorInt = remember(hue, saturation) {
        ColorUtils.HSLToColor(floatArrayOf(hue, saturation, 0.48f))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom Accent Color") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(previewColorInt),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.size(44.dp)
                    ) {}
                    Text(
                        text = "Applies across headers, icons, and interactive controls.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Quick Swatches
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    CustomAccentSwatches.forEach { swatchArgb ->
                        val swatchColor = Color(swatchArgb.toInt())
                        val isSelected = kotlin.math.abs(
                            swatchColor.toArgb() - previewColorInt
                        ) < 0x050505
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .clickable {
                                    val hsl = FloatArray(3)
                                    ColorUtils.colorToHSL(swatchArgb.toInt(), hsl)
                                    hue = hsl[0]
                                    saturation = hsl[1].coerceIn(0.35f, 0.90f)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                Column {
                    Text(
                        text = "Hue (${hue.toInt()}°)",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = hue,
                        onValueChange = { hue = it },
                        valueRange = 0f..360f
                    )
                }
                Column {
                    Text(
                        text = "Vibrancy (${(saturation * 100).toInt()}%)",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = saturation,
                        onValueChange = { saturation = it },
                        valueRange = 0.35f..0.90f
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onApply(previewColorInt.toLong() and 0xFFFFFFFFL) },
                modifier = Modifier.testTag("custom_accent_apply_button")
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
