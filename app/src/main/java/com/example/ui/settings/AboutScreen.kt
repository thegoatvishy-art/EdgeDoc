package com.example.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.preferences.AppIconVariant
import com.example.data.update.AppUpdateState
import com.example.data.update.InstalledVersionInfo

private data class OpenSourceLicenseEntry(
    val libraryName: String,
    val licenseName: String,
    val description: String
)

private val EdgeDocLicenses = listOf(
    OpenSourceLicenseEntry(
        libraryName = "Jetpack Compose, Material 3, Room, DataStore & Navigation",
        licenseName = "Apache License 2.0",
        description = "AndroidX UI, lifecycle, local database, preferences, and navigation libraries."
    ),
    OpenSourceLicenseEntry(
        libraryName = "CameraX",
        licenseName = "Apache License 2.0",
        description = "On-device camera capture pipeline for OCR and document scanning."
    ),
    OpenSourceLicenseEntry(
        libraryName = "Tesseract4Android & tessdata_fast",
        licenseName = "Apache License 2.0",
        description = "Offline optical character recognition engine and downloadable script models."
    ),
    OpenSourceLicenseEntry(
        libraryName = "PdfBox-Android",
        licenseName = "Apache License 2.0",
        description = "Local PDF structure inspection, embedded text coordinates, TOC outlines, and signing."
    ),
    OpenSourceLicenseEntry(
        libraryName = "Square OkHttp",
        licenseName = "Apache License 2.0",
        description = "Optional HTTPS client for downloading OCR language packs and user-opened online PDFs."
    ),
    OpenSourceLicenseEntry(
        libraryName = "Plus Jakarta Sans, Lora & JetBrains Mono",
        licenseName = "SIL Open Font License 1.1",
        description = "Bundled typography families for UI, editorial notes, and technical labels."
    )
)

@Composable
fun AboutScreen(
    selectedAppIcon: AppIconVariant = AppIconVariant.DEFAULT,
    appUpdateState: AppUpdateState = AppUpdateState.Idle(),
    statusMessage: String? = null,
    onClearStatusMessage: (() -> Unit)? = null,
    onCheckForUpdates: () -> Unit = {},
    onReviewUpdate: (() -> Unit)? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val installedVersion = remember(context) { InstalledVersionInfo.read(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(statusMessage)
            onClearStatusMessage?.invoke()
        }
    }

    Scaffold(
        topBar = {
            PreferencesTopBar(
                title = "About EdgeDoc",
                onBack = onBack,
                backButtonTestTag = "about_back_button"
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
                    .testTag("about_screen_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                item(key = "about_hero") {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            EdgeDocAppIconArt(
                                variant = selectedAppIcon,
                                modifier = Modifier
                                    .size(78.dp)
                                    .testTag("about_app_icon")
                            )
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "Version ${installedVersion.versionName} (${installedVersion.versionCode})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                        .testTag("about_version_badge")
                                )
                            }
                            Text(
                                text = "Lightweight offline productivity suite uniting PDF viewing & annotation, interactive OCR text extraction, rich formatting notes, document scanning, and unified search.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                item(key = "about_updates") {
                    val updateSubtitle = when (appUpdateState) {
                        is AppUpdateState.Checking -> "Checking GitHub Releases…"
                        is AppUpdateState.UpdateAvailable ->
                            "Update v${appUpdateState.manifest.versionName} available · Tap to review"
                        is AppUpdateState.Downloading ->
                            "Downloading v${appUpdateState.manifest.versionName} (${(appUpdateState.progress * 100).toInt()}%)"
                        is AppUpdateState.ReadyToInstall ->
                            "v${appUpdateState.manifest.versionName} ready · Tap to install"
                        is AppUpdateState.UpToDate ->
                            "EdgeDoc v${installedVersion.versionName} is up to date · Tap to recheck"
                        is AppUpdateState.Error -> appUpdateState.message
                        is AppUpdateState.NotConfigured -> appUpdateState.detail
                        is AppUpdateState.Idle -> "Check GitHub Releases for new EdgeDoc updates"
                    }
                    PreferencesGroup(
                        title = "Updates",
                        testTagName = "about_updates_group"
                    ) {
                        PreferencesRow(
                            icon = Icons.Outlined.SystemUpdate,
                            title = "Check for Updates",
                            subtitle = updateSubtitle,
                            onClick = {
                                when (appUpdateState) {
                                    is AppUpdateState.UpdateAvailable,
                                    is AppUpdateState.Downloading,
                                    is AppUpdateState.ReadyToInstall -> {
                                        (onReviewUpdate ?: onCheckForUpdates).invoke()
                                    }
                                    is AppUpdateState.Checking -> Unit
                                    else -> onCheckForUpdates()
                                }
                            },
                            testTagName = "about_check_updates_row",
                            trailingContent = when (appUpdateState) {
                                is AppUpdateState.Checking -> {
                                    {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .testTag("about_updates_checking_indicator")
                                        )
                                    }
                                }
                                is AppUpdateState.UpdateAvailable,
                                is AppUpdateState.ReadyToInstall -> {
                                    {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = if (appUpdateState is AppUpdateState.ReadyToInstall) "Ready" else "New",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                                else -> null
                            }
                        )
                    }
                }

                item(key = "about_credits") {
                    PreferencesGroup(
                        title = "Credits & Privacy",
                        testTagName = "about_credits_group"
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Column {
                                Text(
                                    text = "Developer Credit",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = DeveloperLinks.DEVELOPER_NAME,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.testTag("about_developer_name")
                                )
                            }
                        }

                        PreferencesDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "Privacy & Offline Processing",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "All PDF rendering, OCR recognition, document scanning, notes, and search run locally on your device. No analytics, tracking SDKs, or cloud uploads are embedded.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        PreferencesDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Verified,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Column {
                                Text(
                                    text = "Package Identifier",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = BuildConfig.APPLICATION_ID,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }

                item(key = "about_licenses") {
                    PreferencesGroup(
                        title = "Open-Source Licenses",
                        testTagName = "about_licenses_card"
                    ) {
                        EdgeDocLicenses.forEachIndexed { index, entry ->
                            if (index > 0) {
                                PreferencesDivider()
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = entry.libraryName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = entry.licenseName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = entry.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                item(key = "about_summary_footer") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            text = "EdgeDoc · Offline-first Android Utility",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
