package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CharacterCatalog
import com.example.data.CharacterRepository
import com.example.data.ComicCharacter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PublisherFilter(val label: String) {
    ALL("All"),
    MARVEL("Marvel"),
    DC("DC"),
    DARK_HORSE("Dark Horse"),
    OTHER("Other")
}

enum class WorldRegionPreset(val label: String, val query: String) {
    GLOBAL("Global", ""),
    INDIAN("Indian", "Indian Raj Diamond"),
    EUROPEAN("European", "Franco-Belgian Tintin Asterix"),
    BRITISH("British", "British 2000 AD Beano"),
    INDIE("Indie", "Image Valiant indie")
}

data class CharactersUiState(
    val catalog: CharacterCatalog = CharacterCatalog.COMICS,
    val hasComicVineKey: Boolean = false,
    val query: String = "",
    val publisherFilter: PublisherFilter = PublisherFilter.ALL,
    val worldRegion: WorldRegionPreset = WorldRegionPreset.GLOBAL,
    val allComicsRoster: List<ComicCharacter> = emptyList(),
    val visibleItems: List<ComicCharacter> = emptyList(),
    val totalResults: Int? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isPickingRandom: Boolean = false,
    val hasMore: Boolean = false,
    val currentPage: Int = 1,
    val comicVineOffset: Int = 0,
    val worldOffset: Int = 0,
    val errorMessage: String? = null,
    val selectedCharacter: ComicCharacter? = null
)

class CharactersViewModel : ViewModel() {

    private val repository = CharacterRepository()

    private val _uiState = MutableStateFlow(
        CharactersUiState(
            catalog = if (repository.hasComicVineKey()) CharacterCatalog.COMIC_VINE else CharacterCatalog.COMICS,
            hasComicVineKey = repository.hasComicVineKey()
        )
    )
    val uiState: StateFlow<CharactersUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var searchDebounceJob: Job? = null
    private var hasInitialized = false

    fun ensureLoaded() {
        if (hasInitialized) return
        hasInitialized = true
        loadActiveCatalog(reset = true)
    }

    fun selectCatalog(catalog: CharacterCatalog) {
        if (_uiState.value.catalog == catalog && _uiState.value.visibleItems.isNotEmpty()) return
        searchDebounceJob?.cancel()
        _uiState.update {
            it.copy(
                catalog = catalog,
                selectedCharacter = null,
                errorMessage = null,
                totalResults = null,
                currentPage = 1,
                comicVineOffset = 0,
                worldOffset = 0,
                hasMore = false
            )
        }
        loadActiveCatalog(reset = true)
    }

    fun updateQuery(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
        val state = _uiState.value
        if (state.catalog == CharacterCatalog.COMICS && state.allComicsRoster.isNotEmpty()) {
            applyLocalComicsFilter()
        } else {
            searchDebounceJob?.cancel()
            searchDebounceJob = viewModelScope.launch {
                delay(420L)
                loadActiveCatalog(reset = true)
            }
        }
    }

    fun submitSearch() {
        searchDebounceJob?.cancel()
        val state = _uiState.value
        if (state.catalog == CharacterCatalog.COMICS && state.allComicsRoster.isNotEmpty()) {
            applyLocalComicsFilter()
        } else {
            loadActiveCatalog(reset = true)
        }
    }

    fun selectPublisherFilter(filter: PublisherFilter) {
        _uiState.update { it.copy(publisherFilter = filter) }
        applyLocalComicsFilter()
    }

    fun selectWorldRegion(preset: WorldRegionPreset) {
        _uiState.update { it.copy(worldRegion = preset, worldOffset = 0) }
        loadActiveCatalog(reset = true)
    }

    fun selectCharacter(character: ComicCharacter?) {
        _uiState.update { it.copy(selectedCharacter = character) }
    }

