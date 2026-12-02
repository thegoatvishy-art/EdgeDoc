package com.example.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.EdgeDocMotion
import com.example.ui.theme.LocalReduceMotion
import com.example.ui.theme.jellyPressScale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class TopLevelDestination(
    val routeKey: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    PDF(
        routeKey = "pdf",
        labelRes = R.string.nav_pdf,
        selectedIcon = Icons.Filled.Description,
        unselectedIcon = Icons.Outlined.Description
    ),
    OCR(
        routeKey = "ocr",
        labelRes = R.string.nav_ocr,
        selectedIcon = Icons.Filled.TextFields,
        unselectedIcon = Icons.Outlined.TextFields
    ),
    NOTES(
        routeKey = "notes",
        labelRes = R.string.nav_notes,
        selectedIcon = Icons.Filled.EditNote,
        unselectedIcon = Icons.Outlined.EditNote
    ),
    SCANNER(
        routeKey = "scanner",
        labelRes = R.string.nav_scanner,
        selectedIcon = Icons.Filled.DocumentScanner,
        unselectedIcon = Icons.Outlined.DocumentScanner
    ),
    SEARCH(
        routeKey = "search",
        labelRes = R.string.nav_search,
        selectedIcon = Icons.Filled.Search,
        unselectedIcon = Icons.Outlined.Search
    )
}

data class FloatingDockStyle(
    val pillBackground: Color,
    val pillBorder: Color,
    val activeIndicator: Color,
    val activeIcon: Color,
    val inactiveIcon: Color,
    val searchCircleBg: Color,
    val searchCircleActiveBg: Color,
    val searchActiveRing: Color,
    val searchIcon: Color,
    val searchActiveIcon: Color
)

@Composable
fun rememberFloatingDockStyle(): FloatingDockStyle {
    val cs = MaterialTheme.colorScheme
    return FloatingDockStyle(
        pillBackground = cs.surfaceContainerHigh,
        pillBorder = cs.outlineVariant.copy(alpha = 0.65f),
        activeIndicator = cs.primaryContainer,
        activeIcon = cs.onPrimaryContainer,
        inactiveIcon = cs.onSurfaceVariant,
        searchCircleBg = cs.primary,
        searchCircleActiveBg = cs.tertiary,
        searchActiveRing = cs.tertiaryContainer,
        searchIcon = cs.onPrimary,
        searchActiveIcon = cs.onTertiary
    )
}

internal fun performDockHoldHaptic(view: View, enabled: Boolean) {
    if (!enabled) return
    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
}

internal fun performDockTickHaptic(view: View, enabled: Boolean) {
    if (!enabled) return
    val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        HapticFeedbackConstants.SEGMENT_TICK
    } else {
        HapticFeedbackConstants.CLOCK_TICK
    }
    view.performHapticFeedback(flag)
}

