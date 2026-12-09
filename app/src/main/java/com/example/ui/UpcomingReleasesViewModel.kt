package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiptPublisherFilter
import com.example.data.AiptReleasesRepository
import com.example.data.AiptSolicitationArticle
import com.example.data.ReleaseMonthBucket
import com.example.data.UpcomingComicRelease
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class ReleasesViewMode {
    COMICS,
    CATALOGS
}

data class UpcomingReleasesUiState(
    val viewMode: ReleasesViewMode = ReleasesViewMode.COMICS,
    val monthBuckets: List<ReleaseMonthBucket> = ReleaseMonthBucket.buildUpcomingWindow(6),
    val selectedMonthKey: String? = null, // null = All upcoming 6 months
    val publisherFilter: AiptPublisherFilter = AiptPublisherFilter.ALL,
    val query: String = "",
    val allComics: List<UpcomingComicRelease> = emptyList(),
    val articles: List<AiptSolicitationArticle> = emptyList(),
    val selectedComic: UpcomingComicRelease? = null,
    val selectedArticle: AiptSolicitationArticle? = null,
    val selectedArticleComics: List<UpcomingComicRelease> = emptyList(),
    val isLoadingArticleComics: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val currentPage: Int = 1,
    val hasMorePages: Boolean = false,
    val errorMessage: String? = null,
    val hasLoadedOnce: Boolean = false
) {
    val visibleComics: List<UpcomingComicRelease>
        get() {
            val q = query.trim().lowercase(Locale.US)
            return allComics.filter { item ->
                val matchesMonth = selectedMonthKey == null || item.releaseMonthKey == selectedMonthKey
                val matchesPub = publisherFilter == AiptPublisherFilter.ALL || item.publisherFilter == publisherFilter
                val matchesQuery = q.isEmpty() ||
                    item.title.lowercase(Locale.US).contains(q) ||
                    item.publisherName.lowercase(Locale.US).contains(q) ||
                    (item.writers?.lowercase(Locale.US)?.contains(q) == true) ||
                    (item.artists?.lowercase(Locale.US)?.contains(q) == true) ||
                    (item.synopsis?.lowercase(Locale.US)?.contains(q) == true)
                matchesMonth && matchesPub && matchesQuery
            }
        }

    val visibleArticles: List<AiptSolicitationArticle>
        get() {
            val q = query.trim().lowercase(Locale.US)
            return articles.filter { art ->
                val matchesMonth = selectedMonthKey == null || art.targetMonthKey == selectedMonthKey
                val matchesPub = publisherFilter == AiptPublisherFilter.ALL || art.publisherFilter == publisherFilter
                val matchesQuery = q.isEmpty() ||
                    art.title.lowercase(Locale.US).contains(q) ||
                    art.publisherName.lowercase(Locale.US).contains(q)
                matchesMonth && matchesPub && matchesQuery
            }
        }

    val availablePublishers: List<AiptPublisherFilter>
        get() {
            val present = allComics.map { it.publisherFilter }.toSet() +
                articles.map { it.publisherFilter }.toSet()
            return AiptPublisherFilter.entries.filter {
                it == AiptPublisherFilter.ALL || present.contains(it)
            }
        }
}

class UpcomingReleasesViewModel : ViewModel() {

    private val repository = AiptReleasesRepository()

    private val _uiState = MutableStateFlow(UpcomingReleasesUiState())
    val uiState: StateFlow<UpcomingReleasesUiState> = _uiState.asStateFlow()

    private var fetchJob: Job? = null

    fun ensureLoaded() {
        val current = _uiState.value
        if (current.hasLoadedOnce || current.isLoading) return
        refresh()
    }

    fun refresh() {
        val buckets = ReleaseMonthBucket.buildUpcomingWindow(6)
        val validKeys = buckets.map { it.monthKey }.toSet()
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    monthBuckets = buckets,
                    isLoading = true,
                    errorMessage = null,
                    currentPage = 1
                )
            }
            val result = repository.fetchUpcomingSolicitations(page = 1, validMonthKeys = validKeys)
            result.fold(
                onSuccess = { batch ->
                    _uiState.update {
                        it.copy(
                            allComics = batch.comics,
                            articles = batch.articles,
                            hasMorePages = batch.hasMorePages,
                            currentPage = 1,
                            isLoading = false,
                            hasLoadedOnce = true,
                            errorMessage = null
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            hasLoadedOnce = true,
                            errorMessage = err.message ?: "Failed to load upcoming comics from AIPT."
                        )
                    }
                }
            )
        }
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasMorePages) return
        val nextPage = state.currentPage + 1
        val validKeys = state.monthBuckets.map { it.monthKey }.toSet()

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            val result = repository.fetchUpcomingSolicitations(page = nextPage, validMonthKeys = validKeys)
            result.fold(
                onSuccess = { batch ->
                    _uiState.update { s ->
                        val mergedComics = (s.allComics + batch.comics)
                            .distinctBy { "${it.publisherName}_${it.title}_${it.releaseDateLabel}".lowercase(Locale.US) }
                            .sortedWith(compareBy<UpcomingComicRelease> { it.releaseSortMillis }.thenBy { it.title })
                        val mergedArticles = (s.articles + batch.articles)
                            .distinctBy { it.articleUrl }
                            .sortedByDescending { it.publishedAtMillis }
                        s.copy(
                            allComics = mergedComics,
                            articles = mergedArticles,
                            hasMorePages = batch.hasMorePages,
                            currentPage = nextPage,
                            isLoadingMore = false
                        )
                    }
                },
                onFailure = {
                    _uiState.update { it.copy(isLoadingMore = false) }
                }
            )
        }
    }

    fun setViewMode(mode: ReleasesViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
    }

    fun selectMonth(monthKey: String?) {
        _uiState.update { it.copy(selectedMonthKey = monthKey) }
    }

    fun selectPublisher(publisher: AiptPublisherFilter) {
        _uiState.update { it.copy(publisherFilter = publisher) }
    }

    fun updateQuery(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    fun selectComic(comic: UpcomingComicRelease?) {
        _uiState.update { it.copy(selectedComic = comic) }
    }

    fun openArticle(article: AiptSolicitationArticle?) {
        if (article == null) {
            _uiState.update {
                it.copy(
                    selectedArticle = null,
                    selectedArticleComics = emptyList(),
                    isLoadingArticleComics = false
                )
            }
            return
        }

        val existing = _uiState.value.allComics.filter { it.sourceArticleUrl == article.articleUrl }
        _uiState.update {
            it.copy(
                selectedArticle = article,
                selectedArticleComics = existing,
                isLoadingArticleComics = existing.isEmpty()
            )
        }
        if (existing.isEmpty()) {
            viewModelScope.launch {
                val loaded = repository.fetchArticleDetailComics(article).getOrNull().orEmpty()
                _uiState.update { s ->
                    if (s.selectedArticle?.articleUrl == article.articleUrl) {
                        s.copy(
                            selectedArticleComics = loaded,
                            isLoadingArticleComics = false
                        )
                    } else s
                }
            }
        }
    }
}
