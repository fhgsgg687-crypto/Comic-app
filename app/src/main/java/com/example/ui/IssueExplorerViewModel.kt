package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ComicCharacter
import com.example.data.ComicIssueResult
import com.example.data.IssueDetailPayload
import com.example.data.IssueExplorerRepository
import com.example.data.SeriesIssueItem
import com.example.data.VolumeSummary
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ExplorerTab {
    CHARACTERS,
    ALL_ISSUES
}

data class IssueExplorerUiState(
    val isOpen: Boolean = false,
    val sourceComic: ComicIssueResult? = null,
    val activeTab: ExplorerTab = ExplorerTab.CHARACTERS,
    val matchingVolumes: List<VolumeSummary> = emptyList(),
    val selectedVolume: VolumeSummary? = null,
    val issues: List<SeriesIssueItem> = emptyList(),
    val totalIssuesInVolume: Int = 0,
    val selectedIssueItem: SeriesIssueItem? = null,
    val issueDetail: IssueDetailPayload? = null,
    val selectedCharacter: ComicCharacter? = null,
    val isLoadingVolume: Boolean = false,
    val isLoadingIssueDetail: Boolean = false,
    val isLoadingMoreIssues: Boolean = false,
    val errorMessage: String? = null,
    val detailErrorMessage: String? = null
) {
    val hasMoreIssues: Boolean
        get() = issues.size < totalIssuesInVolume
}

class IssueExplorerViewModel : ViewModel() {

    private val repository = IssueExplorerRepository()

    private val _uiState = MutableStateFlow(IssueExplorerUiState())
    val uiState: StateFlow<IssueExplorerUiState> = _uiState.asStateFlow()

    private var openJob: Job? = null
    private var detailJob: Job? = null
    private var loadMoreJob: Job? = null

