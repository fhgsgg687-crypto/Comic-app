package com.example.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class AiptPublisherFilter(val label: String) {
    ALL("All"),
    MARVEL("Marvel"),
    DC("DC"),
    IMAGE("Image"),
    DARK_HORSE("Dark Horse"),
    IDW("IDW"),
    BOOM("BOOM!"),
    DYNAMITE("Dynamite"),
    ONI("Oni Press"),
    TITAN("Titan"),
    VALIANT("Valiant"),
    ARCHIE("Archie"),
    VAULT("Vault"),
    DSTLRY("DSTLRY"),
    MAD_CAVE("Mad Cave"),
    MANGA_WORLD("Manga & World"),
    INDIE("Other Indie")
}

data class ReleaseMonthBucket(
    val monthKey: String,   // e.g., "2027-02"
    val label: String,      // e.g., "Feb 2027"
    val fullLabel: String   // e.g., "February 2027"
) {
    companion object {
        fun buildUpcomingWindow(monthsAhead: Int = 6): List<ReleaseMonthBucket> {
            val cal = Calendar.getInstance()
            cal.set(Calendar.DAY_OF_MONTH, 1)
            val keyFmt = SimpleDateFormat("yyyy-MM", Locale.US)
            val shortFmt = SimpleDateFormat("MMM yyyy", Locale.US)
            val fullFmt = SimpleDateFormat("MMMM yyyy", Locale.US)
            return (0..monthsAhead).map { offset ->
                val itemCal = (cal.clone() as Calendar).apply {
                    add(Calendar.MONTH, offset)
                }
                val date = itemCal.time
                ReleaseMonthBucket(
                    monthKey = keyFmt.format(date),
                    label = shortFmt.format(date),
                    fullLabel = fullFmt.format(date)
                )
            }
        }
    }
}

data class AiptSolicitationArticle(
    val postId: Int,
    val title: String,
    val articleUrl: String,
    val publishedDateLabel: String,
    val publishedAtMillis: Long,
    val publisherName: String,
    val publisherFilter: AiptPublisherFilter,
    val targetMonthKey: String?,     // "yyyy-MM"
    val targetMonthLabel: String?,   // "Feb 2027"
    val heroImageUrl: String?,
    val excerpt: String,
    val parsedComicsCount: Int
)

data class UpcomingComicRelease(
    val id: String,
    val title: String,
    val seriesNameGuess: String,
    val issueNumberGuess: String?,
    val publisherName: String,
    val publisherFilter: AiptPublisherFilter,
    val releaseDateLabel: String,    // e.g., "Feb 18, 2027" or "March 2027"
    val releaseMonthKey: String?,    // e.g., "2027-02"
    val releaseSortMillis: Long,
    val price: String?,
    val writers: String?,
    val artists: String?,
    val coverArtists: String?,
    val synopsis: String?,
    val coverImageUrl: String?,
    val sourceArticleTitle: String,
    val sourceArticleUrl: String
) {
    fun toExplorerSeed(): ComicIssueResult {
        return ComicIssueResult(
            pullId = kotlin.math.abs(id.hashCode().toLong()) + 1_000_000L,
            pulledAtMillis = System.currentTimeMillis(),
            attemptsUsed = 1,
            seriesId = 0,
            issueId = null,
            seriesName = seriesNameGuess.ifBlank { title },
            issueNumber = issueNumberGuess ?: "1",
            publicationDate = releaseDateLabel,
            publisher = publisherName,
            yearBegan = releaseMonthKey?.take(4),
            yearEnded = null,
            activeIssueCount = 0,
            issueTitle = null,
            variantName = null,
            price = price,
            pageCount = null,
            format = null,
            country = null,
            language = null,
            barcode = null,
            isbn = null,
            notes = synopsis,
            coverUrl = coverImageUrl,
            issueWebUrl = sourceArticleUrl,
            seriesWebUrl = sourceArticleUrl,
            stories = emptyList()
        )
    }

    fun formatShareText(): String = buildString {
        append(title)
        append(" (")
        append(publisherName)
        append(")")
        append("\nRelease: ")
        append(releaseDateLabel)
        price?.let { append(" · ").append(it) }
        writers?.let { append("\nWritten by: ").append(it) }
        artists?.let { append("\nArt by: ").append(it) }
        synopsis?.let { append("\n\n").append(it.take(320)) }
        append("\nSource (AIPT): ").append(sourceArticleUrl)
    }
}
