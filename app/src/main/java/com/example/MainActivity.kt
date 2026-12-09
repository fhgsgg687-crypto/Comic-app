package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ComicCharacter
import com.example.data.ComicIssueResult
import com.example.data.UpcomingComicRelease
import com.example.ui.AppTab
import com.example.ui.CharactersViewModel
import com.example.ui.ComicViewModel
import com.example.ui.IssueExplorerViewModel
import com.example.ui.UpcomingReleasesViewModel
import com.example.ui.components.halftoneBackdrop
import com.example.ui.screens.CharactersScreen
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.IssueExplorerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.UpcomingReleasesScreen
import com.example.ui.theme.IssueSpinTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            IssueSpinTheme {
                IssueSpinApp()
            }
        }
    }
}

private data class NavDestination(
    val tab: AppTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val Destinations = listOf(
    NavDestination(
        tab = AppTab.DISCOVER,
        labelRes = R.string.nav_discover,
        selectedIcon = Icons.Filled.Casino,
        unselectedIcon = Icons.Outlined.Casino,
        testTag = "nav_tab_discover"
    ),
    NavDestination(
        tab = AppTab.RELEASES,
        labelRes = R.string.nav_releases,
        selectedIcon = Icons.Filled.NewReleases,
        unselectedIcon = Icons.Outlined.NewReleases,
        testTag = "nav_tab_releases"
    ),
    NavDestination(
        tab = AppTab.CHARACTERS,
        labelRes = R.string.nav_characters,
        selectedIcon = Icons.Filled.Groups,
        unselectedIcon = Icons.Outlined.Groups,
        testTag = "nav_tab_characters"
    ),
    NavDestination(
        tab = AppTab.HISTORY,
        labelRes = R.string.nav_history,
        selectedIcon = Icons.Filled.LibraryBooks,
        unselectedIcon = Icons.Outlined.LibraryBooks,
        testTag = "nav_tab_history"
    ),
    NavDestination(
        tab = AppTab.SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_tab_settings"
    )
)

@Composable
fun IssueSpinApp(
    viewModel: ComicViewModel = viewModel(),
    releasesViewModel: UpcomingReleasesViewModel = viewModel(),
    charactersViewModel: CharactersViewModel = viewModel(),
    explorerViewModel: IssueExplorerViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val releasesState by releasesViewModel.uiState.collectAsStateWithLifecycle()
    val charactersState by charactersViewModel.uiState.collectAsStateWithLifecycle()
    val explorerState by explorerViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val copiedMessage = stringResource(R.string.issue_copied_snackbar)
    val copiedCharacterMessage = stringResource(R.string.characters_copied_snackbar)
    val copiedUpcomingMessage = stringResource(R.string.upcoming_copied_snackbar)
    val resetMessage = stringResource(R.string.settings_reset_snackbar)

    val openWebUrl: (String) -> Unit = { url ->
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        }
    }

    val copyCitation: (ComicIssueResult) -> Unit = { issue ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(issue.displayTitle, issue.formatCitation()))
        scope.launch {
            snackbarHostState.showSnackbar(copiedMessage)
        }
    }

    val shareCitation: (ComicIssueResult) -> Unit = { issue ->
        runCatching {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, issue.displayTitle)
                putExtra(Intent.EXTRA_TEXT, issue.formatCitation())
            }
            context.startActivity(Intent.createChooser(shareIntent, issue.displayTitle))
        }
    }

    val copyCharacter: (ComicCharacter) -> Unit = { character ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(character.name, character.formatShareText()))
        scope.launch {
            snackbarHostState.showSnackbar(copiedCharacterMessage)
        }
    }

    val shareCharacter: (ComicCharacter) -> Unit = { character ->
        runCatching {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, character.name)
                putExtra(Intent.EXTRA_TEXT, character.formatShareText())
            }
            context.startActivity(Intent.createChooser(shareIntent, character.name))
        }
    }

    val copyUpcomingComic: (UpcomingComicRelease) -> Unit = { comic ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(comic.title, comic.formatShareText()))
        scope.launch {
            snackbarHostState.showSnackbar(copiedUpcomingMessage)
        }
    }

    val shareUpcomingComic: (UpcomingComicRelease) -> Unit = { comic ->
        runCatching {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, comic.title)
                putExtra(Intent.EXTRA_TEXT, comic.formatShareText())
            }
            context.startActivity(Intent.createChooser(shareIntent, comic.title))
        }
    }

    // Back handling for full-screen explorer, detail views, and secondary tabs
    val hasOpenDetail = explorerState.isOpen ||
        (uiState.activeTab == AppTab.RELEASES && (releasesState.selectedComic != null || releasesState.selectedArticle != null)) ||
        (uiState.activeTab == AppTab.HISTORY && uiState.selectedHistoryIssue != null) ||
        (uiState.activeTab == AppTab.CHARACTERS && charactersState.selectedCharacter != null)

    BackHandler(enabled = hasOpenDetail || uiState.activeTab != AppTab.DISCOVER) {
        when {
            explorerState.isOpen && explorerState.selectedCharacter != null -> {
                explorerViewModel.selectCharacter(null)
            }
            explorerState.isOpen -> {
                explorerViewModel.close()
            }
            uiState.activeTab == AppTab.RELEASES && releasesState.selectedComic != null -> {
                releasesViewModel.selectComic(null)
            }
            uiState.activeTab == AppTab.RELEASES && releasesState.selectedArticle != null -> {
                releasesViewModel.openArticle(null)
            }
            uiState.activeTab == AppTab.CHARACTERS && charactersState.selectedCharacter != null -> {
                charactersViewModel.selectCharacter(null)
            }
            uiState.activeTab == AppTab.HISTORY && uiState.selectedHistoryIssue != null -> {
                viewModel.selectHistoryIssue(null)
            }
            else -> {
                viewModel.selectTab(AppTab.DISCOVER)
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .halftoneBackdrop(MaterialTheme.colorScheme.onBackground)
    ) {
        val useNavRail = maxWidth >= 600.dp
        val isExpandedWidth = maxWidth >= 840.dp

        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        Destinations.forEach { dest ->
                            val selected = uiState.activeTab == dest.tab
                            val count = if (dest.tab == AppTab.HISTORY) uiState.history.size else 0
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                modifier = Modifier.testTag(dest.testTag),
                                icon = {
                                    NavTabIcon(
                                        icon = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        badgeCount = count
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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
                if (useNavRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(84.dp),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        Destinations.forEach { dest ->
                            val selected = uiState.activeTab == dest.tab
                            val count = if (dest.tab == AppTab.HISTORY) uiState.history.size else 0
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                modifier = Modifier.testTag(dest.testTag),
                                icon = {
                                    NavTabIcon(
                                        icon = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        badgeCount = count
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (uiState.activeTab) {
                        AppTab.DISCOVER -> {
                            DiscoverScreen(
                                uiState = uiState,
                                onRoll = viewModel::rollRandomComic,
                                onStop = viewModel::stopSpin,
                                onExploreSameSeries = { issue, step ->
                                    viewModel.exploreSameSeries(issue, step, fromHistory = false)
                                },
                                onOpenExplorer = explorerViewModel::openForComic,
                                onOpenWeb = openWebUrl,
                                onCopy = copyCitation,
                                onShare = shareCitation
                            )
                        }
                        AppTab.RELEASES -> {
                            UpcomingReleasesScreen(
                                uiState = releasesState,
                                isExpandedWidth = isExpandedWidth,
                                onEnsureLoaded = releasesViewModel::ensureLoaded,
                                onRefresh = releasesViewModel::refresh,
                                onLoadMore = releasesViewModel::loadMore,
                                onViewModeChange = releasesViewModel::setViewMode,
                                onSelectMonth = releasesViewModel::selectMonth,
                                onSelectPublisher = releasesViewModel::selectPublisher,
                                onQueryChange = releasesViewModel::updateQuery,
                                onSelectComic = releasesViewModel::selectComic,
                                onOpenArticle = releasesViewModel::openArticle,
                                onOpenExplorer = explorerViewModel::openForComic,
                                onOpenWeb = openWebUrl,
                                onCopyComic = copyUpcomingComic,
                                onShareComic = shareUpcomingComic
                            )
                        }
                        AppTab.CHARACTERS -> {
                            CharactersScreen(
                                uiState = charactersState,
                                isExpandedWidth = isExpandedWidth,
                                onEnsureLoaded = charactersViewModel::ensureLoaded,
                                onSelectCatalog = charactersViewModel::selectCatalog,
                                onQueryChange = charactersViewModel::updateQuery,
                                onSearchSubmit = charactersViewModel::submitSearch,
                                onSelectPublisher = charactersViewModel::selectPublisherFilter,
                                onSelectWorldRegion = charactersViewModel::selectWorldRegion,
                                onSelectCharacter = charactersViewModel::selectCharacter,
                                onRandomCharacter = charactersViewModel::pickRandomCharacter,
                                onLoadMore = charactersViewModel::loadMore,
                                onRetry = charactersViewModel::retry,
                                onOpenWeb = openWebUrl,
                                onCopy = copyCharacter,
                                onShare = shareCharacter
                            )
                        }
                        AppTab.HISTORY -> {
                            HistoryScreen(
                                uiState = uiState,
                                isExpandedWidth = isExpandedWidth,
                                onSelectIssue = viewModel::selectHistoryIssue,
                                onClearHistory = viewModel::clearHistory,
                                onGoToSpin = { viewModel.selectTab(AppTab.DISCOVER) },
                                onExploreSameSeries = { issue, step ->
                                    viewModel.exploreSameSeries(issue, step, fromHistory = true)
                                },
                                onOpenExplorer = explorerViewModel::openForComic,
                                onOpenWeb = openWebUrl,
                                onCopy = copyCitation,
                                onShare = shareCitation
                            )
                        }
                        AppTab.SETTINGS -> {
                            SettingsScreen(
                                uiState = uiState,
                                onRollModeChange = viewModel::updateRollMode,
                                onMaxIssueIdChange = viewModel::updateMaxIssueId,
                                onMaxSeriesIdChange = viewModel::updateMaxSeriesId,
                                onMaxAttemptsChange = viewModel::updateMaxAttempts,
                                onCooldownSecondsChange = viewModel::updateCooldownSeconds,
                                onResetDefaults = {
                                    viewModel.resetSettingsToDefaults()
                                    scope.launch {
                                        snackbarHostState.showSnackbar(resetMessage)
                                    }
                                },
                                onOpenComicsOrg = { openWebUrl("https://www.comics.org/") }
                            )
                        }
                    }
                }
            }
        }

        if (explorerState.isOpen) {
            IssueExplorerScreen(
                uiState = explorerState,
                isExpandedWidth = isExpandedWidth,
                onClose = explorerViewModel::close,
                onSelectTab = explorerViewModel::selectTab,
                onSelectVolume = explorerViewModel::selectVolume,
                onSelectIssue = explorerViewModel::selectIssue,
                onLoadMoreIssues = explorerViewModel::loadMoreIssues,
                onSelectCharacter = explorerViewModel::selectCharacter,
                onRetry = explorerViewModel::retry,
                onOpenWeb = openWebUrl,
                onCopyCharacter = copyCharacter,
                onShareCharacter = shareCharacter
            )
        }
    }
}

@Composable
private fun NavTabIcon(
    icon: ImageVector,
    badgeCount: Int
) {
    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Text(text = if (badgeCount > 99) "99+" else badgeCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = null)
        }
    } else {
        Icon(imageVector = icon, contentDescription = null)
    }
}
