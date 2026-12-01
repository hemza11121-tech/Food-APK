package com.example

import android.Manifest
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.LocaleHelper
import com.example.ui.ChessViewModel
import com.example.ui.screens.AnalyzerLabScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ChessVisionTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface

private sealed class AppDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    data object Dashboard : AppDestination(
        route = "dashboard",
        labelRes = R.string.nav_dashboard,
        selectedIcon = Icons.Filled.Dashboard,
        unselectedIcon = Icons.Outlined.Dashboard,
        testTag = "nav_dashboard"
    )

    data object Analyzer : AppDestination(
        route = "analyzer",
        labelRes = R.string.nav_analyzer,
        selectedIcon = Icons.Filled.GridOn,
        unselectedIcon = Icons.Outlined.GridOn,
        testTag = "nav_analyzer"
    )

    data object SettingsTab : AppDestination(
        route = "settings",
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings"
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
        enableEdgeToEdge()
        setContent {
            ChessVisionTheme {
                ChessVisionApp()
            }
        }
    }
}

@Composable
fun ChessVisionApp(viewModel: ChessViewModel = viewModel()) {
    val baseContext = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val currentLanguage = settings.appLanguage

    val localizedContext = remember(baseContext, currentLanguage) {
        LocaleHelper.localizedContext(baseContext, currentLanguage)
    }
    val layoutDirection = if (currentLanguage.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedContext.resources.configuration,
        LocalLayoutDirection provides layoutDirection
    ) {
        ChessVisionScaffold(viewModel = viewModel, settings = settings)
    }
}

@Composable
private fun ChessVisionScaffold(
    viewModel: ChessViewModel,
    settings: com.example.data.UserSettings
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppDestination.Dashboard.route

    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val isAccessibilityConnected by viewModel.isAccessibilityConnected.collectAsStateWithLifecycle()
    val isForegroundRunning by viewModel.isForegroundRunning.collectAsStateWithLifecycle()
    val isAnalyzing by viewModel.isAnalyzing.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val lastDetection by viewModel.lastDetection.collectAsStateWithLifecycle()
    val lastAnalysis by viewModel.lastAnalysis.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val simulator by viewModel.simulator.collectAsStateWithLifecycle()

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissions()
    }

    val destinations = listOf(
        AppDestination.Dashboard,
        AppDestination.Analyzer,
        AppDestination.SettingsTab
    )

    fun launchSettingsSafe(primaryAction: String, data: Uri? = null) {
        val intent = Intent(primaryAction, data).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching { context.startActivity(intent) }.isSuccess
        if (!launched) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        }
    }

    fun openAccessibilitySettings() {
        launchSettingsSafe(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    }

    fun openOverlaySettings() {
        launchSettingsSafe(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
    }

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.refreshPermissions()
        }
    }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.startDestinationId) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianBg.copy(alpha = 0.68f),
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = ObsidianSurface.copy(alpha = 0.94f)) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(containerColor = ObsidianSurface.copy(alpha = 0.94f)) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = AppDestination.Dashboard.route,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(AppDestination.Dashboard.route) {
                        DashboardScreen(
                            currentLanguage = settings.appLanguage,
                            permissions = permissions,
                            isAccessibilityConnected = isAccessibilityConnected,
                            isForegroundRunning = isForegroundRunning,
                            isAnalyzing = isAnalyzing,
                            statusMessage = statusMessage,
                            lastDetection = lastDetection,
                            lastAnalysis = lastAnalysis,
                            lastError = lastError,
                            recentMoves = simulator.moveHistory,
                            onLanguageSelected = viewModel::updateAppLanguage,
                            onOpenAccessibilitySettings = ::openAccessibilitySettings,
                            onOpenOverlaySettings = ::openOverlaySettings,
                            onRequestNotifications = ::requestNotifications,
                            onStartService = viewModel::startBackgroundService,
                            onStopService = viewModel::stopBackgroundService,
                            onAnalyzeNow = viewModel::triggerManualScreenAnalysis,
                            onPreviewOverlay = viewModel::previewCurrentOverlay,
                            onOpenMoveHistoryLab = { navigateToTab(AppDestination.Analyzer.route) }
                        )
                    }

                    composable(AppDestination.Analyzer.route) {
                        AnalyzerLabScreen(
                            simulator = simulator,
                            lastAnalysis = lastAnalysis,
                            isAnalyzing = isAnalyzing,
                            lastError = lastError,
                            onSquareTap = viewModel::onSquareTapped,
                            onBoardBoundsChanged = viewModel::updateSimulatorBoardBounds,
                            onToggleTurn = viewModel::toggleSimulatorTurn,
                            onFlipBoard = viewModel::flipSimulatorOrientation,
                            onLoadPreset = viewModel::loadPresetFen,
                            onAnalyzePosition = { viewModel.analyzeSimulatorPosition(false) },
                            onApplyBestMove = viewModel::applyBestMoveToSimulator,
                            onPreviewSystemOverlay = viewModel::previewCurrentOverlay,
                            onStepBack = viewModel::stepBackHistory,
                            onStepForward = viewModel::stepForwardHistory,
                            onJumpToStart = viewModel::jumpToStartHistory,
                            onSelectHistoryIndex = viewModel::jumpToHistoryIndex
                        )
                    }

                    composable(AppDestination.SettingsTab.route) {
                        SettingsScreen(
                            settings = settings,
                            onLanguageChange = viewModel::updateAppLanguage,
                            onEngineChange = viewModel::updateEngineProvider,
                            onTargetEloChange = viewModel::updateTargetElo,
                            onDepthChange = viewModel::updateSearchDepth,
                            onAutoScanChange = viewModel::updateAutoScanEnabled,
                            onScanIntervalChange = viewModel::updateScanIntervalMs,
                            onOverlayOpacityChange = viewModel::updateOverlayOpacity,
                            onScreenshotFallbackChange = viewModel::updateUseScreenshotFallback,
                            onSidePreferenceChange = viewModel::updateSidePreference
                        )
                    }
                }
            }
        }
    }
}
