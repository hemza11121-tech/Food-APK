package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.chess.AppLanguage
import com.example.chess.EngineProvider
import com.example.chess.SidePreference
import com.example.data.UserSettings
import com.example.ui.theme.DarkBoxBg
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianCardBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.vision.ScreenLayoutClass
import com.example.vision.ScreenMetricsInfo
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    screenMetrics: ScreenMetricsInfo = ScreenMetricsInfo(),
    onLanguageChange: (AppLanguage) -> Unit,
    onEngineChange: (EngineProvider) -> Unit,
    onTargetEloChange: (Int) -> Unit,
    onDepthChange: (Int) -> Unit,
    onAutoScanChange: (Boolean) -> Unit,
    onScanIntervalChange: (Long) -> Unit,
    onVisionResolutionChange: (Int) -> Unit,
    onOverlayOpacityChange: (Float) -> Unit,
    onScreenshotFallbackChange: (Boolean) -> Unit,
    onSidePreferenceChange: (SidePreference) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        val isWide = maxWidth >= 760.dp
        val isNarrow = maxWidth < 360.dp
        val sidePad = if (isNarrow) 12.dp else 16.dp

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = if (isWide) 1080.dp else 640.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )

                val languageCard: @Composable () -> Unit = {
                    // Multilingual Language Switcher Card
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = DarkBoxBg),
                        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = null,
                            tint = EmeraldBright
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.language_section_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = stringResource(R.string.language_section_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AppLanguage.entries.forEach { language ->
                            val selected = settings.appLanguage == language
                            FilterChip(
                                selected = selected,
                                onClick = { onLanguageChange(language) },
                                label = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = language.shortCode,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) EmeraldBright else TextSecondary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(DarkBoxBg)
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                        Text(text = language.nativeName, color = TextPrimary)
                                    }
                                },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = EmeraldBright,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else {
                                    null
                                },
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = ObsidianCardBorder,
                                    selectedBorderColor = EmeraldBright
                                ),
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = DarkBoxBg,
                                    selectedContainerColor = DarkBoxBg,
                                    labelColor = TextPrimary,
                                    selectedLabelColor = TextPrimary
                                ),
                                modifier = Modifier.testTag("chip_lang_${language.tag}")
                            )
                        }
                        }
                    }
                }
                }

                val engineCard: @Composable () -> Unit = {
                    // Engine Provider Selection
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = DarkBoxBg),
                        border = BorderStroke(1.dp, ObsidianCardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                    Text(
                        text = stringResource(R.string.engine_provider_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )

                    EngineProvider.entries.forEach { provider ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onEngineChange(provider) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.engineProvider == provider,
                                onClick = { onEngineChange(provider) },
                                modifier = Modifier.testTag("radio_${provider.name}")
                            )
                            Text(
                                text = when (provider) {
                                    EngineProvider.STOCKFISH_19 -> stringResource(R.string.engine_stockfish_19)
                                    EngineProvider.STOCKFISH_ONLINE -> stringResource(R.string.engine_stockfish)
                                    EngineProvider.LICHESS_CLOUD -> stringResource(R.string.engine_lichess)
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextPrimary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    val eloDisplay = if (settings.targetElo >= UserSettings.MAX_ELO) {
                        "${UserSettings.MAX_ELO} Elo • ${stringResource(R.string.target_elo_max)}"
                    } else {
                        "${settings.targetElo} Elo"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${stringResource(R.string.target_elo_title)}: $eloDisplay",
                            style = MaterialTheme.typography.titleMedium,
                            color = GoldAccent,
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = settings.targetElo == UserSettings.DEFAULT_TARGET_ELO,
                            onClick = { onTargetEloChange(UserSettings.DEFAULT_TARGET_ELO) },
                            label = {
                                Text(
                                    text = stringResource(R.string.target_elo_1500_badge),
                                    color = if (settings.targetElo == UserSettings.DEFAULT_TARGET_ELO) {
                                        EmeraldBright
                                    } else {
                                        TextPrimary
                                    }
                                )
                            },
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = settings.targetElo == UserSettings.DEFAULT_TARGET_ELO,
                                borderColor = ObsidianCardBorder,
                                selectedBorderColor = EmeraldBright
                            ),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = DarkBoxBg,
                                selectedContainerColor = DarkBoxBg
                            ),
                            modifier = Modifier.testTag("chip_elo_1500")
                        )
                    }
                    Text(
                        text = stringResource(R.string.target_elo_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Slider(
                        value = settings.targetElo.toFloat().coerceIn(
                            UserSettings.MIN_ELO.toFloat(),
                            UserSettings.MAX_ELO.toFloat()
                        ),
                        onValueChange = {
                            val snapped = ((it / 100f).roundToInt() * 100)
                                .coerceIn(UserSettings.MIN_ELO, UserSettings.MAX_ELO)
                            onTargetEloChange(snapped)
                        },
                        valueRange = UserSettings.MIN_ELO.toFloat()..UserSettings.MAX_ELO.toFloat(),
                        steps = 19,
                        modifier = Modifier.testTag("slider_target_elo")
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "${stringResource(R.string.search_depth_title)}: ${settings.searchDepth}",
                        style = MaterialTheme.typography.titleMedium,
                        color = EmeraldBright
                    )
                    Slider(
                        value = settings.searchDepth.toFloat()
                            .coerceIn(2f, UserSettings.MAX_SEARCH_DEPTH.toFloat()),
                        onValueChange = { onDepthChange(it.roundToInt()) },
                        valueRange = 2f..UserSettings.MAX_SEARCH_DEPTH.toFloat(),
                        steps = UserSettings.MAX_SEARCH_DEPTH - 3,
                        modifier = Modifier.testTag("slider_depth")
                    )
                        }
                    }
                }

                val scannerCard: @Composable () -> Unit = {
                    // Screen Scanning & Side Preferences
                    Card(
                        shape = RoundedCornerShape(16.dp),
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.auto_scan_title),
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = settings.autoScanEnabled,
                            onCheckedChange = onAutoScanChange,
                            modifier = Modifier.testTag("switch_auto_scan")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.use_screenshot_fallback_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = settings.useScreenshotFallback,
                            onCheckedChange = onScreenshotFallbackChange,
                            enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
                            modifier = Modifier.testTag("switch_screenshot_fallback")
                        )
                    }

                    Text(
                        text = "${stringResource(R.string.scan_interval_title)}: ${settings.scanIntervalMs} ms",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary
                    )
                    Slider(
                        value = settings.scanIntervalMs.toFloat().coerceIn(150f, 4000f),
                        onValueChange = { onScanIntervalChange((it / 50f).roundToInt() * 50L) },
                        valueRange = 150f..4000f,
                        modifier = Modifier.testTag("slider_scan_interval")
                    )

                    Text(
                        text = "${stringResource(R.string.vision_resolution_title)}: ${settings.visionResolutionPx} px",
                        style = MaterialTheme.typography.bodyLarge,
                        color = EmeraldBright
                    )
                    Text(
                        text = stringResource(R.string.vision_resolution_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Slider(
                        value = settings.visionResolutionPx.toFloat().coerceIn(
                            UserSettings.MIN_VISION_RESOLUTION_PX.toFloat(),
                            UserSettings.MAX_VISION_RESOLUTION_PX.toFloat()
                        ),
                        onValueChange = {
                            val snapped = (((it - 360f) / 120f).roundToInt() * 120 + 360)
                                .coerceIn(
                                    UserSettings.MIN_VISION_RESOLUTION_PX,
                                    UserSettings.MAX_VISION_RESOLUTION_PX
                                )
                            onVisionResolutionChange(snapped)
                        },
                        valueRange = UserSettings.MIN_VISION_RESOLUTION_PX.toFloat()..
                            UserSettings.MAX_VISION_RESOLUTION_PX.toFloat(),
                        steps = 5,
                        modifier = Modifier.testTag("slider_vision_resolution")
                    )

                    Text(
                        text = "${stringResource(R.string.overlay_opacity_title)}: ${(settings.overlayOpacity * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary
                    )
                    Slider(
                        value = settings.overlayOpacity.coerceIn(0.40f, 1.0f),
                        onValueChange = onOverlayOpacityChange,
                        valueRange = 0.40f..1.0f,
                        modifier = Modifier.testTag("slider_opacity")
                    )

                    Text(
                        text = stringResource(R.string.side_preference_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SidePreference.entries.forEach { side ->
                            val selectedSide = settings.sidePreference == side
                            FilterChip(
                                selected = selectedSide,
                                onClick = { onSidePreferenceChange(side) },
                                label = {
                                    Text(
                                        text = stringResource(side.labelRes),
                                        color = if (selectedSide) EmeraldBright else TextPrimary
                                    )
                                },
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selectedSide,
                                    borderColor = ObsidianCardBorder,
                                    selectedBorderColor = EmeraldBright
                                ),
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = DarkBoxBg,
                                    selectedContainerColor = DarkBoxBg
                                ),
                                modifier = Modifier.testTag("chip_side_${side.name}")
                            )
                        }
                    }
                        }
                    }
                }

                val compatCard: @Composable () -> Unit = {
                    // Modern Android Compatibility & Auto-Screen Diagnostics
                    val classLabel = when (screenMetrics.layoutClass) {
                        ScreenLayoutClass.COMPACT -> stringResource(R.string.screen_class_compact)
                        ScreenLayoutClass.MEDIUM -> stringResource(R.string.screen_class_medium)
                        ScreenLayoutClass.EXPANDED -> stringResource(R.string.screen_class_expanded)
                    }
                    val orientLabel = stringResource(
                        if (screenMetrics.isLandscape) {
                            R.string.screen_orientation_landscape
                        } else {
                            R.string.screen_orientation_portrait
                        }
                    )
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = DarkBoxBg),
                        border = BorderStroke(1.dp, ObsidianCardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.compat_info_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = GoldAccent
                            )
                            CompatRow(
                                stringResource(R.string.compat_engine_version),
                                stringResource(R.string.compat_engine_value)
                            )
                            CompatRow(
                                stringResource(R.string.compat_auto_grid),
                                stringResource(R.string.compat_auto_grid_value)
                            )
                            CompatRow(
                                stringResource(R.string.compat_screen_dimensions),
                                "${screenMetrics.widthPx}×${screenMetrics.heightPx} px • $classLabel ($orientLabel)"
                            )
                            CompatRow(
                                stringResource(R.string.compat_android_version),
                                "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
                            )
                            CompatRow(
                                stringResource(R.string.compat_fgs_type),
                                stringResource(
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                        R.string.compat_fgs_special_use
                                    } else {
                                        R.string.compat_fgs_standard
                                    }
                                )
                            )
                            CompatRow(
                                stringResource(R.string.compat_overlay_layer),
                                stringResource(R.string.compat_overlay_value)
                            )
                            CompatRow(
                                stringResource(R.string.compat_screenshot_capture),
                                stringResource(
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                        R.string.compat_screenshot_supported
                                    } else {
                                        R.string.compat_screenshot_unsupported
                                    }
                                )
                            )
                        }
                    }
                }

                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            languageCard()
                            engineCard()
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            scannerCard()
                            compatCard()
                        }
                    }
                } else {
                    languageCard()
                    engineCard()
                    scannerCard()
                    compatCard()
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun CompatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            modifier = Modifier
                .weight(0.45f)
                .padding(end = 8.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(0.55f)
        )
    }
}
