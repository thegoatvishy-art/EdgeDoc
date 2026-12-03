package com.example.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun DeveloperProfileScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun launchExternal(url: String, label: String) {
        val opened = openExternalUrl(context, url)
        if (!opened) {
            scope.launch {
                snackbarHostState.showSnackbar("No browser app found to open $label.")
            }
        }
    }

    Scaffold(
        topBar = {
            PreferencesTopBar(
                title = "Developer Profile",
                onBack = onBack,
                backButtonTestTag = "developer_back_button"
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
                    .testTag("developer_profile_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                item(key = "developer_identity_card") {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .size(80.dp)
                                    .testTag("developer_avatar_initials")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = DeveloperLinks.DEVELOPER_NAME.take(1).uppercase(),
                                        style = MaterialTheme.typography.headlineLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Text(
                                text = DeveloperLinks.DEVELOPER_NAME,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("developer_profile_name")
                            )
                            Text(
                                text = "Creator & Android Developer of EdgeDoc",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                item(key = "developer_links_group") {
                    PreferencesGroup(
                        title = "Connect & Repositories",
                        testTagName = "developer_social_group"
                    ) {
                        PreferencesRow(
                            icon = InstagramBrandIcon,
                            title = "Instagram",
                            subtitle = DeveloperLinks.INSTAGRAM_URL,
                            onClick = { launchExternal(DeveloperLinks.INSTAGRAM_URL, "Instagram") },
                            testTagName = "developer_instagram_row"
                        )
                        PreferencesDivider()
                        PreferencesRow(
                            icon = GitHubBrandIcon,
                            title = "GitHub",
                            subtitle = DeveloperLinks.GITHUB_URL,
                            onClick = { launchExternal(DeveloperLinks.GITHUB_URL, "GitHub") },
                            testTagName = "developer_github_row"
                        )
                    }
                }
            }
        }
    }
}
