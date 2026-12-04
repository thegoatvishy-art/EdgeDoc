package com.example.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.AppContainer
import com.example.data.preferences.UserPreferences
import com.example.ui.components.FloatingPillBottomBar
import com.example.ui.components.TopLevelDestination
import com.example.ui.components.performDockTickHaptic
import com.example.ui.notes.NoteEditorScreen
import com.example.ui.notes.NoteEditorViewModel
import com.example.ui.notes.NotesHomeScreen
import com.example.ui.notes.NotesListViewModel
import com.example.ui.ocr.OcrCameraScreen
import com.example.ui.ocr.OcrHistoryDetailScreen
import com.example.ui.ocr.OcrHistoryScreen
import com.example.ui.ocr.OcrHomeScreen
import com.example.ui.ocr.OcrViewModel
import com.example.ui.pdf.PdfHomeScreen
import com.example.ui.pdf.PdfHomeViewModel
import com.example.ui.pdf.PdfReaderScreen
import com.example.ui.pdf.PdfReaderViewModel
import com.example.ui.scanner.ScannerCameraScreen
import com.example.ui.scanner.ScannerEditorScreen
import com.example.ui.scanner.ScannerHomeScreen
import com.example.ui.scanner.ScannerViewModel
import com.example.ui.search.SearchViewModel
import com.example.ui.search.UnifiedSearchScreen
import com.example.ui.settings.AboutScreen
import com.example.ui.settings.AppearanceSettingsScreen
import com.example.ui.settings.BuyMeACoffeeScreen
import com.example.ui.settings.DeveloperProfileScreen
import com.example.ui.settings.ModelManagerScreen
import com.example.ui.settings.NotesSettingsScreen
import com.example.ui.settings.OcrSettingsScreen
import com.example.ui.settings.PdfSettingsScreen
import com.example.ui.settings.SettingsDestination
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import com.example.data.update.AppUpdateState
import com.example.ui.theme.EdgeDocMotion
import com.example.ui.theme.LocalReduceMotion
import com.example.ui.update.EdgeDocUpdateDialogsHost
import com.example.ui.update.FloatingUpdatePill
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable data object MainTabsRoute
@Serializable data object SearchHomeRoute
@Serializable data class PdfReaderRoute(val uri: String)
@Serializable data object OcrCameraRoute
@Serializable data object OcrHistoryRoute
@Serializable data class OcrHistoryDetailRoute(val recordId: Long)
@Serializable data class NoteEditorRoute(val noteId: Long)
@Serializable data object ScannerCameraRoute
@Serializable data object ScannerEditorRoute
@Serializable data object SettingsRoute
@Serializable data object AppearanceSettingsRoute
@Serializable data object PdfSettingsRoute
@Serializable data object OcrSettingsRoute
@Serializable data object NotesSettingsRoute
@Serializable data object ModelManagerRoute
@Serializable data object AboutRoute
@Serializable data object DeveloperProfileRoute
@Serializable data object BuyMeACoffeeRoute

