package com.example.data

data class VolumeSummary(
    val id: Int,
    val name: String,
    val startYear: String?,
    val issueCount: Int,
    val publisher: String?,
    val imageUrl: String?,
    val siteUrl: String?
) {
    val shortChipLabel: String
        get() = buildString {
            append(name)
            startYear?.let { append(" ($it)") }
        }
}

data class SeriesIssueItem(
    val id: Int,
    val issueNumber: String,
    val title: String?,
    val coverDate: String?,
    val storeDate: String?,
    val coverUrl: String?,
    val siteUrl: String?
) {
    val bestReleaseDate: String
        get() = storeDate ?: coverDate ?: "Date unknown"

    val formattedSubtitleDates: String
        get() = when {
            storeDate != null && coverDate != null && storeDate != coverDate ->
                "Released $storeDate · Cover $coverDate"
            storeDate != null -> "Released $storeDate"
            coverDate != null -> "Cover date $coverDate"
            else -> "Release date unknown"
        }
}

data class IssueCharacterCredit(
    val character: ComicCharacter,
    val roleLabel: String,
    val isHighlighted: Boolean
)

data class IssueDetailPayload(
    val issueId: Int,
    val issueNumber: String,
    val title: String?,
    val coverDate: String?,
    val storeDate: String?,
    val coverUrl: String?,
    val deck: String?,
    val siteUrl: String?,
    val characters: List<IssueCharacterCredit>,
    val teams: List<String>
)
