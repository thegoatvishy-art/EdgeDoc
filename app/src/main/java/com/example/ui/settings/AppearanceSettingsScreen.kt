package com.example.ui.settings

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.preferences.AccentPalette
import com.example.data.preferences.ThemeMode
import com.example.data.preferences.UiDensity
import com.example.ui.theme.AmoledBackground
import com.example.ui.theme.AmoledOutline
import com.example.ui.theme.AmoledSurfaceContainer
import com.example.ui.theme.LocalReduceMotion
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceContainer
import com.example.ui.theme.PaperBackground
import com.example.ui.theme.PaperSurfaceLowest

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
                        ThemeModeSelectorSection(
                            selectedMode = prefs.themeMode,
                            onSelectMode = viewModel::setThemeMode
                        )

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
private fun ThemeModeSelectorSection(
    selectedMode: ThemeMode,
    onSelectMode: (ThemeMode) -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    val activeLabel = when (selectedMode) {
        ThemeMode.LIGHT -> stringResource(R.string.theme_light)
        ThemeMode.DARK -> stringResource(R.string.theme_dark)
        ThemeMode.AMOLED -> stringResource(R.string.theme_amoled)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("appearance_theme_selector_section")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.DarkMode,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_theme_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.settings_theme_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = activeLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("active_theme_mode_label")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ThemeMode.entries.forEach { mode ->
                val isSelected = selectedMode == mode
                val interactionSource = remember { MutableInteractionSource() }
                val label = when (mode) {
                    ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                    ThemeMode.DARK -> stringResource(R.string.theme_dark)
                    ThemeMode.AMOLED -> stringResource(R.string.theme_amoled)
                }
                val icon = when (mode) {
                    ThemeMode.LIGHT -> Icons.Outlined.LightMode
                    ThemeMode.DARK -> Icons.Outlined.DarkMode
                    ThemeMode.AMOLED -> Icons.Outlined.Contrast
                }
                val previewBg = when (mode) {
                    ThemeMode.LIGHT -> PaperBackground
                    ThemeMode.DARK -> ObsidianBackground
                    ThemeMode.AMOLED -> AmoledBackground
                }
                val previewSurface = when (mode) {
                    ThemeMode.LIGHT -> PaperSurfaceLowest
                    ThemeMode.DARK -> ObsidianSurfaceContainer
                    ThemeMode.AMOLED -> AmoledSurfaceContainer
                }
                val previewBorder = when (mode) {
                    ThemeMode.LIGHT -> Color(0xFFD8E0EC)
                    ThemeMode.DARK -> ObsidianOutline
                    ThemeMode.AMOLED -> AmoledOutline
                }
                val previewContent = when (mode) {
                    ThemeMode.LIGHT -> Color(0xFF0F172A)
                    ThemeMode.DARK -> Color(0xFFF1F5F9)
                    ThemeMode.AMOLED -> Color(0xFFF8FAFC)
                }

                val scale by animateFloatAsState(
                    targetValue = if (isSelected && !reduceMotion) 1.02f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.72f),
                    label = "theme_card_scale"
                )
                val borderColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                    },
                    label = "theme_card_border"
                )
                val containerColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    label = "theme_card_container"
                )

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = containerColor,
                    border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .scale(scale)
                        .clip(RoundedCornerShape(18.dp))
                        .semantics { selected = isSelected }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = ripple(),
                            role = Role.RadioButton,
                            onClick = { onSelectMode(mode) }
                        )
                        .testTag("theme_chip_${mode.name.lowercase()}")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(previewBg)
                                .border(1.dp, previewBorder, RoundedCornerShape(12.dp))
                                .padding(6.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .height(22.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(previewSurface)
                                    .padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(previewContent.copy(alpha = 0.4f))
                                )
                            }

                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = previewContent.copy(alpha = 0.9f),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .size(14.dp)
                            )

                            if (isSelected) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(18.dp)
                                        .testTag("theme_selected_badge_${mode.name.lowercase()}")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = "Selected theme",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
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
