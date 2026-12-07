package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.example.R
import com.example.data.ComicCharacter
import com.example.data.IssueCharacterCredit
import com.example.data.SeriesIssueItem
import com.example.data.VolumeSummary
import com.example.ui.ExplorerTab
import com.example.ui.IssueExplorerUiState
import com.example.ui.components.PrintShadowCard
import com.example.ui.components.formatNumber
import java.util.Locale

@Composable
fun IssueExplorerScreen(
    uiState: IssueExplorerUiState,
    isExpandedWidth: Boolean,
    onClose: () -> Unit,
    onSelectTab: (ExplorerTab) -> Unit,
    onSelectVolume: (VolumeSummary) -> Unit,
    onSelectIssue: (SeriesIssueItem) -> Unit,
    onLoadMoreIssues: () -> Unit,
    onSelectCharacter: (ComicCharacter?) -> Unit,
    onRetry: () -> Unit,
    onOpenWeb: (String) -> Unit,
    onCopyCharacter: (ComicCharacter) -> Unit,
    onShareCharacter: (ComicCharacter) -> Unit,
    modifier: Modifier = Modifier
) {
    // Full dossier view when a character portrait is tapped
    val selectedChar = uiState.selectedCharacter
    if (selectedChar != null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(modifier = Modifier.widthIn(max = 620.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IconButton(
                        onClick = { onSelectCharacter(null) },
                        modifier = Modifier.testTag("explorer_character_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.characters_back_desc)
                        )
                    }
                    Text(
                        text = uiState.selectedVolume?.name ?: uiState.sourceComic?.seriesName.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                CharacterDossierCard(
                    character = selectedChar,
                    onOpenWeb = onOpenWeb,
                    onCopy = onCopyCharacter,
                    onShare = onShareCharacter
                )
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
        return
    }

    val activeTitle = buildString {
        append(uiState.selectedVolume?.name ?: uiState.sourceComic?.seriesName ?: "Comic")
        val num = uiState.selectedIssueItem?.issueNumber ?: uiState.sourceComic?.issueNumber
        if (!num.isNullOrBlank() && num != "?") append(" #$num")
    }

    val activeDateLine = uiState.selectedIssueItem?.formattedSubtitleDates
        ?: uiState.sourceComic?.publicationDate?.takeIf { it != "?" }?.let { "Date: $it" }

    val webLink = uiState.issueDetail?.siteUrl
        ?: uiState.selectedIssueItem?.siteUrl
        ?: uiState.selectedVolume?.siteUrl
        ?: uiState.sourceComic?.issueWebUrl

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = if (isExpandedWidth) 1040.dp else 680.dp)
                .fillMaxSize()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("explorer_close_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.explorer_back_desc),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!activeDateLine.isNullOrBlank()) {
                        Text(
                            text = activeDateLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (webLink != null) {
                    IconButton(
                        onClick = { onOpenWeb(webLink) },
                        modifier = Modifier.testTag("explorer_open_web_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = stringResource(R.string.issue_action_open_web),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Two crisp tabs: CHARACTERS | ALL ISSUES
            val selectedTabIndex = if (uiState.activeTab == ExplorerTab.CHARACTERS) 0 else 1
            val charCount = uiState.issueDetail?.characters?.size
            val issueCount = uiState.totalIssuesInVolume.takeIf { it > 0 }

            TabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTabIndex]),
                        height = 3.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            ) {
                Tab(
                    selected = selectedTabIndex == 0,
                    onClick = { onSelectTab(ExplorerTab.CHARACTERS) },
                    modifier = Modifier.testTag("explorer_tab_characters"),
                    text = {
                        val label = stringResource(R.string.explorer_tab_characters)
                        Text(
                            text = if (charCount != null) "$label ($charCount)" else label,
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                            color = if (selectedTabIndex == 0) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                )
                Tab(
                    selected = selectedTabIndex == 1,
                    onClick = { onSelectTab(ExplorerTab.ALL_ISSUES) },
                    modifier = Modifier.testTag("explorer_tab_all_issues"),
                    text = {
                        val label = stringResource(R.string.explorer_tab_all_issues)
                        Text(
                            text = if (issueCount != null) "$label (${formatNumber(issueCount)})" else label,
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                            color = if (selectedTabIndex == 1) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Optional matching volume switcher if multiple runs share the same series name
            if (uiState.matchingVolumes.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    uiState.matchingVolumes.take(8).forEach { vol ->
                        val active = uiState.selectedVolume?.id == vol.id
                        FilterChip(
                            selected = active,
                            onClick = { onSelectVolume(vol) },
                            label = {
                                Text(
                                    text = vol.shortChipLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        )
                    }
                }
            }

            // Content body
            when {
                uiState.isLoadingVolume -> {
                    CenteredLoader(message = stringResource(R.string.explorer_loading_series))
                }
                uiState.errorMessage != null -> {
                    CenteredError(message = uiState.errorMessage, onRetry = onRetry)
                }
                uiState.activeTab == ExplorerTab.CHARACTERS -> {
                    IssueCharactersTab(
                        uiState = uiState,
                        isExpandedWidth = isExpandedWidth,
                        onSelectCharacter = onSelectCharacter,
                        onGoToAllIssues = { onSelectTab(ExplorerTab.ALL_ISSUES) },
                        onRetry = onRetry
                    )
                }
                else -> {
                    AllIssuesListTab(
                        uiState = uiState,
                        onSelectIssue = onSelectIssue,
                        onLoadMore = onLoadMoreIssues
                    )
                }
            }
        }
    }
}

@Composable
private fun IssueCharactersTab(
    uiState: IssueExplorerUiState,
    isExpandedWidth: Boolean,
    onSelectCharacter: (ComicCharacter) -> Unit,
    onGoToAllIssues: () -> Unit,
    onRetry: () -> Unit
) {
    when {
        uiState.isLoadingIssueDetail -> {
            CenteredLoader(message = stringResource(R.string.explorer_loading_cast))
        }
        uiState.detailErrorMessage != null -> {
            CenteredError(message = uiState.detailErrorMessage, onRetry = onRetry)
        }
        else -> {
            val detail = uiState.issueDetail
            val credits = detail?.characters.orEmpty()
            val columns = if (isExpandedWidth) GridCells.Adaptive(minSize = 128.dp) else GridCells.Fixed(3)

            LazyVerticalGrid(
                columns = columns,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("issue_characters_grid"),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header strip ("Characters · Publisher / Teams") matching the reference layout
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Characters",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            val metaTag = detail?.teams?.firstOrNull()
                                ?: uiState.selectedVolume?.publisher
                                ?: uiState.sourceComic?.publisher
                            if (!metaTag.isNullOrBlank() && metaTag != "?") {
                                Text(
                                    text = metaTag,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(bottom = 2.dp)
                                )
                            }
                        }

                        // Compact release date & issue title ribbon
                        val issueItem = uiState.selectedIssueItem
                        if (issueItem != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable(onClick = onGoToAllIssues)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CalendarToday,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "#${issueItem.issueNumber} · ${issueItem.formattedSubtitleDates}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "SWITCH →",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        detail?.deck?.let { summary ->
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (credits.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        PrintShadowCard(modifier = Modifier.padding(top = 12.dp)) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Groups,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(34.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = stringResource(R.string.explorer_no_characters),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                OutlinedButton(
                                    onClick = onGoToAllIssues,
                                    modifier = Modifier.height(44.dp)
                                ) {
                                    Text(stringResource(R.string.explorer_tab_all_issues))
                                }
                            }
                        }
                    }
                } else {
                    items(credits, key = { it.character.id }) { credit ->
                        IssueCharacterTile(
                            credit = credit,
                            onClick = { onSelectCharacter(credit.character) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact 3-column character tile matching the requested reference style:
 * Top role tag (FIRST APP / MAIN / SUPPORTING), crisp square portrait,
 * bold character name, and subtle accent real name below.
 */
@Composable
private fun IssueCharacterTile(
    credit: IssueCharacterCredit,
    onClick: () -> Unit
) {
    val character = credit.character
    val roleColor = when (credit.roleLabel) {
        "FIRST APP", "MAIN" -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag("issue_char_tile_${character.id}")
    ) {
        Text(
            text = credit.roleLabel.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            ),
            color = roleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 3.dp)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.92f)
                .clip(RoundedCornerShape(7.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    width = if (credit.isHighlighted) 1.5.dp else 1.dp,
                    color = if (credit.isHighlighted) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                    shape = RoundedCornerShape(7.dp)
                )
        ) {
            if (character.imageUrl != null) {
                SubcomposeAsyncImage(
                    model = character.imageUrl,
                    contentDescription = character.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    loading = {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    error = { SmallCharFallback(character.name) }
                )
            } else {
                SmallCharFallback(character.name)
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = character.name,
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        character.subtitle?.takeIf { it.isNotBlank() }?.let { realName ->
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = realName,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.sp,
                    lineHeight = 14.sp
                ),
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SmallCharFallback(name: String) {
    val initials = name.split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")
        .ifEmpty { "?" }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
            )
            Text(
                text = initials,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AllIssuesListTab(
    uiState: IssueExplorerUiState,
    onSelectIssue: (SeriesIssueItem) -> Unit,
    onLoadMore: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("explorer_all_issues_list"),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.explorer_tap_issue_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items(uiState.issues, key = { it.id }) { issue ->
            val isCurrent = uiState.selectedIssueItem?.id == issue.id
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectIssue(issue) }
                    .testTag("explorer_issue_row_${issue.id}"),
                shape = RoundedCornerShape(12.dp),
                color = if (isCurrent) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.surface
                },
                border = BorderStroke(
                    width = if (isCurrent) 2.dp else 1.dp,
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Cover thumbnail
                    Box(
                        modifier = Modifier
                            .width(50.dp)
                            .height(74.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (issue.coverUrl != null) {
                            SubcomposeAsyncImage(
                                model = issue.coverUrl,
                                contentDescription = "#${issue.issueNumber}",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                                error = {
                                    Icon(
                                        imageVector = Icons.Filled.MenuBook,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.MenuBook,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(5.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "#${issue.issueNumber}",
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                            if (isCurrent) {
                                Text(
                                    text = "VIEWING",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (!issue.title.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = issue.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CalendarToday,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = issue.formattedSubtitleDates,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (uiState.hasMoreIssues) {
            item {
                OutlinedButton(
                    onClick = onLoadMore,
                    enabled = !uiState.isLoadingMoreIssues,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("explorer_load_more_issues"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline)
                ) {
                    if (uiState.isLoadingMoreIssues) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = stringResource(
                            R.string.explorer_load_more_issues,
                            formatNumber(uiState.issues.size),
                            formatNumber(uiState.totalIssuesInVolume)
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun CenteredLoader(message: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CenteredError(message: String, onRetry: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        PrintShadowCard(modifier = Modifier.widthIn(max = 420.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onRetry,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(stringResource(R.string.characters_retry))
                }
            }
        }
    }
}
