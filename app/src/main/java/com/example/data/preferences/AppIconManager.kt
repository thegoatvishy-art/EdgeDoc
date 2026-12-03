package com.example.data.preferences

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import com.example.R

enum class AppIconVariant(
    val id: String,
    val title: String,
    val subtitle: String,
    val aliasClassName: String,
    @param:DrawableRes val mipmapRes: Int,
    @param:DrawableRes val roundMipmapRes: Int
) {
    FLUENT_GLASS(
        id = "fluent_glass",
        title = "Fluent Glass",
        subtitle = "Layered sapphire glass & depth",
        aliasClassName = "com.example.LauncherFluent",
        mipmapRes = R.mipmap.ic_launcher_fluent,
        roundMipmapRes = R.mipmap.ic_launcher_fluent_round
    ),
    SOFT_GLASS(
        id = "soft_glass",
        title = "Soft Glass",
        subtitle = "Material dimensional gradient",
        aliasClassName = "com.example.LauncherSoft",
        mipmapRes = R.mipmap.ic_launcher_soft,
        roundMipmapRes = R.mipmap.ic_launcher_soft_round
    ),
    FROSTED_GLASS(
        id = "frosted_glass",
        title = "Frosted Glass",
        subtitle = "Translucent obsidian crystal",
        aliasClassName = "com.example.LauncherFrosted",
        mipmapRes = R.mipmap.ic_launcher_frosted,
        roundMipmapRes = R.mipmap.ic_launcher_frosted_round
    );

    companion object {
        val DEFAULT: AppIconVariant = FLUENT_GLASS

        fun fromId(rawId: String?): AppIconVariant {
            if (rawId.isNullOrBlank()) return DEFAULT
            return entries.firstOrNull {
                it.id.equals(rawId, ignoreCase = true) || it.name.equals(rawId, ignoreCase = true)
            } ?: DEFAULT
        }
    }
}

class AppIconManager(private val context: Context) {

    fun componentNameFor(variant: AppIconVariant): ComponentName {
        return ComponentName(context.packageName, variant.aliasClassName)
    }

    fun getCurrentlyActiveVariant(): AppIconVariant {
        val pm = context.packageManager
        for (variant in AppIconVariant.entries) {
            val state = pm.getComponentEnabledSetting(componentNameFor(variant))
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return variant
            }
        }
        // Fallback when all aliases are still in manifest default state
        val fluentState = pm.getComponentEnabledSetting(componentNameFor(AppIconVariant.FLUENT_GLASS))
        if (fluentState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
            return AppIconVariant.FLUENT_GLASS
        }
        return AppIconVariant.DEFAULT
    }

    /**
     * Switches the Android launcher icon using manifest activity-alias components.
     * Enables the target alias before disabling others so the launcher never briefly
     * sees zero active launcher components, and uses DONT_KILL_APP to preserve state.
     */
    fun applyIconVariant(target: AppIconVariant): Boolean {
        val pm = context.packageManager
        val flags = PackageManager.DONT_KILL_APP
        val targetComponent = componentNameFor(target)

        return runCatching {
            val currentTargetState = pm.getComponentEnabledSetting(targetComponent)
            if (currentTargetState != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                pm.setComponentEnabledSetting(
                    targetComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    flags
                )
            }

            for (variant in AppIconVariant.entries) {
                if (variant == target) continue
                val otherComponent = componentNameFor(variant)
                val otherState = pm.getComponentEnabledSetting(otherComponent)
                val effectivelyEnabled = otherState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                    (otherState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && variant == AppIconVariant.FLUENT_GLASS)
                if (effectivelyEnabled || otherState != PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                    pm.setComponentEnabledSetting(
                        otherComponent,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        flags
                    )
                }
            }
            true
        }.getOrDefault(false)
    }

    fun syncIfNeeded(savedVariant: AppIconVariant) {
        val pm = context.packageManager
        val targetState = pm.getComponentEnabledSetting(componentNameFor(savedVariant))
        val targetMatches = targetState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            (targetState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && savedVariant == AppIconVariant.FLUENT_GLASS)

        val othersDisabled = AppIconVariant.entries
            .filter { it != savedVariant }
            .all { variant ->
                val state = pm.getComponentEnabledSetting(componentNameFor(variant))
                state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                    (state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && variant != AppIconVariant.FLUENT_GLASS)
            }

        if (!targetMatches || !othersDisabled) {
            applyIconVariant(savedVariant)
        }
    }
}