@Composable
fun FloatingPillBottomBar(
    currentRouteKey: String,
    onSelectDestination: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
    pagerProgress: Float? = null,
    hapticsEnabled: Boolean = true,
    onScrubProgress: ((Float) -> Unit)? = null,
    onScrubFinished: ((TopLevelDestination) -> Unit)? = null
) {
    val dockStyle = rememberFloatingDockStyle()
    val view = LocalView.current
    val density = LocalDensity.current
    val primaryDestinations = remember {
        listOf(
            TopLevelDestination.PDF,
            TopLevelDestination.OCR,
            TopLevelDestination.NOTES,
            TopLevelDestination.SCANNER
        )
    }
    val maxSlot = primaryDestinations.lastIndex
    val maxFraction = maxSlot.toFloat()
    val isSearchSelected = currentRouteKey == TopLevelDestination.SEARCH.routeKey
    val selectedIndex = primaryDestinations.indexOfFirst { it.routeKey == currentRouteKey }
        .takeIf { it >= 0 } ?: 0

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableStateOf<Float?>(null) }

    val reduceMotion = LocalReduceMotion.current

    val animatedFallbackFraction by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = EdgeDocMotion.panelSpring(reduceMotion),
        label = "dock_pill_fraction"
    )

    val effectiveFraction = when {
        scrubFraction != null -> scrubFraction!!.coerceIn(0f, maxFraction)
        pagerProgress != null && !isSearchSelected -> pagerProgress.coerceIn(0f, maxFraction)
        else -> animatedFallbackFraction
    }

    val indicatorAlpha by animateFloatAsState(
        targetValue = if (isSearchSelected && !isScrubbing) 0f else 1f,
        animationSpec = EdgeDocMotion.panelSpring(reduceMotion),
        label = "dock_indicator_alpha"
    )
    val indicatorScale by animateFloatAsState(
        targetValue = if (isScrubbing && !reduceMotion) 1.09f else 1f,
        animationSpec = EdgeDocMotion.jellySpring(reduceMotion),
        label = "dock_indicator_scale"
    )

    val tabWidthDp = 52.dp
    val tabSpacingDp = 4.dp
    val horizontalPadDp = 8.dp
    val tabWidthPx = with(density) { tabWidthDp.toPx() }
    val tabSpacingPx = with(density) { tabSpacingDp.toPx() }

    val latestHaptics by rememberUpdatedState(hapticsEnabled)
    val latestOnSelect by rememberUpdatedState(onSelectDestination)
    val latestOnScrubProgress by rememberUpdatedState(onScrubProgress)
    val latestOnScrubFinished by rememberUpdatedState(onScrubFinished)
    val latestSelectedIdx by rememberUpdatedState(selectedIndex)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Main Monet-tinted floating capsule containing PDF, Text Extractor, Notes, and PDF Scanner
            Surface(
                modifier = Modifier.height(62.dp),
                shape = CircleShape,
                color = dockStyle.pillBackground,
                shadowElevation = 10.dp,
                tonalElevation = 4.dp,
                border = BorderStroke(1.dp, dockStyle.pillBorder)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = horizontalPadDp, vertical = 5.dp)
                        .pointerInput(Unit) {
                            val stepPx = tabWidthPx + tabSpacingPx
                            fun xToFraction(x: Float): Float {
                                return ((x - tabWidthPx / 2f) / stepPx).coerceIn(0f, maxFraction)
                            }

                            awaitEachGesture {
                                val down = awaitFirstDown(
                                    requireUnconsumed = false,
                                    pass = PointerEventPass.Initial
                                )
                                val startPos = down.position
                                val startTime = System.currentTimeMillis()
                                val holdThresholdMs = 160L
                                var scrubbing = false
                                var lastSlot = xToFraction(startPos.x).roundToInt().coerceIn(0, maxSlot)

                                while (true) {
                                    val elapsed = System.currentTimeMillis() - startTime
                                    val remaining = (holdThresholdMs - elapsed).coerceAtLeast(1L)
                                    val event = if (!scrubbing) {
                                        withTimeoutOrNull(remaining) {
                                            awaitPointerEvent(PointerEventPass.Initial)
                                        }
                                    } else {
                                        awaitPointerEvent(PointerEventPass.Initial)
                                    }

                                    if (event == null) {
                                        // Long-press hold threshold reached -> engage scrub mode with haptic
                                        scrubbing = true
                                        isScrubbing = true
                                        val frac = xToFraction(startPos.x)
                                        lastSlot = frac.roundToInt().coerceIn(0, maxSlot)
                                        scrubFraction = frac
                                        performDockHoldHaptic(view, latestHaptics)
                                        latestOnScrubProgress?.invoke(frac)
                                        continue
                                    }

                                    val change = event.changes.firstOrNull { it.id == down.id }
                                        ?: event.changes.firstOrNull()
                                        ?: break

                                    if (!change.pressed) {
                                        if (scrubbing) {
                                            change.consume()
                                            val finalFrac = xToFraction(change.position.x)
                                            val finalIdx = finalFrac.roundToInt().coerceIn(0, maxSlot)
                                            if (finalIdx != latestSelectedIdx) {
                                                performDockTickHaptic(view, latestHaptics)
                                            }
                                            isScrubbing = false
                                            scrubFraction = null
                                            val targetDest = primaryDestinations[finalIdx]
                                            latestOnScrubFinished?.invoke(targetDest)
                                                ?: latestOnSelect(targetDest)
                                        }
                                        break
                                    }

                                    val dx = change.position.x - startPos.x
                                    val dy = change.position.y - startPos.y

                                    if (!scrubbing && abs(dx) > viewConfiguration.touchSlop && abs(dx) >= abs(dy)) {
                                        scrubbing = true
                                        isScrubbing = true
                                        performDockHoldHaptic(view, latestHaptics)
                                    }

                                    if (scrubbing) {
                                        change.consume()
                                        val frac = xToFraction(change.position.x)
                                        scrubFraction = frac
                                        latestOnScrubProgress?.invoke(frac)
                                        val slot = frac.roundToInt().coerceIn(0, maxSlot)
                                        if (slot != lastSlot) {
                                            lastSlot = slot
                                            performDockTickHaptic(view, latestHaptics)
                                            if (latestOnScrubProgress == null) {
                                                latestOnSelect(primaryDestinations[slot])
                                            }
                                        }
                                    }
                                }
                            }
                        }
                ) {
                    // Fluid sliding Monet active pill behind the 3 icons
                    Box(
                        modifier = Modifier
                            .offset {
                                val stepPx = tabWidthPx + tabSpacingPx
                                IntOffset(x = (effectiveFraction * stepPx).roundToInt(), y = 0)
                            }
                            .width(tabWidthDp)
                            .height(52.dp)
                            .graphicsLayer {
                                alpha = indicatorAlpha
                                scaleX = indicatorScale
                                scaleY = indicatorScale
                            }
                            .clip(CircleShape)
                            .background(dockStyle.activeIndicator)
                    )

                    Row(
                        modifier = Modifier.fillMaxHeight(),
                        horizontalArrangement = Arrangement.spacedBy(tabSpacingDp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        primaryDestinations.forEachIndexed { index, dest ->
                            val selected = !isSearchSelected && index == selectedIndex
                            val focus = if (isSearchSelected && !isScrubbing) {
                                0f
                            } else {
                                (1f - abs(effectiveFraction - index)).coerceIn(0f, 1f)
                            }
                            val iconTint = lerp(dockStyle.inactiveIcon, dockStyle.activeIcon, focus)

                            Box(
                                modifier = Modifier
                                    .height(52.dp)
                                    .width(tabWidthDp)
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable {
                                        performDockTickHaptic(view, latestHaptics)
                                        latestOnSelect(dest)
                                    }
                                    .testTag("nav_tab_${dest.routeKey}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (selected || focus > 0.55f) dest.selectedIcon else dest.unselectedIcon,
                                    contentDescription = stringResource(dest.labelRes),
                                    tint = iconTint,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Detached circular Monet primary Search button
            val searchBg by animateColorAsState(
                targetValue = if (isSearchSelected) dockStyle.searchCircleActiveBg else dockStyle.searchCircleBg,
                label = "nav_search_bg"
            )
            val searchTint by animateColorAsState(
                targetValue = if (isSearchSelected) dockStyle.searchActiveIcon else dockStyle.searchIcon,
                label = "nav_search_fg"
            )
            val searchInteraction = remember { MutableInteractionSource() }
            Surface(
                modifier = Modifier
                    .size(58.dp)
                    .minimumInteractiveComponentSize()
                    .jellyPressScale(searchInteraction, pressedScale = 0.92f)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = searchInteraction,
                        indication = androidx.compose.material3.ripple(),
                        onClick = {
                            performDockTickHaptic(view, latestHaptics)
                            latestOnSelect(TopLevelDestination.SEARCH)
                        }
                    )
                    .testTag("nav_tab_${TopLevelDestination.SEARCH.routeKey}"),
                shape = CircleShape,
                color = searchBg,
                shadowElevation = 10.dp,
                tonalElevation = 0.dp,
                border = if (isSearchSelected) BorderStroke(2.5.dp, dockStyle.searchActiveRing) else null
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = TopLevelDestination.SEARCH.unselectedIcon,
                        contentDescription = stringResource(TopLevelDestination.SEARCH.labelRes),
                        tint = searchTint,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EdgeDocTopBar(
    title: String,
    onOpenSettings: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        actions = {
            actions()
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("settings_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = stringResource(R.string.cd_settings)
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onBackground
        )
    )
}

@Composable
fun EdgeDocSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    testTagName: String = "search_input"
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(testTagName)
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("${testTagName}_clear")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Clear search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun EdgeDocEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionTestTag: String = "empty_action_button",
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag(actionTestTag)
            ) {
                Text(text = actionLabel)
            }
        }
    }
}