@Composable
fun EdgeDocRoot(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    val prefs by container.preferencesRepository.userPreferences
        .collectAsStateWithLifecycle(initialValue = UserPreferences())
    val dockHapticsEnabled = prefs.dockSwipeHaptics
    val updateState by container.appUpdateManager.state.collectAsStateWithLifecycle()
    val updateUiSession by container.appUpdateManager.uiSession.collectAsStateWithLifecycle()

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 4 })
    var isDockScrubbing by remember { mutableStateOf(false) }

    val isMainTabs = destination?.hasRoute<MainTabsRoute>() == true || destination == null
    val isSearchHome = destination?.hasRoute<SearchHomeRoute>() == true

    val pagerProgress by remember {
        derivedStateOf {
            (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 3f)
        }
    }

    LaunchedEffect(pagerState, dockHapticsEnabled) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .drop(1)
            .collect {
                if (!isDockScrubbing) {
                    performDockTickHaptic(view, dockHapticsEnabled)
                }
            }
    }

    val currentTopLevelKey = when {
        isSearchHome -> TopLevelDestination.SEARCH.routeKey
        isMainTabs -> when (pagerState.currentPage) {
            0 -> TopLevelDestination.PDF.routeKey
            1 -> TopLevelDestination.OCR.routeKey
            2 -> TopLevelDestination.NOTES.routeKey
            else -> TopLevelDestination.SCANNER.routeKey
        }
        else -> null
    }

    val pdfHomeViewModel: PdfHomeViewModel = viewModel(
        factory = PdfHomeViewModel.Factory(
            container.pdfRepository,
            container.preferencesRepository,
            container.pdfNetworkRepository
        )
    )
    val ocrViewModel: OcrViewModel = viewModel(
        factory = OcrViewModel.Factory(
            container.ocrEngine,
            container.ocrModelManager,
            container.notesRepository,
            container.preferencesRepository,
            container.pdfNetworkRepository
        )
    )
    val notesListViewModel: NotesListViewModel = viewModel(
        factory = NotesListViewModel.Factory(
            container.notesRepository,
            container.preferencesRepository
        )
    )
    val scannerViewModel: ScannerViewModel = viewModel(
        factory = ScannerViewModel.Factory(
            container.scannerRepository,
            container.notesRepository,
            container.ocrModelManager,
            container.preferencesRepository
        )
    )

    val bottomDockReservedPadding = PaddingValues(bottom = 96.dp)
    val reduceMotion = LocalReduceMotion.current
    val fluidSpring = remember(reduceMotion) {
        EdgeDocMotion.panelSpring<Float>(reduceMotion)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        NavHost(
            navController = navController,
            startDestination = MainTabsRoute,
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            modifier = Modifier.fillMaxSize()
        ) {
            composable<MainTabsRoute> {
                BackHandler(enabled = pagerState.currentPage != 0) {
                    scope.launch {
                        pagerState.animateScrollToPage(0, animationSpec = fluidSpring)
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    when (page) {
                        0 -> PdfHomeScreen(
                            viewModel = pdfHomeViewModel,
                            onOpenPdfReader = { uri -> navController.navigate(PdfReaderRoute(uri)) },
                            onOpenSettings = { navController.navigate(SettingsRoute) },
                            bottomBarPadding = bottomDockReservedPadding
                        )

                        1 -> OcrHomeScreen(
                            viewModel = ocrViewModel,
                            onOpenCamera = { navController.navigate(OcrCameraRoute) },
                            onOpenHistory = { navController.navigate(OcrHistoryRoute) },
                            onOpenModelManager = { navController.navigate(ModelManagerRoute) },
                            onOpenNoteEditor = { noteId -> navController.navigate(NoteEditorRoute(noteId)) },
                            onOpenSettings = { navController.navigate(SettingsRoute) },
                            bottomBarPadding = bottomDockReservedPadding
                        )

                        2 -> NotesHomeScreen(
                            viewModel = notesListViewModel,
                            onCreateNote = { navController.navigate(NoteEditorRoute(0L)) },
                            onOpenNote = { noteId -> navController.navigate(NoteEditorRoute(noteId)) },
                            onOpenSettings = { navController.navigate(SettingsRoute) },
                            bottomBarPadding = bottomDockReservedPadding
                        )

                        else -> ScannerHomeScreen(
                            viewModel = scannerViewModel,
                            onOpenCamera = { navController.navigate(ScannerCameraRoute) },
                            onOpenEditor = { navController.navigate(ScannerEditorRoute) },
                            onOpenPdfReader = { uri -> navController.navigate(PdfReaderRoute(uri)) },
                            onOpenSettings = { navController.navigate(SettingsRoute) },
                            bottomBarPadding = bottomDockReservedPadding
                        )
                    }
                }
            }

            composable<ScannerCameraRoute> {
                ScannerCameraScreen(
                    viewModel = scannerViewModel,
                    onDoneToEditor = {
                        navController.navigate(ScannerEditorRoute) {
                            popUpTo<ScannerCameraRoute> { inclusive = true }
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable<ScannerEditorRoute> {
                ScannerEditorScreen(
                    viewModel = scannerViewModel,
                    onOpenCamera = { navController.navigate(ScannerCameraRoute) },
                    onOpenPdfReader = { uri -> navController.navigate(PdfReaderRoute(uri)) },
                    onOpenNoteEditor = { noteId -> navController.navigate(NoteEditorRoute(noteId)) },
                    onOpenModelManager = { navController.navigate(ModelManagerRoute) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable<OcrHistoryRoute> {
                OcrHistoryScreen(
                    viewModel = ocrViewModel,
                    onOpenRecordDetail = { recordId ->
                        navController.navigate(OcrHistoryDetailRoute(recordId))
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable<OcrHistoryDetailRoute> { entry ->
                val route = entry.toRoute<OcrHistoryDetailRoute>()
                OcrHistoryDetailScreen(
                    recordId = route.recordId,
                    viewModel = ocrViewModel,
                    onOpenNoteEditor = { noteId -> navController.navigate(NoteEditorRoute(noteId)) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable<SearchHomeRoute> {
                val vm: SearchViewModel = viewModel(
                    factory = SearchViewModel.Factory(
                        container.pdfRepository,
                        container.notesRepository
                    )
                )
                UnifiedSearchScreen(
                    viewModel = vm,
                    onOpenPdf = { uri -> navController.navigate(PdfReaderRoute(uri)) },
                    onOpenNote = { noteId -> navController.navigate(NoteEditorRoute(noteId)) },
                    onOpenOcrRecord = { ocrId ->
                        navController.navigate(OcrHistoryDetailRoute(ocrId))
                    },
                    onOpenSettings = { navController.navigate(SettingsRoute) },
                    bottomBarPadding = bottomDockReservedPadding
                )
            }

            composable<PdfReaderRoute> { entry ->
                val route = entry.toRoute<PdfReaderRoute>()
                val vm: PdfReaderViewModel = viewModel(
                    factory = PdfReaderViewModel.Factory(
                        uriString = route.uri,
                        pdfRepository = container.pdfRepository,
                        pdfAnnotationsRepository = container.pdfAnnotationsRepository,
                        pdfNetworkRepository = container.pdfNetworkRepository,
                        preferencesRepository = container.preferencesRepository
                    )
                )
                PdfReaderScreen(
                    viewModel = vm,
                    hapticsEnabled = dockHapticsEnabled,
                    onBack = { navController.popBackStack() }
                )
            }

            composable<OcrCameraRoute> {
                OcrCameraScreen(
                    onCaptured = { uri ->
                        ocrViewModel.processImage(uri, "Camera Capture")
                        navController.popBackStack()
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable<NoteEditorRoute> { entry ->
                val route = entry.toRoute<NoteEditorRoute>()
                val vm: NoteEditorViewModel = viewModel(
                    factory = NoteEditorViewModel.Factory(
                        route.noteId,
                        container.notesRepository,
                        container.pdfRepository,
                        container.preferencesRepository
                    )
                )
                NoteEditorScreen(
                    viewModel = vm,
                    onOpenAttachedPdf = { uri -> navController.navigate(PdfReaderRoute(uri)) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable<SettingsRoute> {
                SettingsScreen(
                    onOpenDestination = { dest ->
                        val route: Any = when (dest) {
                            SettingsDestination.APPEARANCE -> AppearanceSettingsRoute
                            SettingsDestination.PDF -> PdfSettingsRoute
                            SettingsDestination.OCR -> OcrSettingsRoute
                            SettingsDestination.NOTES -> NotesSettingsRoute
                            SettingsDestination.ABOUT -> AboutRoute
                            SettingsDestination.DEVELOPER_PROFILE -> DeveloperProfileRoute
                            SettingsDestination.BUY_ME_A_COFFEE -> BuyMeACoffeeRoute
                        }
                        navController.navigate(route)
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable<AppearanceSettingsRoute> {
                val vm: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.Factory(
                        container.preferencesRepository,
                        container.ocrModelManager,
                        container.pdfRepository,
                        container.notesRepository,
                        container.scannerRepository,
                        container.appUpdateManager,
                        container.appIconManager
                    )
                )
                AppearanceSettingsScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() }
                )
            }

            composable<PdfSettingsRoute> {
                val vm: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.Factory(
                        container.preferencesRepository,
                        container.ocrModelManager,
                        container.pdfRepository,
                        container.notesRepository,
                        container.scannerRepository,
                        container.appUpdateManager,
                        container.appIconManager
                    )
                )
                PdfSettingsScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() }
                )
            }

            composable<OcrSettingsRoute> {
                val vm: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.Factory(
                        container.preferencesRepository,
                        container.ocrModelManager,
                        container.pdfRepository,
                        container.notesRepository,
                        container.scannerRepository,
                        container.appUpdateManager,
                        container.appIconManager
                    )
                )
                OcrSettingsScreen(
                    viewModel = vm,
                    onOpenModelManager = { navController.navigate(ModelManagerRoute) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable<NotesSettingsRoute> {
                val vm: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.Factory(
                        container.preferencesRepository,
                        container.ocrModelManager,
                        container.pdfRepository,
                        container.notesRepository,
                        container.scannerRepository,
                        container.appUpdateManager,
                        container.appIconManager
                    )
                )
                NotesSettingsScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() }
                )
            }

            composable<AboutRoute> {
                val vm: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.Factory(
                        container.preferencesRepository,
                        container.ocrModelManager,
                        container.pdfRepository,
                        container.notesRepository,
                        container.scannerRepository,
                        container.appUpdateManager,
                        container.appIconManager
                    )
                )
                val settingsUiState by vm.uiState.collectAsStateWithLifecycle()
                AboutScreen(
                    selectedAppIcon = prefs.appIconVariant,
                    appUpdateState = updateState,
                    statusMessage = settingsUiState.statusMessage,
                    onClearStatusMessage = vm::clearStatusMessage,
                    onCheckForUpdates = { vm.checkForAppUpdates() },
                    onReviewUpdate = { container.appUpdateManager.openUpdateDialog() },
                    onBack = { navController.popBackStack() }
                )
            }

            composable<DeveloperProfileRoute> {
                DeveloperProfileScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            composable<BuyMeACoffeeRoute> {
                BuyMeACoffeeScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            composable<ModelManagerRoute> {
                val vm: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.Factory(
                        container.preferencesRepository,
                        container.ocrModelManager,
                        container.pdfRepository,
                        container.notesRepository,
                        container.scannerRepository,
                        container.appUpdateManager,
                        container.appIconManager
                    )
                )
                ModelManagerScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() }
                )
            }
        }

        val downloadingState = updateState as? AppUpdateState.Downloading
        val showFloatingPill = downloadingState != null && !updateUiSession.isDownloadExpanded

        if (currentTopLevelKey != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FloatingUpdatePill(
                    visible = showFloatingPill,
                    downloadingState = downloadingState,
                    onExpand = { container.appUpdateManager.expandDownloadPill() },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                FloatingPillBottomBar(
                    currentRouteKey = currentTopLevelKey,
                    pagerProgress = if (isMainTabs) pagerProgress else null,
                    hapticsEnabled = dockHapticsEnabled,
                    onScrubProgress = { fraction ->
                        isDockScrubbing = true
                        if (isSearchHome) {
                            navController.popBackStack<MainTabsRoute>(inclusive = false)
                        }
                        val clamped = fraction.coerceIn(0f, 3f)
                        val targetPage = clamped.roundToInt().coerceIn(0, 3)
                        val offsetFrac = (clamped - targetPage).coerceIn(-0.5f, 0.5f)
                        scope.launch {
                            pagerState.scrollToPage(targetPage, offsetFrac)
                        }
                    },
                    onScrubFinished = { dest ->
                        isDockScrubbing = false
                        val targetPage = when (dest) {
                            TopLevelDestination.PDF -> 0
                            TopLevelDestination.OCR -> 1
                            TopLevelDestination.NOTES -> 2
                            else -> 3
                        }
                        if (isSearchHome) {
                            navController.popBackStack<MainTabsRoute>(inclusive = false)
                        }
                        scope.launch {
                            pagerState.animateScrollToPage(targetPage, animationSpec = fluidSpring)
                        }
                    },
                    onSelectDestination = { dest ->
                        when (dest) {
                            TopLevelDestination.PDF,
                            TopLevelDestination.OCR,
                            TopLevelDestination.NOTES,
                            TopLevelDestination.SCANNER -> {
                                val targetPage = when (dest) {
                                    TopLevelDestination.PDF -> 0
                                    TopLevelDestination.OCR -> 1
                                    TopLevelDestination.NOTES -> 2
                                    else -> 3
                                }
                                if (isSearchHome) {
                                    scope.launch { pagerState.scrollToPage(targetPage) }
                                    navController.popBackStack<MainTabsRoute>(inclusive = false)
                                } else {
                                    scope.launch {
                                        pagerState.animateScrollToPage(targetPage, animationSpec = fluidSpring)
                                    }
                                }
                            }

                            TopLevelDestination.SEARCH -> {
                                if (!isSearchHome) {
                                    navController.navigate(SearchHomeRoute) {
                                        launchSingleTop = true
                                    }
                                }
                            }
                        }
                    }
                )
            }
        } else {
            FloatingUpdatePill(
                visible = showFloatingPill,
                downloadingState = downloadingState,
                onExpand = { container.appUpdateManager.expandDownloadPill() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            )
        }

        EdgeDocUpdateDialogsHost(
            appUpdateManager = container.appUpdateManager,
            preferencesRepository = container.preferencesRepository,
            autoCheckOnStart = true
        )
    }
}
