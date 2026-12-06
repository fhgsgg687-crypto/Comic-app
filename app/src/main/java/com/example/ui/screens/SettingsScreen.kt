package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.GcdApiFactory
import com.example.data.RollMode
import com.example.data.SpinSettings
import com.example.ui.MainUiState
import com.example.ui.components.MastheadHeader
import com.example.ui.components.PrintShadowCard
import com.example.ui.components.formatNumber
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onRollModeChange: (RollMode) -> Unit,
    onMaxIssueIdChange: (Int) -> Unit,
    onMaxSeriesIdChange: (Int) -> Unit,
    onMaxAttemptsChange: (Int) -> Unit,
    onCooldownSecondsChange: (Int) -> Unit,
    onResetDefaults: () -> Unit,
    onOpenComicsOrg: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = uiState.settings

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 620.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            MastheadHeader(
                title = stringResource(R.string.settings_title),
                subtitle = stringResource(R.string.settings_subtitle).uppercase()
            )

            // Public GCD Source info card (no API key required)
            PrintShadowCard(
                modifier = Modifier.testTag("settings_source_card"),
                shadowOffset = 3.dp
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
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
                                imageVector = Icons.Filled.Public,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.settings_source_card_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = stringResource(R.string.settings_source_status),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    InfoRow(
                        label = stringResource(R.string.settings_source_catalog_label),
                        value = stringResource(R.string.settings_source_catalog_value)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    InfoRow(
                        label = stringResource(R.string.settings_source_endpoint_label),
                        value = GcdApiFactory.SITE_BASE_URL
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.settings_source_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(
                        onClick = onOpenComicsOrg,
                        modifier = Modifier.testTag("settings_open_comics_org")
                    ) {
                        Text(text = stringResource(R.string.visit_comics_org))
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Randomizer tuning card
            PrintShadowCard(
                modifier = Modifier.testTag("settings_tuning_card"),
                shadowOffset = 3.dp
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // Roll mode toggle
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.settings_mode_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilterChip(
                                selected = settings.rollMode == RollMode.ALL_ISSUES,
                                onClick = { onRollModeChange(RollMode.ALL_ISSUES) },
                                label = { Text(stringResource(R.string.settings_mode_all_issues)) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("mode_chip_all_issues"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                            FilterChip(
                                selected = settings.rollMode == RollMode.RANDOM_SERIES,
                                onClick = { onRollModeChange(RollMode.RANDOM_SERIES) },
                                label = { Text(stringResource(R.string.settings_mode_random_series)) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("mode_chip_random_series"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                        Text(
                            text = if (settings.rollMode == RollMode.ALL_ISSUES) {
                                stringResource(R.string.settings_mode_all_issues_desc)
                            } else {
                                stringResource(R.string.settings_mode_random_series_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    if (settings.rollMode == RollMode.ALL_ISSUES) {
                        SliderSettingBlock(
                            title = stringResource(R.string.settings_max_issue_title),
                            description = stringResource(R.string.settings_max_issue_desc),
                            badgeText = formatNumber(settings.maxIssueId),
                            value = settings.maxIssueId.toFloat(),
                            valueRange = SpinSettings.MIN_MAX_ISSUE_ID.toFloat()..SpinSettings.MAX_MAX_ISSUE_ID.toFloat(),
                            steps = 33,
                            testTag = "slider_max_issue_id",
                            onValueChange = { raw ->
                                val snapped = ((raw / 100_000f).roundToInt() * 100_000)
                                    .coerceIn(SpinSettings.MIN_MAX_ISSUE_ID, SpinSettings.MAX_MAX_ISSUE_ID)
                                onMaxIssueIdChange(snapped)
                            }
                        )
                    } else {
                        SliderSettingBlock(
                            title = stringResource(R.string.settings_max_series_title),
                            description = stringResource(R.string.settings_max_series_desc),
                            badgeText = formatNumber(settings.maxSeriesId),
                            value = settings.maxSeriesId.toFloat(),
                            valueRange = SpinSettings.MIN_MAX_SERIES_ID.toFloat()..SpinSettings.MAX_MAX_SERIES_ID.toFloat(),
                            steps = 18,
                            testTag = "slider_max_series_id",
                            onValueChange = { raw ->
                                val snapped = ((raw / 25_000f).roundToInt() * 25_000)
                                    .coerceIn(SpinSettings.MIN_MAX_SERIES_ID, SpinSettings.MAX_MAX_SERIES_ID)
                                onMaxSeriesIdChange(snapped)
                            }
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SliderSettingBlock(
                        title = stringResource(R.string.settings_max_attempts_title),
                        description = stringResource(R.string.settings_max_attempts_desc),
                        badgeText = stringResource(R.string.settings_tries_fmt, settings.maxAttempts),
                        value = settings.maxAttempts.toFloat(),
                        valueRange = SpinSettings.MIN_MAX_ATTEMPTS.toFloat()..SpinSettings.MAX_MAX_ATTEMPTS.toFloat(),
                        steps = 10,
                        testTag = "slider_max_attempts",
                        onValueChange = { raw ->
                            val snapped = ((raw / 5f).roundToInt() * 5)
                                .coerceIn(SpinSettings.MIN_MAX_ATTEMPTS, SpinSettings.MAX_MAX_ATTEMPTS)
                            onMaxAttemptsChange(snapped)
                        }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SliderSettingBlock(
                        title = stringResource(R.string.settings_cooldown_title),
                        description = stringResource(R.string.settings_cooldown_desc),
                        badgeText = stringResource(R.string.settings_seconds_fmt, settings.cooldownSeconds),
                        value = settings.cooldownSeconds.toFloat(),
                        valueRange = SpinSettings.MIN_COOLDOWN_SECONDS.toFloat()..SpinSettings.MAX_COOLDOWN_SECONDS.toFloat(),
                        steps = 3,
                        testTag = "slider_cooldown",
                        onValueChange = { raw ->
                            onCooldownSecondsChange(raw.roundToInt())
                        }
                    )
                }
            }

            OutlinedButton(
                onClick = onResetDefaults,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("reset_defaults_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline)
            ) {
                Icon(
                    imageVector = Icons.Filled.RestartAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.settings_reset_defaults))
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SliderSettingBlock(
    title: String,
    description: String,
    badgeText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = badgeText,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier.testTag(testTag),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        )
    }
}