    fun retry() {
        loadActiveCatalog(reset = true)
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasMore) return
        loadActiveCatalog(reset = false)
    }

    fun pickRandomCharacter() {
        val state = _uiState.value
        if (state.isPickingRandom) return

        when (state.catalog) {
            CharacterCatalog.COMIC_VINE -> {
                viewModelScope.launch {
                    _uiState.update { it.copy(isPickingRandom = true, errorMessage = null) }
                    val randomChar = repository.loadRandomComicVineCharacter()
                        ?: _uiState.value.visibleItems.randomOrNull()
                    _uiState.update {
                        it.copy(
                            isPickingRandom = false,
                            selectedCharacter = randomChar,
                            errorMessage = if (randomChar == null && !repository.hasComicVineKey()) {
                                "Add COMIC_VINE_API_KEY in AI Studio Secrets (or GitHub Repo Secrets) to roll from 160,000+ Comic Vine characters."
                            } else if (randomChar == null) {
                                "Could not fetch a random Comic Vine character. Please try again."
                            } else null
                        )
                    }
                }
            }
            CharacterCatalog.COMICS -> {
                val pool = state.visibleItems.ifEmpty { state.allComicsRoster }
                if (pool.isNotEmpty()) {
                    _uiState.update { it.copy(selectedCharacter = pool.random()) }
                } else {
                    viewModelScope.launch {
                        _uiState.update { it.copy(isPickingRandom = true) }
                        val res = repository.loadComicsRoster()
                        _uiState.update {
                            it.copy(
                                isPickingRandom = false,
                                allComicsRoster = res.items,
                                visibleItems = res.items,
                                selectedCharacter = res.items.randomOrNull(),
                                errorMessage = res.errorMessage
                            )
                        }
                    }
                }
            }
            CharacterCatalog.MANGA -> {
                viewModelScope.launch {
                    _uiState.update { it.copy(isPickingRandom = true, errorMessage = null) }
                    val randomChar = repository.loadRandomMangaCharacter()
                        ?: _uiState.value.visibleItems.randomOrNull()
                    _uiState.update {
                        it.copy(
                            isPickingRandom = false,
                            selectedCharacter = randomChar,
                            errorMessage = if (randomChar == null) {
                                "Could not fetch a random manga character. Please try again."
                            } else null
                        )
                    }
                }
            }
            CharacterCatalog.WORLD -> {
                val pool = state.visibleItems
                if (pool.isNotEmpty()) {
                    _uiState.update { it.copy(selectedCharacter = pool.random()) }
                } else {
                    loadActiveCatalog(reset = true)
                }
            }
        }
    }

    private fun loadActiveCatalog(reset: Boolean) {
        loadJob?.cancel()
        val snapshot = _uiState.value

        loadJob = viewModelScope.launch {
            _uiState.update {
                if (reset) {
                    it.copy(
                        isLoading = true,
                        isLoadingMore = false,
                        errorMessage = null,
                        visibleItems = if (snapshot.catalog == CharacterCatalog.COMICS && snapshot.allComicsRoster.isNotEmpty()) {
                            it.visibleItems
                        } else {
                            emptyList()
                        }
                    )
                } else {
                    it.copy(isLoadingMore = true, errorMessage = null)
                }
            }

            when (snapshot.catalog) {
                CharacterCatalog.COMIC_VINE -> {
                    val nextOffset = if (reset) 0 else snapshot.comicVineOffset + 24
                    val result = repository.loadComicVineCharacters(
                        query = snapshot.query,
                        offset = nextOffset
                    )
                    _uiState.update { current ->
                        val merged = if (reset) {
                            result.items
                        } else {
                            (current.visibleItems + result.items).distinctBy { it.id }
                        }
                        current.copy(
                            isLoading = false,
                            isLoadingMore = false,
                            visibleItems = merged,
                            totalResults = result.totalResults ?: current.totalResults,
                            comicVineOffset = nextOffset,
                            hasMore = result.hasMore,
                            errorMessage = if (merged.isEmpty()) result.errorMessage else null
                        )
                    }
                }
                CharacterCatalog.COMICS -> {
                    val result = repository.loadComicsRoster()
                    if (result.errorMessage != null && result.items.isEmpty()) {
                        _uiState.update {
                            it.copy(isLoading = false, errorMessage = result.errorMessage)
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                allComicsRoster = result.items,
                                hasMore = false,
                                errorMessage = null
                            )
                        }
                        applyLocalComicsFilter()
                    }
                }
                CharacterCatalog.MANGA -> {
                    val nextPage = if (reset) 1 else snapshot.currentPage + 1
                    val result = repository.loadMangaCharacters(
                        query = snapshot.query,
                        page = nextPage
                    )
                    _uiState.update { current ->
                        val merged = if (reset) {
                            result.items
                        } else {
                            (current.visibleItems + result.items).distinctBy { it.id }
                        }
                        current.copy(
                            isLoading = false,
                            isLoadingMore = false,
                            visibleItems = merged,
                            currentPage = nextPage,
                            hasMore = result.hasMore,
                            errorMessage = if (merged.isEmpty()) result.errorMessage else null
                        )
                    }
                }
                CharacterCatalog.WORLD -> {
                    val nextOffset = if (reset) 0 else snapshot.worldOffset + 24
                    val effectiveQuery = snapshot.query.trim().ifEmpty { snapshot.worldRegion.query }
                    val result = repository.searchWorldCharacters(
                        query = effectiveQuery,
                        offset = nextOffset
                    )
                    _uiState.update { current ->
                        val merged = if (reset) {
                            result.items
                        } else {
                            (current.visibleItems + result.items).distinctBy { it.id }
                        }
                        current.copy(
                            isLoading = false,
                            isLoadingMore = false,
                            visibleItems = merged,
                            worldOffset = nextOffset,
                            hasMore = result.hasMore,
                            errorMessage = if (merged.isEmpty()) result.errorMessage else null
                        )
                    }
                }
            }
        }
    }

    private fun applyLocalComicsFilter() {
        _uiState.update { state ->
            val q = state.query.trim().lowercase()
            val filtered = state.allComicsRoster.filter { ch ->
                val matchesPub = when (state.publisherFilter) {
                    PublisherFilter.ALL -> true
                    PublisherFilter.MARVEL -> ch.publisher.contains("marvel", ignoreCase = true)
                    PublisherFilter.DC -> ch.publisher.contains("dc", ignoreCase = true)
                    PublisherFilter.DARK_HORSE -> ch.publisher.contains("dark horse", ignoreCase = true)
                    PublisherFilter.OTHER -> !ch.publisher.contains("marvel", ignoreCase = true) &&
                        !ch.publisher.contains("dc", ignoreCase = true) &&
                        !ch.publisher.contains("dark horse", ignoreCase = true)
                }
                val matchesQuery = q.isEmpty() ||
                    ch.name.lowercase().contains(q) ||
                    ch.subtitle.orEmpty().lowercase().contains(q) ||
                    ch.publisher.lowercase().contains(q) ||
                    ch.aliases.any { it.lowercase().contains(q) }
                matchesPub && matchesQuery
            }
            state.copy(visibleItems = filtered, isLoading = false)
        }
    }
}
