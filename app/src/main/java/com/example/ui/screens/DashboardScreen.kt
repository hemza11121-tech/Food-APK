package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.chess.AppLanguage
import com.example.chess.BoardDetectionResult
import com.example.chess.EngineAnalysis
import com.example.chess.MoveHistoryEntry
import com.example.chess.UiText
import com.example.ui.PermissionStatus
import com.example.ui.components.ChessBoardView
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.DarkBoxBg
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianCardBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun DashboardScreen(
    currentLanguage: AppLanguage,
    permissions: PermissionStatus,
    isAccessibilityConnected: Boolean,
    isForegroundRunning: Boolean,
    isAnalyzing: Boolean,
    statusMessage: UiText,
    lastDetection: BoardDetectionResult?,
    lastAnalysis: EngineAnalysis?,
    lastError: UiText?,
    recentMoves: List<MoveHistoryEntry>,
    onLanguageSelected: (AppLanguage) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onRequestNotifications: () -> Unit,
    onStartService: () -> Unit,
    onStopService: () -> Unit,
    onAnalyzeNow: () -> Unit,
    onPreviewOverlay: () -> Unit,
    onOpenMoveHistoryLab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val resolvedStatus = statusMessage.resolve(context)
    val resolvedError = lastError?.resolve(context)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 640.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            HeroStatusCard(
                currentLanguage = currentLanguage,
                isServiceActive = isForegroundRunning || isAccessibilityConnected,
                isAnalyzing = isAnalyzing,
                statusMessage = resolvedStatus,
                permissions = permissions,
                onLanguageSelected = onLanguageSelected,
                onStartService = onStartService,
                onStopService = onStopService,
                onAnalyzeNow = onAnalyzeNow,
                onPreviewOverlay = onPreviewOverlay
            )

            AnimatedVisibility(visible = resolvedError != null) {
                Surface(
                    color = DarkBoxBg,
                    border = BorderStroke(1.dp, CrimsonError),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = CrimsonError
                        )
                        Text(
                            text = resolvedError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.permissions_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Surface(
                    color = DarkBoxBg,
                    border = BorderStroke(
                        1.dp,
                        if (permissions.allCoreGranted) EmeraldBright else GoldAccent
                    ),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = "${permissions.grantedCount}/3",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (permissions.allCoreGranted) EmeraldBright else GoldAccent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PermissionChecklistCard(
                    icon = Icons.Default.AccessibilityNew,
                    title = stringResource(R.string.perm_accessibility_title),
                    description = stringResource(R.string.perm_accessibility_desc),
                    granted = permissions.accessibilityEnabled,
                    testTag = "btn_enable_accessibility",
                    onEnableClick = onOpenAccessibilitySettings
                )
                PermissionChecklistCard(
                    icon = Icons.Default.Layers,
                    title = stringResource(R.string.perm_overlay_title),
                    description = stringResource(R.string.perm_overlay_desc),
                    granted = permissions.overlayGranted,
                    testTag = "btn_enable_overlay",
                    onEnableClick = onOpenOverlaySettings
                )
                PermissionChecklistCard(
                    icon = Icons.Default.NotificationsActive,
                    title = stringResource(R.string.perm_notifications_title),
                    description = stringResource(R.string.perm_notifications_desc),
                    granted = permissions.notificationGranted,
                    testTag = "btn_enable_notifications",
                    onEnableClick = onRequestNotifications
                )
            }

            LiveAnalysisCard(
                lastDetection = lastDetection,
                lastAnalysis = lastAnalysis
            )

            if (recentMoves.isNotEmpty()) {
                RecentMovesSummaryCard(
                    recentMoves = recentMoves,
                    onClick = onOpenMoveHistoryLab
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentMovesSummaryCard(
    recentMoves: List<MoveHistoryEntry>,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = DarkBoxBg),
        border = BorderStroke(1.dp, ObsidianCardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = EmeraldBright,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.move_history_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                Text(
                    text = stringResource(R.string.move_history_count, recentMoves.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldBright
                )
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    recentMoves.takeLast(8).forEach { move ->
                        Surface(
                            color = DarkBoxBg,
                            border = BorderStroke(1.dp, ObsidianCardBorder),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "${move.fullMoveNumber}${if (move.moverColor == com.example.chess.PieceColor.WHITE) "." else "..."} ${move.sanNotation}",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroStatusCard(
    currentLanguage: AppLanguage,
    isServiceActive: Boolean,
    isAnalyzing: Boolean,
    statusMessage: String,
    permissions: PermissionStatus,
    onLanguageSelected: (AppLanguage) -> Unit,
    onStartService: () -> Unit,
    onStopService: () -> Unit,
    onAnalyzeNow: () -> Unit,
    onPreviewOverlay: () -> Unit
) {
    var langMenuExpanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = DarkBoxBg),
        border = BorderStroke(1.dp, ObsidianCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = DarkBoxBg,
                    border = BorderStroke(
                        1.dp,
                        if (isServiceActive) EmeraldBright else GoldAccent
                    ),
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isServiceActive) EmeraldBright else GoldAccent)
                        )
                        Text(
                            text = when {
                                isServiceActive -> stringResource(R.string.status_active)
                                permissions.allCoreGranted -> stringResource(R.string.status_ready)
                                else -> stringResource(R.string.status_setup_required)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isServiceActive) EmeraldBright else GoldAccent
                        )
                    }
                }

                Box {
                    Surface(
                        color = DarkBoxBg,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, ObsidianCardBorder),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable { langMenuExpanded = true }
                            .testTag("btn_quick_language")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = stringResource(R.string.language_section_title),
                                tint = EmeraldBright,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = currentLanguage.shortCode,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = langMenuExpanded,
                        onDismissRequest = { langMenuExpanded = false },
                        containerColor = ObsidianBg.copy(alpha = 0.92f)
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
                                    if (lang == currentLanguage) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = EmeraldBright
                                        )
                                    }
                                },
                                onClick = {
                                    langMenuExpanded = false
                                    onLanguageSelected(lang)
                                },
                                modifier = Modifier.testTag("menu_lang_${lang.tag}")
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.hero_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = stringResource(R.string.hero_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            Surface(
                color = DarkBoxBg,
                border = BorderStroke(1.dp, ObsidianCardBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = EmeraldBright
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = null,
                            tint = EmeraldBright,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = if (isServiceActive) onStopService else onStartService,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DarkBoxBg,
                        contentColor = if (isServiceActive) CrimsonError else EmeraldBright
                    ),
                    border = BorderStroke(
                        1.5.dp,
                        if (isServiceActive) CrimsonError else EmeraldBright
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("btn_toggle_service")
                ) {
                    Icon(
                        imageVector = if (isServiceActive) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (isServiceActive) R.string.btn_stop_service else R.string.btn_start_service
                        ),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(
                    onClick = onAnalyzeNow,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = DarkBoxBg,
                        contentColor = TextPrimary
                    ),
                    border = BorderStroke(1.dp, ObsidianCardBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("btn_analyze_now")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        tint = EmeraldBright,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_analyze_now),
                        color = TextPrimary
                    )
                }
            }

            OutlinedButton(
                onClick = onPreviewOverlay,
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = DarkBoxBg,
                    contentColor = EmeraldBright
                ),
                border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.75f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("btn_preview_overlay")
            ) {
                Icon(
                    imageVector = Icons.Default.Layers,
                    contentDescription = null,
                    tint = EmeraldBright,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.btn_toggle_overlay_demo),
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
private fun PermissionChecklistCard(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    testTag: String,
    onEnableClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = DarkBoxBg),
        border = BorderStroke(
            1.dp,
            if (granted) EmeraldPrimary.copy(alpha = 0.65f) else ObsidianCardBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = DarkBoxBg,
                border = BorderStroke(1.dp, if (granted) EmeraldBright.copy(alpha = 0.65f) else ObsidianCardBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (granted) EmeraldBright else GoldAccent
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            if (granted) {
                Surface(
                    color = DarkBoxBg,
                    border = BorderStroke(1.dp, EmeraldBright.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = EmeraldBright,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.state_granted),
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldBright
                        )
                    }
                }
            } else {
                Button(
                    onClick = onEnableClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DarkBoxBg,
                        contentColor = TextPrimary
                    ),
                    border = BorderStroke(1.5.dp, EmeraldBright),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag(testTag)
                ) {
                    Text(
                        text = stringResource(R.string.action_enable),
                        color = TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveAnalysisCard(
    lastDetection: BoardDetectionResult?,
    lastAnalysis: EngineAnalysis?
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = DarkBoxBg),
        border = BorderStroke(1.dp, ObsidianCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.live_analysis_title),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )

            if (lastAnalysis == null && lastDetection == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(DarkBoxBg)
                        .border(1.2.dp, ObsidianCardBorder, RoundedCornerShape(12.dp))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.no_move_yet),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricChip(
                        label = stringResource(R.string.best_move_label),
                        value = lastAnalysis?.bestMove?.formattedArrow() ?: "--",
                        accent = EmeraldBright,
                        modifier = Modifier.weight(1f)
                    )
                    MetricChip(
                        label = stringResource(R.string.evaluation_label),
                        value = lastAnalysis?.evaluationText ?: "--",
                        accent = GoldAccent,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (lastAnalysis != null) {
                    Text(
                        text = "${stringResource(R.string.engine_label)}: ${lastAnalysis.provider.displayName} (d${lastAnalysis.depth})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    if (lastAnalysis.continuation.isNotBlank()) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = lastAnalysis.continuation,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DarkBoxBg)
                                    .border(1.2.dp, ObsidianCardBorder, RoundedCornerShape(10.dp))
                                    .padding(10.dp)
                            )
                        }
                    }
                }

                if (lastDetection != null) {
                    val methodLabel = stringResource(lastDetection.detectionMethod.labelRes)
                    Text(
                        text = "${stringResource(R.string.source_app_label)}: " +
                            stringResource(R.string.pieces_count_format, methodLabel, lastDetection.pieceCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = lastDetection.fen,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(DarkBoxBg)
                                .border(1.2.dp, ObsidianCardBorder, RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        )
                    }

                    ChessBoardView(
                        board = lastDetection.board,
                        whiteAtBottom = lastDetection.whiteAtBottom,
                        selectedSquare = null,
                        bestMove = lastAnalysis?.bestMove,
                        interactive = false
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricChip(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(DarkBoxBg)
            .border(1.2.dp, ObsidianCardBorder, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                text = value,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge,
                color = accent
            )
        }
    }
}
