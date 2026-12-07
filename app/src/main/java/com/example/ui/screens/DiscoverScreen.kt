package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ComicIssueResult
import com.example.data.RollMode
import com.example.data.SeriesStep
import com.example.data.SpinSettings
import com.example.ui.MainUiState
import com.example.ui.SpinUiState
import com.example.ui.components.ComicIssueDossierCard
import com.example.ui.components.MastheadHeader
import com.example.ui.components.PrintShadowCard
import com.example.ui.components.ScanningArchiveCard
import com.example.ui.components.formatNumber
import java.util.Locale

@Composable
fun DiscoverScreen(
    uiState: MainUiState,
    onRoll: () -> Unit,
    onStop: () -> Unit,
    onExploreSameSeries: (ComicIssueResult, SeriesStep) -> Unit,
    onOpenExplorer: (ComicIssueResult) -> Unit,
    onOpenWeb: (String) -> Unit,
    onCopy: (ComicIssueResult) -> Unit,
    onShare: (ComicIssueResult) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 620.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            MastheadHeader(
                title = stringResource(R.string.app_name),
                subtitle = stringResource(R.string.app_tagline)
            )

            AnimatedContent(
                targetState = uiState.spinState,
                transitionSpec = {
                    (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                        scaleIn(
                            initialScale = 0.96f,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                        ))
                        .togetherWith(fadeOut(spring(stiffness = Spring.StiffnessMedium)))
                },
                label = "spin_state_transition"
            ) { state ->
                when (state) {
                    is SpinUiState.Idle -> {
                        ReadyHeroCard(settings = uiState.settings)
                    }
                    is SpinUiState.Scanning -> {
                        ScanningArchiveCard(progress = state.progress)
                    }
                    is SpinUiState.Success -> {
                        ComicIssueDossierCard(
                            issue = state.issue,
                            onOpenWeb = onOpenWeb,
                            onCopy = onCopy,
                            onShare = onShare,
                            isExploringSeries = uiState.isExploringSeries,
                            seriesPosition = uiState.seriesPosition,
                            seriesExplorerMessage = uiState.seriesExplorerMessage,
                            onExploreSameSeries = onExploreSameSeries,
                            onOpenExplorer = onOpenExplorer
                        )
                    }
                    is SpinUiState.EmptyResult -> {
                        FeedbackStateCard(
                            icon = Icons.Filled.SearchOff,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            title = stringResource(R.string.discover_empty_result_title),
                            body = stringResource(
                                R.string.discover_empty_result_body,
                                state.attemptsTried
                            )
                        )
                    }
                    is SpinUiState.RateLimited -> {
                        FeedbackStateCard(
                            icon = Icons.Filled.HourglassTop,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            title = stringResource(R.string.discover_rate_limit_title),
                            body = state.message
                        )
                    }
                    is SpinUiState.Error -> {
                        FeedbackStateCard(
                            icon = Icons.Filled.CloudOff,
                            accentColor = MaterialTheme.colorScheme.error,
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            title = stringResource(R.string.discover_error_title),
                            body = state.message
                        )
                    }
                }
            }

            // Primary tactile spin button with cooldown sweep bar
            SpinActionButton(
                uiState = uiState,
                onRoll = onRoll,
                onStop = onStop
            )

            // Quick parameter summary strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val rangeValue = when (uiState.settings.rollMode) {
                    RollMode.ALL_ISSUES -> "1–${formatCompact(uiState.settings.maxIssueId)}"
                    RollMode.RANDOM_SERIES -> "1–${formatCompact(uiState.settings.maxSeriesId)}"
                }
                QuickRulePill(
                    label = if (uiState.settings.rollMode == RollMode.ALL_ISSUES) "ALL ISSUES" else "SERIES",
                    value = rangeValue,
                    modifier = Modifier.weight(1f)
                )
                QuickRulePill(
                    label = "RETRIES",
                    value = "${uiState.settings.maxAttempts} max",
                    modifier = Modifier.weight(1f)
                )
                QuickRulePill(
                    label = "COOLDOWN",
                    value = "${uiState.settings.cooldownSeconds}s",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

private fun formatCompact(value: Int): String = when {
    value >= 1_000_000 -> String.format(Locale.US, "%.1fM", value / 1_000_000f)
    value >= 1_000 -> "${value / 1_000}k"
    else -> value.toString()
}

@Composable
private fun ReadyHeroCard(settings: SpinSettings) {
    PrintShadowCard(
        modifier = Modifier.testTag("discover_hero_card"),
        shadowOffset = 5.dp,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_comic_archive_hero_1796546079491),
                contentDescription = stringResource(R.string.discover_hero_image_desc),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp),
                contentScale = ContentScale.Crop
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = if (settings.rollMode == RollMode.ALL_ISSUES) {
                            "FULL GCD CATALOG · NO API KEY"
                        } else {
                            "RANDOM SERIES · NO API KEY"
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.discover_hero_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (settings.rollMode == RollMode.ALL_ISSUES) {
                        stringResource(
                            R.string.discover_hero_subtitle_issues,
                            formatNumber(settings.maxIssueId)
                        )
                    } else {
                        stringResource(
                            R.string.discover_hero_subtitle_series,
                            formatNumber(settings.maxSeriesId),
                            settings.maxAttempts
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun FeedbackStateCard(
    icon: ImageVector,
    accentColor: Color,
    containerColor: Color,
    title: String,
    body: String
) {
    PrintShadowCard(
        modifier = Modifier.testTag("feedback_state_card"),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(containerColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SpinActionButton(
    uiState: MainUiState,
    onRoll: () -> Unit,
    onStop: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val shadowOffset = 4.dp

    val isScanning = uiState.isScanning
    val isCoolingDown = uiState.isCoolingDown
    val enabled = isScanning || !isCoolingDown

    val baseBg = when {
        isScanning -> MaterialTheme.colorScheme.outline
        isCoolingDown -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.primary
    }
    val labelColor = when {
        isScanning -> MaterialTheme.colorScheme.surface
        isCoolingDown -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onPrimary
    }

    val buttonLabel = when {
        isScanning -> stringResource(R.string.discover_stop_button)
        isCoolingDown -> {
            val sec = uiState.cooldownRemainingMs / 1000f
            String.format(Locale.US, "Cooling Down · %.1fs", sec)
        }
        uiState.spinState is SpinUiState.Success -> stringResource(R.string.discover_roll_another)
        uiState.spinState is SpinUiState.EmptyResult ||
            uiState.spinState is SpinUiState.Error ||
            uiState.spinState is SpinUiState.RateLimited -> stringResource(R.string.discover_try_again)
        else -> stringResource(R.string.discover_roll_button)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = shadowOffset, bottom = shadowOffset)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = shadowOffset, y = shadowOffset)
                .clip(shape)
                .background(MaterialTheme.colorScheme.outline)
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .clip(shape)
                .clickable(enabled = enabled) {
                    if (isScanning) onStop() else onRoll()
                }
                .testTag(if (isScanning) "stop_spin_button" else "roll_comic_button"),
            shape = shape,
            color = baseBg,
            border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (isCoolingDown) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction = 1f - uiState.cooldownProgress)
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                    )
                }
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = when {
                            isScanning -> Icons.Filled.StopCircle
                            isCoolingDown -> Icons.Filled.HourglassTop
                            else -> Icons.Filled.Casino
                        },
                        contentDescription = null,
                        tint = labelColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = buttonLabel.uppercase(Locale.US),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = labelColor
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickRulePill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
