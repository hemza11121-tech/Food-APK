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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.example.chess.AppLanguage
import com.example.data.LocaleHelper
import com.example.ui.ChessViewModel
import com.example.ui.screens.AnalyzerLabScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.BlueDropdownBg
import com.example.ui.theme.ChessVisionTheme
import com.example.ui.theme.DarkBoxBg
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianCardBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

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
    val liveMoveHistory by viewModel.liveMoveHistory.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val simulator by viewModel.simulator.collectAsStateWithLifecycle()
    val screenMetrics by viewModel.screenMetrics.collectAsStateWithLifecycle()
    val config = LocalConfiguration.current

    LaunchedEffect(config.screenWidthDp, config.screenHeightDp, config.orientation) {
        viewModel.refreshScreenMetrics(context)
    }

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
        val useRail = maxWidth >= 600.dp || (maxWidth > maxHeight && maxHeight < 480.dp)
        val isCompactNarrow = maxWidth < 380.dp
        var topLangExpanded by remember { mutableStateOf(false) }

        Image(
            painter = painterResource(id = R.drawable.bg_main_chess),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        )
                        .padding(horizontal = if (isCompactNarrow) 12.dp else 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(end = 8.dp)
                    )

                    Box {
                        Surface(
                            color = DarkBoxBg,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.2.dp, ObsidianCardBorder),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable { topLangExpanded = true }
                                .testTag("btn_top_language")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = if (isCompactNarrow) 10.dp else 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Language,
                                    contentDescription = stringResource(R.string.language_section_title),
                                    tint = EmeraldBright,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isCompactNarrow) {
                                        settings.appLanguage.shortCode
                                    } else {
                                        "${settings.appLanguage.shortCode} • ${settings.appLanguage.nativeName}"
                                    },
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    maxLines = 1
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = topLangExpanded,
                            onDismissRequest = { topLangExpanded = false },
                            containerColor = BlueDropdownBg
                        ) {
                            AppLanguage.entries.forEach { lang ->
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = lang.shortCode,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = EmeraldBright
                                            )
                                            Text(
                                                text = lang.nativeName,
                                                color = TextPrimary
                                            )
                                        }
                                    },
                                    trailingIcon = {
                                        if (lang == settings.appLanguage) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = EmeraldBright
                                            )
                                        }
                                    },
                                    onClick = {
                                        topLangExpanded = false
                                        viewModel.updateAppLanguage(lang)
                                    },
                                    modifier = Modifier.testTag("menu_top_lang_${lang.tag}")
                                )
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = DarkBoxBg) {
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
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = EmeraldBright,
                                    selectedTextColor = TextPrimary,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary,
                                    indicatorColor = EmeraldPrimary.copy(alpha = 0.28f)
                                ),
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
                    NavigationRail(containerColor = DarkBoxBg) {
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
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = EmeraldBright,
                                    selectedTextColor = TextPrimary,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary,
                                    indicatorColor = EmeraldPrimary.copy(alpha = 0.28f)
                                ),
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
                            simulator = simulator,
                            liveMoveHistory = liveMoveHistory,
                            onLanguageSelected = viewModel::updateAppLanguage,
                            onOpenAccessibilitySettings = ::openAccessibilitySettings,
                            onOpenOverlaySettings = ::openOverlaySettings,
                            onRequestNotifications = ::requestNotifications,
                            onStartService = viewModel::startBackgroundService,
                            onStopService = viewModel::stopBackgroundService,
                            onAnalyzeNow = viewModel::triggerManualScreenAnalysis,
                            onPreviewOverlay = viewModel::previewCurrentOverlay,
                            onStepBack = viewModel::stepBackHistory,
                            onStepForward = viewModel::stepForwardHistory,
                            onClearHistory = viewModel::clearMoveHistory,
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
                            onJumpToEnd = viewModel::stepToEndHistory,
                            onClearHistory = viewModel::clearMoveHistory,
                            onBuildPgn = { viewModel.buildPgnText() },
                            onSelectHistoryIndex = viewModel::jumpToHistoryIndex
                        )
                    }

                    composable(AppDestination.SettingsTab.route) {
                        SettingsScreen(
                            settings = settings,
                            screenMetrics = screenMetrics,
                            onLanguageChange = viewModel::updateAppLanguage,
                            onEngineChange = viewModel::updateEngineProvider,
                            onTargetEloChange = viewModel::updateTargetElo,
                            onDepthChange = viewModel::updateSearchDepth,
                            onAutoScanChange = viewModel::updateAutoScanEnabled,
                            onScanIntervalChange = viewModel::updateScanIntervalMs,
                            onVisionResolutionChange = viewModel::updateVisionResolutionPx,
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
