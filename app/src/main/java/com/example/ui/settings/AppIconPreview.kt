package com.example.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.preferences.AppIconVariant
import com.example.ui.theme.LocalReduceMotion

object DeveloperLinks {
    const val DEVELOPER_NAME = "vishay"
    const val INSTAGRAM_HANDLE = "@vishuuuu_6873"
    const val INSTAGRAM_URL = "https://www.instagram.com/vishuuuu_6873"
    const val GITHUB_HANDLE = "@thegoatvishy-art"
    const val GITHUB_URL = "https://github.com/thegoatvishy-art"
    const val SUPPORT_TITLE = "Support EdgeDoc"
    const val SUPPORT_DESCRIPTION = "If you find EdgeDoc useful, you can support its continued development."
    const val SUPPORT_BUTTON_LABEL = "Buy Me a Coffee"
    const val BUY_ME_A_COFFEE_URL = "https://buymeacoffee.com/Thegoatvishy"
}

fun openExternalUrl(context: Context, url: String): Boolean {
    return runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

@Composable
fun EdgeDocAppIconArt(
    variant: AppIconVariant,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 2.dp,
        shadowElevation = 2.dp,
        modifier = modifier
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // 1. Background gradient + radial atmosphere matching adaptive background layers
            when (variant) {
                AppIconVariant.FLUENT_GLASS -> {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF091229), Color(0xFF153472), Color(0xFF0284C7)),
                            start = Offset.Zero,
                            end = Offset(w, h)
                        )
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x5538BDF8), Color.Transparent),
                            center = Offset(w * 0.24f, h * 0.22f),
                            radius = w * 0.72f
                        ),
                        center = Offset(w * 0.24f, h * 0.22f),
                        radius = w * 0.72f
                    )
                }

                AppIconVariant.SOFT_GLASS -> {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF312E81), Color(0xFF4F46E5), Color(0xFF0D9488)),
                            start = Offset.Zero,
                            end = Offset(w, h)
                        )
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x58A5B4FC), Color.Transparent),
                            center = Offset(w * 0.28f, h * 0.24f),
                            radius = w * 0.65f
                        ),
                        center = Offset(w * 0.28f, h * 0.24f),
                        radius = w * 0.65f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x505EEAD4), Color.Transparent),
                            center = Offset(w * 0.78f, h * 0.80f),
                            radius = w * 0.60f
                        ),
                        center = Offset(w * 0.78f, h * 0.80f),
                        radius = w * 0.60f
                    )
                }

                AppIconVariant.FROSTED_GLASS -> {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF090D16), Color(0xFF1E293B), Color(0xFF334155)),
                            start = Offset.Zero,
                            end = Offset(w, h)
                        )
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x5C7DD3FC), Color.Transparent),
                            center = Offset(w * 0.34f, h * 0.30f),
                            radius = w * 0.62f
                        ),
                        center = Offset(w * 0.34f, h * 0.30f),
                        radius = w * 0.62f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x4EA78BFA), Color.Transparent),
                            center = Offset(w * 0.76f, h * 0.76f),
                            radius = w * 0.56f
                        ),
                        center = Offset(w * 0.76f, h * 0.76f),
                        radius = w * 0.56f
                    )
                }
            }

            // 2. Back tilted translucent glass sheet
            val backRotation = when (variant) {
                AppIconVariant.FLUENT_GLASS -> -8f
                AppIconVariant.SOFT_GLASS -> -6f
                AppIconVariant.FROSTED_GLASS -> -7f
            }
            val backBrush = when (variant) {
                AppIconVariant.FLUENT_GLASS -> Brush.linearGradient(
                    colors = listOf(Color(0x9038BDF8), Color(0x480EA5E9))
                )
                AppIconVariant.SOFT_GLASS -> Brush.linearGradient(
                    colors = listOf(Color(0xA85EEAD4), Color(0x662DD4BF))
                )
                AppIconVariant.FROSTED_GLASS -> Brush.linearGradient(
                    colors = listOf(Color(0x4DFFFFFF), Color(0x1ECBD5E1))
                )
            }
            val backBorderColor = when (variant) {
                AppIconVariant.FLUENT_GLASS -> Color(0xAA7DD3FC)
                AppIconVariant.SOFT_GLASS -> Color(0xB8CCFBF1)
                AppIconVariant.FROSTED_GLASS -> Color(0x88E2E8F0)
            }

            rotate(degrees = backRotation, pivot = Offset(w * 0.48f, h * 0.52f)) {
                val backLeft = w * 0.21f
                val backTop = h * 0.20f
                val backW = w * 0.47f
                val backH = h * 0.61f
                val backRadius = CornerRadius(w * 0.08f, w * 0.08f)
                drawRoundRect(
                    brush = backBrush,
                    topLeft = Offset(backLeft, backTop),
                    size = Size(backW, backH),
                    cornerRadius = backRadius
                )
                drawRoundRect(
                    color = backBorderColor,
                    topLeft = Offset(backLeft, backTop),
                    size = Size(backW, backH),
                    cornerRadius = backRadius,
                    style = Stroke(width = w * 0.016f)
                )
            }

            // 3. Primary EdgeDoc folded-corner glass document
            val docLeft = w * 0.29f
            val docTop = h * 0.17f
            val docRight = w * 0.78f
            val docBottom = h * 0.82f
            val fold = w * 0.155f
            val r = w * 0.075f

            val docPath = Path().apply {
                moveTo(docLeft + r, docTop)
                lineTo(docRight - fold, docTop)
                lineTo(docRight, docTop + fold)
                lineTo(docRight, docBottom - r)
                quadraticTo(docRight, docBottom, docRight - r, docBottom)
                lineTo(docLeft + r, docBottom)
                quadraticTo(docLeft, docBottom, docLeft, docBottom - r)
                lineTo(docLeft, docTop + r)
                quadraticTo(docLeft, docTop, docLeft + r, docTop)
                close()
            }

            // Ambient shadow
            drawPath(
                path = Path().apply {
                    addPath(docPath, Offset(0f, h * 0.025f))
                },
                color = Color(0x45020817)
            )

            val frontBrush = when (variant) {
                AppIconVariant.FLUENT_GLASS -> Brush.linearGradient(
                    colors = listOf(Color(0xF7FFFFFF), Color(0xE0E0F2FE), Color(0xCCBAE6FD)),
                    start = Offset(docLeft, docTop),
                    end = Offset(docRight, docBottom)
                )
                AppIconVariant.SOFT_GLASS -> Brush.linearGradient(
                    colors = listOf(Color(0xFAFFFFFF), Color(0xEDE0E7FF), Color(0xD9CCFBF1)),
                    start = Offset(docLeft, docTop),
                    end = Offset(docRight, docBottom)
                )
                AppIconVariant.FROSTED_GLASS -> Brush.linearGradient(
                    colors = listOf(Color(0x88FFFFFF), Color(0x52E2E8F0), Color(0x38CBD5E1)),
                    start = Offset(docLeft, docTop),
                    end = Offset(docRight, docBottom)
                )
            }
            drawPath(path = docPath, brush = frontBrush)

            // Frosted diagonal sheen on Frosted Glass
            if (variant == AppIconVariant.FROSTED_GLASS) {
                val sheenPath = Path().apply {
                    moveTo(docLeft, docTop + h * 0.14f)
                    lineTo(docRight - fold - w * 0.04f, docTop)
                    lineTo(docRight - fold + w * 0.04f, docTop + fold * 0.55f)
                    lineTo(docLeft, docTop + h * 0.28f)
                    close()
                }
                drawPath(
                    path = sheenPath,
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0x44FFFFFF), Color.Transparent),
                        start = Offset(docLeft, docTop + h * 0.10f),
                        end = Offset(docRight * 0.8f, docTop + h * 0.30f)
                    )
                )
            }

            val rimColor = when (variant) {
                AppIconVariant.FLUENT_GLASS -> Color(0xE6FFFFFF)
                AppIconVariant.SOFT_GLASS -> Color(0xEEFFFFFF)
                AppIconVariant.FROSTED_GLASS -> Color(0xF0FFFFFF)
            }
            drawPath(
                path = docPath,
                color = rimColor,
                style = Stroke(width = w * 0.019f)
            )

            // Dog-ear folded corner flap
            val flapPath = Path().apply {
                moveTo(docRight - fold, docTop)
                lineTo(docRight - fold, docTop + fold - w * 0.03f)
                quadraticTo(
                    docRight - fold,
                    docTop + fold,
                    docRight - fold + w * 0.03f,
                    docTop + fold
                )
                lineTo(docRight, docTop + fold)
                close()
            }
            val flapBrush = when (variant) {
                AppIconVariant.FLUENT_GLASS -> Brush.linearGradient(
                    colors = listOf(Color(0xFFBAE6FD), Color(0xFF38BDF8)),
                    start = Offset(docRight - fold, docTop),
                    end = Offset(docRight, docTop + fold)
                )
                AppIconVariant.SOFT_GLASS -> Brush.linearGradient(
                    colors = listOf(Color(0xFF99F6E4), Color(0xFF14B8A6)),
                    start = Offset(docRight - fold, docTop),
                    end = Offset(docRight, docTop + fold)
                )
                AppIconVariant.FROSTED_GLASS -> Brush.linearGradient(
                    colors = listOf(Color(0xE0FFFFFF), Color(0x8894A3B8)),
                    start = Offset(docRight - fold, docTop),
                    end = Offset(docRight, docTop + fold)
                )
            }
            drawPath(path = flapPath, brush = flapBrush)

            // 4. Precision EdgeDoc header pill + structural document lines + edge mark
            val contentLeft = docLeft + w * 0.075f
            val headerBrush = when (variant) {
                AppIconVariant.FLUENT_GLASS -> Brush.linearGradient(
                    colors = listOf(Color(0xFF0284C7), Color(0xFF38BDF8))
                )
                AppIconVariant.SOFT_GLASS -> Brush.linearGradient(
                    colors = listOf(Color(0xFF4F46E5), Color(0xFF0D9488))
                )
                AppIconVariant.FROSTED_GLASS -> Brush.linearGradient(
                    colors = listOf(Color(0xF5FFFFFF), Color(0xDDF8FAFC))
                )
            }
            drawRoundRect(
                brush = headerBrush,
                topLeft = Offset(contentLeft, docTop + h * 0.21f),
                size = Size(w * 0.26f, h * 0.06f),
                cornerRadius = CornerRadius(h * 0.03f, h * 0.03f)
            )

            val linePrimaryColor = when (variant) {
                AppIconVariant.FLUENT_GLASS -> Color(0x941E3A8A)
                AppIconVariant.SOFT_GLASS -> Color(0x88312E81)
                AppIconVariant.FROSTED_GLASS -> Color(0xD9FFFFFF)
            }
            val lineSecondaryColor = when (variant) {
                AppIconVariant.FLUENT_GLASS -> Color(0x661E3A8A)
                AppIconVariant.SOFT_GLASS -> Color(0x5C312E81)
                AppIconVariant.FROSTED_GLASS -> Color(0x9EFFFFFF)
            }

            drawRoundRect(
                color = linePrimaryColor,
                topLeft = Offset(contentLeft, docTop + h * 0.33f),
                size = Size(w * 0.31f, h * 0.048f),
                cornerRadius = CornerRadius(h * 0.024f, h * 0.024f)
            )
            drawRoundRect(
                color = lineSecondaryColor,
                topLeft = Offset(contentLeft, docTop + h * 0.425f),
                size = Size(w * 0.22f, h * 0.048f),
                cornerRadius = CornerRadius(h * 0.024f, h * 0.024f)
            )

            // Signature edge bracket / dot in lower right of card
            if (variant == AppIconVariant.SOFT_GLASS) {
                drawCircle(
                    color = Color(0xFF14B8A6),
                    radius = w * 0.042f,
                    center = Offset(docRight - w * 0.11f, docBottom - h * 0.11f)
                )
            } else {
                val bracketColor = if (variant == AppIconVariant.FLUENT_GLASS) {
                    Color(0xFF0284C7)
                } else {
                    Color(0xF0E0F2FE)
                }
                val bracket = Path().apply {
                    moveTo(docRight - w * 0.17f, docBottom - h * 0.085f)
                    lineTo(docRight - w * 0.115f, docBottom - h * 0.085f)
                    quadraticTo(
                        docRight - w * 0.085f,
                        docBottom - h * 0.085f,
                        docRight - w * 0.085f,
                        docBottom - h * 0.115f
                    )
                    lineTo(docRight - w * 0.085f, docBottom - h * 0.17f)
                }
                drawPath(
                    path = bracket,
                    color = bracketColor,
                    style = Stroke(
                        width = w * 0.028f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}

@Composable
fun AppIconSelectorRow(
    selectedVariant: AppIconVariant,
    onSelectVariant: (AppIconVariant) -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AppIconVariant.entries.forEach { variant ->
            val selected = variant == selectedVariant
            val interactionSource = remember { MutableInteractionSource() }
            val scale by animateFloatAsState(
                targetValue = if (selected && !reduceMotion) 1.02f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.72f),
                label = "icon_card_scale"
            )
            val borderColor by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                },
                label = "icon_card_border"
            )
            val containerColor by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                label = "icon_card_container"
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = containerColor,
                border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
                modifier = Modifier
                    .weight(1f)
                    .scale(scale)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(
                        interactionSource = interactionSource,
                        indication = ripple(),
                        onClick = { onSelectVariant(variant) }
                    )
                    .testTag("app_icon_option_${variant.id}")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        EdgeDocAppIconArt(
                            variant = variant,
                            modifier = Modifier.size(64.dp)
                        )
                        if (selected) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(2.dp)
                                    .size(22.dp)
                                    .testTag("app_icon_selected_badge_${variant.id}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "Selected icon",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = variant.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = variant.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        minLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

val InstagramBrandIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Instagram",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            // Outer rounded square (2..22)
            moveTo(7f, 2f)
            lineTo(17f, 2f)
            quadTo(22f, 2f, 22f, 7f)
            lineTo(22f, 17f)
            quadTo(22f, 22f, 17f, 22f)
            lineTo(7f, 22f)
            quadTo(2f, 22f, 2f, 17f)
            lineTo(2f, 7f)
            quadTo(2f, 2f, 7f, 2f)
            close()
        }
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f
        ) {
            // Inner camera lens circle centered at (12, 12), r=4.2
            moveTo(16.2f, 12f)
            arcTo(4.2f, 4.2f, 0f, isMoreThanHalf = true, isPositiveArc = true, 7.8f, 12f)
            arcTo(4.2f, 4.2f, 0f, isMoreThanHalf = true, isPositiveArc = true, 16.2f, 12f)
        }
        path(fill = SolidColor(Color.Black)) {
            // Viewfinder dot at (17.5, 6.5)
            moveTo(18.6f, 6.5f)
            arcTo(1.1f, 1.1f, 0f, isMoreThanHalf = true, isPositiveArc = true, 16.4f, 6.5f)
            arcTo(1.1f, 1.1f, 0f, isMoreThanHalf = true, isPositiveArc = true, 18.6f, 6.5f)
        }
    }.build()
}

val GitHubBrandIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "GitHub",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 2f)
            curveTo(6.475f, 2f, 2f, 6.475f, 2f, 12f)
            curveTo(2f, 16.425f, 4.862f, 20.162f, 8.838f, 21.488f)
            curveTo(9.338f, 21.575f, 9.525f, 21.275f, 9.525f, 21.012f)
            curveTo(9.525f, 20.775f, 9.512f, 19.988f, 9.512f, 19.15f)
            curveTo(7f, 19.612f, 6.35f, 18.538f, 6.15f, 17.975f)
            curveTo(6.038f, 17.688f, 5.55f, 16.8f, 5.125f, 16.562f)
            curveTo(4.775f, 16.375f, 4.275f, 15.912f, 5.112f, 15.9f)
            curveTo(5.9f, 15.888f, 6.462f, 16.625f, 6.65f, 16.925f)
            curveTo(7.55f, 18.438f, 8.988f, 18.012f, 9.562f, 17.75f)
            curveTo(9.65f, 17.1f, 9.912f, 16.662f, 10.2f, 16.412f)
            curveTo(7.975f, 16.162f, 5.65f, 15.3f, 5.65f, 11.475f)
            curveTo(5.65f, 10.388f, 6.038f, 9.488f, 6.675f, 8.788f)
            curveTo(6.575f, 8.538f, 6.225f, 7.512f, 6.775f, 6.138f)
            curveTo(6.775f, 6.138f, 7.612f, 5.875f, 9.525f, 7.162f)
            curveTo(10.325f, 6.938f, 11.175f, 6.825f, 12.025f, 6.825f)
            curveTo(12.875f, 6.825f, 13.725f, 6.938f, 14.525f, 7.162f)
            curveTo(16.438f, 5.862f, 17.275f, 6.138f, 17.275f, 6.138f)
            curveTo(17.825f, 7.512f, 17.475f, 8.538f, 17.375f, 8.788f)
            curveTo(18.012f, 9.488f, 18.4f, 10.375f, 18.4f, 11.475f)
            curveTo(18.4f, 15.312f, 16.062f, 16.162f, 13.838f, 16.412f)
            curveTo(14.2f, 16.725f, 14.512f, 17.325f, 14.512f, 18.262f)
            curveTo(14.512f, 19.6f, 14.5f, 20.675f, 14.5f, 21.012f)
            curveTo(14.5f, 21.275f, 14.688f, 21.588f, 15.188f, 21.488f)
            curveTo(19.138f, 20.162f, 22f, 16.412f, 22f, 12f)
            curveTo(22f, 6.475f, 17.525f, 2f, 12f, 2f)
            close()
        }
    }.build()
}
