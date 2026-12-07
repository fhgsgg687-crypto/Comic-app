package com.example.data

enum class RollMode {
    ALL_ISSUES,
    RANDOM_SERIES
}

data class ComicStory(
    val title: String,
    val feature: String,
    val type: String,
    val pageCount: String?,
    val script: String?,
    val pencils: String?
)

data class ComicIssueResult(
    val pullId: Long,
    val pulledAtMillis: Long,
    val attemptsUsed: Int,
    val seriesId: Int,
    val issueId: String?,
    val seriesName: String,
    val issueNumber: String,
    val publicationDate: String,
    val publisher: String,
    val yearBegan: String?,
    val yearEnded: String?,
    val activeIssueCount: Int,
    val issueTitle: String?,
    val variantName: String?,
    val price: String?,
    val pageCount: String?,
    val format: String?,
    val country: String?,
    val language: String?,
    val barcode: String?,
    val isbn: String?,
    val notes: String?,
    val coverUrl: String?,
    val issueWebUrl: String?,
    val seriesWebUrl: String,
    val stories: List<ComicStory>
) {
    val displayTitle: String
        get() = "$seriesName #$issueNumber"

    val yearSpan: String?
        get() = when {
            yearBegan != null && yearEnded != null && yearBegan != yearEnded -> "$yearBegan–$yearEnded"
            yearBegan != null -> yearBegan
            else -> null
        }

    fun formatCitation(): String = buildString {
        appendLine("$seriesName #$issueNumber")
        appendLine("Date: $publicationDate")
        appendLine("Publisher: $publisher")
        issueWebUrl?.let { append("Link: $it") }
    }.trim()
}

data class SpinProgress(
    val attempt: Int,
    val maxAttempts: Int,
    val currentTargetId: Int,
    val isIssueLookup: Boolean,
    val skippedCount: Int,
    val stage: String
)

data class SpinSettings(
    val rollMode: RollMode = RollMode.ALL_ISSUES,
    val maxIssueId: Int = DEFAULT_MAX_ISSUE_ID,
    val maxSeriesId: Int = DEFAULT_MAX_SERIES_ID,
    val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
    val cooldownSeconds: Int = DEFAULT_COOLDOWN_SECONDS,
    val resolvePublisherNames: Boolean = true
) {
    companion object {
        // Grand Comics Database holds 2.1M+ issues (IDs extend past 2.5M)
        const val DEFAULT_MAX_ISSUE_ID = 2_600_000
        const val MIN_MAX_ISSUE_ID = 100_000
        const val MAX_MAX_ISSUE_ID = 3_500_000

        // Grand Comics Database holds 212k+ series (IDs extend past 260k)
        const val DEFAULT_MAX_SERIES_ID = 260_000
        const val MIN_MAX_SERIES_ID = 25_000
        const val MAX_MAX_SERIES_ID = 500_000

        const val DEFAULT_MAX_ATTEMPTS = 30
        const val MIN_MAX_ATTEMPTS = 5
        const val MAX_MAX_ATTEMPTS = 60

        const val DEFAULT_COOLDOWN_SECONDS = 1
        const val MIN_COOLDOWN_SECONDS = 1
        const val MAX_COOLDOWN_SECONDS = 5
    }
}

sealed interface RollOutcome {
    data class Success(val issue: ComicIssueResult) : RollOutcome
    data class NotFound(val attemptsTried: Int) : RollOutcome
    data class RateLimited(val message: String) : RollOutcome
    data class NetworkError(val message: String) : RollOutcome
}

enum class SeriesStep {
    PREVIOUS,
    RANDOM,
    NEXT
}

sealed interface SameSeriesOutcome {
    data class Success(
        val issue: ComicIssueResult,
        val indexInSeries: Int,
        val totalInSeries: Int
    ) : SameSeriesOutcome
    data class Boundary(val message: String) : SameSeriesOutcome
    data class Error(val message: String) : SameSeriesOutcome
}
