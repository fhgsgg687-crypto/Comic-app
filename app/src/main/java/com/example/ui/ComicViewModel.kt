package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ComicIssueResult
import com.example.data.ComicRepository
import com.example.data.RollMode
import com.example.data.RollOutcome
import com.example.data.SameSeriesOutcome
import com.example.data.SeriesStep
import com.example.data.SettingsRepository
import com.example.data.SpinProgress
import com.example.data.SpinSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

enum class AppTab {
    DISCOVER,
    RELEASES,
    CHARACTERS,
    HISTORY,
    SETTINGS
}

sealed interface SpinUiState {
    data object Idle : SpinUiState
    data class Scanning(val progress: SpinProgress) : SpinUiState
    data class Success(val issue: ComicIssueResult) : SpinUiState
    data class EmptyResult(val attemptsTried: Int) : SpinUiState
    data class RateLimited(val message: String) : SpinUiState
    data class Error(val message: String) : SpinUiState
}

data class MainUiState(
    val activeTab: AppTab = AppTab.DISCOVER,
    val spinState: SpinUiState = SpinUiState.Idle,
    val settings: SpinSettings = SpinSettings(),
    val history: List<ComicIssueResult> = emptyList(),
    val selectedHistoryIssue: ComicIssueResult? = null,
    val cooldownRemainingMs: Long = 0L,
    val cooldownTotalMs: Long = 1000L,
    val isExploringSeries: Boolean = false,
    val seriesExplorerMessage: String? = null,
    val seriesPosition: Pair<Int, Int>? = null
) {
    val isScanning: Boolean
        get() = spinState is SpinUiState.Scanning

    val isCoolingDown: Boolean
        get() = cooldownRemainingMs > 0L

    val cooldownProgress: Float
        get() = if (cooldownTotalMs <= 0L) 0f else (cooldownRemainingMs.toFloat() / cooldownTotalMs.toFloat()).coerceIn(0f, 1f)

    val uniquePublisherCount: Int
        get() = history.map { it.publisher }.filter { it != "?" }.distinct().size

    val averageAttempts: String
        get() = if (history.isEmpty()) {
            "—"
        } else {
            String.format(Locale.US, "%.1f", history.map { it.attemptsUsed }.average())
        }
}

class ComicViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application.applicationContext)
    private val comicRepository = ComicRepository()

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var spinJob: Job? = null
    private var cooldownJob: Job? = null
    private var seriesExploreJob: Job? = null

    init {
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { savedSettings ->
                _uiState.update { it.copy(settings = savedSettings) }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                selectedHistoryIssue = if (tab == AppTab.HISTORY) it.selectedHistoryIssue else null
            )
        }
    }

    fun rollRandomComic() {
        val current = _uiState.value
        if (current.isScanning || current.isCoolingDown) return

        val activeSettings = current.settings
        val isIssueLookup = activeSettings.rollMode == RollMode.ALL_ISSUES

        spinJob?.cancel()
        seriesExploreJob?.cancel()
        spinJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExploringSeries = false,
                    seriesExplorerMessage = null,
                    seriesPosition = null,
                    spinState = SpinUiState.Scanning(
                        SpinProgress(
                            attempt = 1,
                            maxAttempts = activeSettings.maxAttempts,
                            currentTargetId = 0,
                            isIssueLookup = isIssueLookup,
                            skippedCount = 0,
                            stage = if (isIssueLookup) {
                                "Picking random GCD issue…"
                            } else {
                                "Picking random GCD series…"
                            }
                        )
                    )
                )
            }

            val outcome = comicRepository.rollRandomIssue(activeSettings) { progress ->
                _uiState.update { state ->
                    if (state.spinState is SpinUiState.Scanning) {
                        state.copy(spinState = SpinUiState.Scanning(progress))
                    } else {
                        state
                    }
                }
            }

            when (outcome) {
                is RollOutcome.Success -> {
                    val pos = comicRepository.getCachedSeriesPosition(
                        outcome.issue.seriesId,
                        outcome.issue.issueId
                    )
                    _uiState.update { state ->
                        val updatedHistory = (listOf(outcome.issue) + state.history).take(100)
                        state.copy(
                            spinState = SpinUiState.Success(outcome.issue),
                            history = updatedHistory,
                            seriesPosition = pos,
                            seriesExplorerMessage = null
                        )
                    }
                    startCooldown(activeSettings.cooldownSeconds)
                }
                is RollOutcome.NotFound -> {
                    _uiState.update {
                        it.copy(spinState = SpinUiState.EmptyResult(outcome.attemptsTried))
                    }
                    startCooldown(activeSettings.cooldownSeconds)
                }
                is RollOutcome.RateLimited -> {
                    _uiState.update {
                        it.copy(spinState = SpinUiState.RateLimited(outcome.message))
                    }
                    startCooldown(maxOf(activeSettings.cooldownSeconds, 3))
                }
                is RollOutcome.NetworkError -> {
                    _uiState.update {
                        it.copy(spinState = SpinUiState.Error(outcome.message))
                    }
                }
            }
        }
    }

    fun stopSpin() {
        spinJob?.cancel()
        spinJob = null
        _uiState.update { state ->
            val lastIssue = state.history.firstOrNull()
            state.copy(
                spinState = if (lastIssue != null) SpinUiState.Success(lastIssue) else SpinUiState.Idle
            )
        }
    }

    private fun startCooldown(seconds: Int) {
        val totalMs = (seconds.coerceAtLeast(1)) * 1000L
        cooldownJob?.cancel()
        cooldownJob = viewModelScope.launch {
            var remaining = totalMs
            _uiState.update {
                it.copy(cooldownRemainingMs = remaining, cooldownTotalMs = totalMs)
            }
            val stepMs = 50L
            while (remaining > 0L) {
                delay(stepMs)
                remaining = (remaining - stepMs).coerceAtLeast(0L)
                _uiState.update { it.copy(cooldownRemainingMs = remaining) }
            }
        }
    }

    fun exploreSameSeries(
        currentIssue: ComicIssueResult,
        step: SeriesStep,
        fromHistory: Boolean = false
    ) {
        val state = _uiState.value
        if (state.isExploringSeries || state.isScanning) return
        if (currentIssue.seriesId <= 0) return

        seriesExploreJob?.cancel()
        seriesExploreJob = viewModelScope.launch {
            _uiState.update {
                it.copy(isExploringSeries = true, seriesExplorerMessage = null)
            }
            val outcome = comicRepository.loadIssueInSameSeries(
                currentIssue = currentIssue,
                step = step,
                resolvePublisherNames = state.settings.resolvePublisherNames
            )
            when (outcome) {
                is SameSeriesOutcome.Success -> {
                    _uiState.update { s ->
                        val updatedHistory = (listOf(outcome.issue) + s.history)
                            .distinctBy { "${it.seriesId}_${it.issueId}_${it.issueNumber}" }
                            .take(100)
                        s.copy(
                            isExploringSeries = false,
                            seriesExplorerMessage = null,
                            seriesPosition = outcome.indexInSeries to outcome.totalInSeries,
                            history = updatedHistory,
                            spinState = if (!fromHistory) SpinUiState.Success(outcome.issue) else s.spinState,
                            selectedHistoryIssue = if (fromHistory) outcome.issue else s.selectedHistoryIssue
                        )
                    }
                }
                is SameSeriesOutcome.Boundary -> {
                    _uiState.update {
                        it.copy(
                            isExploringSeries = false,
                            seriesExplorerMessage = outcome.message
                        )
                    }
                }
                is SameSeriesOutcome.Error -> {
                    _uiState.update {
                        it.copy(
                            isExploringSeries = false,
                            seriesExplorerMessage = outcome.message
                        )
                    }
                }
            }
        }
    }

    fun selectHistoryIssue(issue: ComicIssueResult?) {
        val pos = issue?.let {
            comicRepository.getCachedSeriesPosition(it.seriesId, it.issueId)
        }
        _uiState.update {
            it.copy(
                selectedHistoryIssue = issue,
                seriesPosition = pos,
                seriesExplorerMessage = null
            )
        }
    }

    fun clearHistory() {
        _uiState.update {
            it.copy(history = emptyList(), selectedHistoryIssue = null)
        }
    }

    fun updateRollMode(mode: RollMode) {
        viewModelScope.launch {
            settingsRepository.updateRollMode(mode)
        }
    }

    fun updateMaxIssueId(value: Int) {
        viewModelScope.launch {
            settingsRepository.updateMaxIssueId(value)
        }
    }

    fun updateMaxSeriesId(value: Int) {
        viewModelScope.launch {
            settingsRepository.updateMaxSeriesId(value)
        }
    }

    fun updateMaxAttempts(value: Int) {
        viewModelScope.launch {
            settingsRepository.updateMaxAttempts(value)
        }
    }

    fun updateCooldownSeconds(value: Int) {
        viewModelScope.launch {
            settingsRepository.updateCooldownSeconds(value)
        }
    }

    fun resetSettingsToDefaults() {
        viewModelScope.launch {
            settingsRepository.resetDefaults()
        }
    }
}