    fun openForComic(comic: ComicIssueResult) {
        openJob?.cancel()
        detailJob?.cancel()
        loadMoreJob?.cancel()

        _uiState.value = IssueExplorerUiState(
            isOpen = true,
            sourceComic = comic,
            activeTab = ExplorerTab.CHARACTERS,
            isLoadingVolume = true
        )

        openJob = viewModelScope.launch {
            val volRes = repository.searchMatchingVolumes(
                seriesName = comic.seriesName,
                yearBegan = comic.yearBegan,
                publisherHint = comic.publisher
            )
            val volumes = volRes.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        isLoadingVolume = false,
                        errorMessage = err.message ?: "Could not search Comic Vine for this series."
                    )
                }
                return@launch
            }

            if (volumes.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isLoadingVolume = false,
                        errorMessage = "No matching Comic Vine series found for “${comic.seriesName}”. Some rare or regional GCD titles aren't indexed on Comic Vine."
                    )
                }
                return@launch
            }

            val bestVolume = volumes.first()
            _uiState.update {
                it.copy(
                    matchingVolumes = volumes,
                    selectedVolume = bestVolume
                )
            }
            loadVolumeAndInitialIssue(
                volume = bestVolume,
                preferredIssueNumber = comic.issueNumber,
                fallbackPublisher = bestVolume.publisher ?: comic.publisher
            )
        }
    }

    fun selectVolume(volume: VolumeSummary) {
        if (_uiState.value.selectedVolume?.id == volume.id) return
        openJob?.cancel()
        detailJob?.cancel()
        loadMoreJob?.cancel()
        val comic = _uiState.value.sourceComic
        _uiState.update {
            it.copy(
                selectedVolume = volume,
                issues = emptyList(),
                totalIssuesInVolume = 0,
                selectedIssueItem = null,
                issueDetail = null,
                selectedCharacter = null,
                isLoadingVolume = true,
                errorMessage = null,
                detailErrorMessage = null
            )
        }
        openJob = viewModelScope.launch {
            loadVolumeAndInitialIssue(
                volume = volume,
                preferredIssueNumber = comic?.issueNumber ?: "1",
                fallbackPublisher = volume.publisher ?: comic?.publisher ?: "Comics"
            )
        }
    }

    private suspend fun loadVolumeAndInitialIssue(
        volume: VolumeSummary,
        preferredIssueNumber: String,
        fallbackPublisher: String
    ) {
        val issuesRes = repository.loadVolumeIssues(volumeId = volume.id, offset = 0, limit = 50)
        val (issueList, total) = issuesRes.getOrElse { err ->
            _uiState.update {
                it.copy(
                    isLoadingVolume = false,
                    errorMessage = err.message ?: "Could not load issues for ${volume.name}."
                )
            }
            return
        }

        val cleanTarget = preferredIssueNumber.trim().removePrefix("#").trim()
        val matched = issueList.firstOrNull {
            it.issueNumber.trim().equals(cleanTarget, ignoreCase = true)
        } ?: if (total > issueList.size) {
            repository.findSpecificIssueInVolume(volume.id, cleanTarget)
        } else {
            null
        }

        val initialIssue = matched ?: issueList.firstOrNull()

        _uiState.update {
            it.copy(
                isLoadingVolume = false,
                issues = issueList,
                totalIssuesInVolume = maxOf(total, issueList.size),
                selectedIssueItem = initialIssue,
                errorMessage = if (issueList.isEmpty()) "No issues listed for ${volume.name}." else null
            )
        }

        if (initialIssue != null) {
            fetchIssueDetail(initialIssue, fallbackPublisher)
        }
    }

    fun selectIssue(issue: SeriesIssueItem) {
        val fallbackPub = _uiState.value.selectedVolume?.publisher
            ?: _uiState.value.sourceComic?.publisher
            ?: "Comics"
        _uiState.update {
            it.copy(
                selectedIssueItem = issue,
                activeTab = ExplorerTab.CHARACTERS,
                selectedCharacter = null,
                detailErrorMessage = null
            )
        }
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            fetchIssueDetail(issue, fallbackPub)
        }
    }

    private suspend fun fetchIssueDetail(issue: SeriesIssueItem, fallbackPublisher: String) {
        _uiState.update {
            it.copy(isLoadingIssueDetail = true, detailErrorMessage = null, issueDetail = null)
        }
        val detailRes = repository.loadIssueDetailsWithCharacters(
            issueId = issue.id,
            fallbackPublisher = fallbackPublisher
        )
        detailRes.fold(
            onSuccess = { payload ->
                _uiState.update {
                    it.copy(
                        isLoadingIssueDetail = false,
                        issueDetail = payload,
                        detailErrorMessage = null
                    )
                }
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        isLoadingIssueDetail = false,
                        detailErrorMessage = err.message ?: "Could not load characters for this issue."
                    )
                }
            }
        )
    }

    fun loadMoreIssues() {
        val state = _uiState.value
        val volume = state.selectedVolume ?: return
        if (state.isLoadingMoreIssues || !state.hasMoreIssues) return

        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreIssues = true) }
            val res = repository.loadVolumeIssues(
                volumeId = volume.id,
                offset = state.issues.size,
                limit = 50
            )
            res.fold(
                onSuccess = { (more, total) ->
                    _uiState.update { s ->
                        val merged = (s.issues + more).distinctBy { it.id }
                        s.copy(
                            isLoadingMoreIssues = false,
                            issues = merged,
                            totalIssuesInVolume = maxOf(total, merged.size)
                        )
                    }
                },
                onFailure = {
                    _uiState.update { it.copy(isLoadingMoreIssues = false) }
                }
            )
        }
    }

    fun selectTab(tab: ExplorerTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectCharacter(character: ComicCharacter?) {
        _uiState.update { it.copy(selectedCharacter = character) }
    }

    fun retry() {
        val comic = _uiState.value.sourceComic ?: return
        openForComic(comic)
    }

    fun close() {
        openJob?.cancel()
        detailJob?.cancel()
        loadMoreJob?.cancel()
        _uiState.value = IssueExplorerUiState(isOpen = false)
    }
}
