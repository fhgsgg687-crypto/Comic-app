package com.example.data

import androidx.core.text.HtmlCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Extracts publisher, target solicitation month, individual upcoming comic entries,
 * release/on-sale dates, cover art, creators, prices, and synopses from AIPT Comics articles.
 */
object AiptSolicitationsParser {

    private val blockSplitRegex = Regex(
        """(<h[1-6][^>]*>.*?</h[1-6]>|<figure[^>]*>.*?</figure>|<p[^>]*>.*?</p>|<li[^>]*>.*?</li>|<hr[^>]*>)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val imgUrlRegex = Regex(
        """<img[^>]+(?:data-lazy-src|data-src|src)=["'](https?://[^"']+\.(?:jpg|jpeg|png|webp)(?:\?[^"']*)?)["']""",
        RegexOption.IGNORE_CASE
    )
    private val srcsetUrlRegex = Regex(
        """(?:data-lazy-srcset|srcset)=["'](https?://[^\s"']+\.(?:jpg|jpeg|png|webp))""",
        RegexOption.IGNORE_CASE
    )
    private val strongStartRegex = Regex(
        """^\s*<p[^>]*>\s*(?:<span[^>]*>)?\s*<(?:strong|b)>(.*?)</(?:strong|b)>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val headingInnerRegex = Regex(
        """^\s*<h[1-6][^>]*>(.*?)</h[1-6]>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val monthYearRegex = Regex(
        """\b(January|February|March|April|May|June|July|August|September|October|November|December|Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)\.?\s+(20\d{2})\b""",
        RegexOption.IGNORE_CASE
    )
    private val fullTextDateRegex = Regex(
        """(?:in shops|on[\s-]*sale|release date|releasing|ships|available|street date)?\s*:?\s*\b(January|February|March|April|May|June|July|August|September|October|November|December|Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)\.?\s+(\d{1,2})(?:st|nd|rd|th)?(?:,?\s+(20\d{2}))?\b""",
        RegexOption.IGNORE_CASE
    )
    private val slashDateRegex = Regex(
        """(?:on[\s-]*sale|in shops|release)\s*:?\s*(\d{1,2})/(\d{1,2})/(\d{2,4})\b""",
        RegexOption.IGNORE_CASE
    )
    private val priceRegex = Regex("""(\$\d{1,3}(?:\.\d{2})?(?:\s*US)?)""", RegexOption.IGNORE_CASE)
    private val issueNumberRegex = Regex("""#(\d+(?:\.\d+|AU|LR|INH)?|[A-Z]?0\b)""", RegexOption.IGNORE_CASE)
    private val tagStripRegex = Regex("""<[^>]+>""")
    private val wsRegex = Regex("""\s+""")

    private val nonComicHeadings = setOf(
        "share this:", "related", "related posts", "table of contents",
        "comic solicitations", "solicitations", "advertisement", "subscribe",
        "trending on aipt", "newsletter", "about the author"
    )

    data class MonthParseResult(
        val monthKey: String,
        val shortLabel: String,
        val sortMillis: Long
    )

    data class ExactDateParseResult(
        val displayLabel: String,
        val monthKey: String,
        val sortMillis: Long
    )

    fun detectPublisher(title: String, tagsOrSlug: String = ""): Pair<String, AiptPublisherFilter> {
        val hay = "$title $tagsOrSlug".lowercase(Locale.US)
        return when {
            hay.contains("marvel") -> "Marvel Comics" to AiptPublisherFilter.MARVEL
            hay.contains("dc comics") || Regex("""\bdc\b""").containsMatchIn(hay) ->
                "DC Comics" to AiptPublisherFilter.DC
            hay.contains("image comics") || hay.contains("skybound") || hay.contains("ghost machine") ||
                Regex("""\bimage\b""").containsMatchIn(hay) ->
                "Image Comics" to AiptPublisherFilter.IMAGE
            hay.contains("dark horse") -> "Dark Horse Comics" to AiptPublisherFilter.DARK_HORSE
            hay.contains("idw") -> "IDW Publishing" to AiptPublisherFilter.IDW
            hay.contains("boom!") || hay.contains("boom studios") || hay.contains("boom! studios") ->
                "BOOM! Studios" to AiptPublisherFilter.BOOM
            hay.contains("dynamite") -> "Dynamite Entertainment" to AiptPublisherFilter.DYNAMITE
            hay.contains("oni press") || Regex("""\boni\b""").containsMatchIn(hay) ->
                "Oni Press" to AiptPublisherFilter.ONI
            hay.contains("titan comics") || hay.contains("titan manga") || Regex("""\btitan\b""").containsMatchIn(hay) ->
                "Titan Comics" to AiptPublisherFilter.TITAN
            hay.contains("valiant") -> "Valiant Comics" to AiptPublisherFilter.VALIANT
            hay.contains("archie") -> "Archie Comics" to AiptPublisherFilter.ARCHIE
            hay.contains("vault") -> "Vault Comics" to AiptPublisherFilter.VAULT
            hay.contains("dstlry") -> "DSTLRY" to AiptPublisherFilter.DSTLRY
            hay.contains("mad cave") -> "Mad Cave Studios" to AiptPublisherFilter.MAD_CAVE
            hay.contains("viz media") -> "VIZ Media" to AiptPublisherFilter.MANGA_WORLD
            hay.contains("kodansha") -> "Kodansha Comics" to AiptPublisherFilter.MANGA_WORLD
            hay.contains("yen press") -> "Yen Press" to AiptPublisherFilter.MANGA_WORLD
            hay.contains("seven seas") -> "Seven Seas" to AiptPublisherFilter.MANGA_WORLD
            hay.contains("tokyopop") -> "TOKYOPOP" to AiptPublisherFilter.MANGA_WORLD
            hay.contains("square enix") -> "Square Enix Manga" to AiptPublisherFilter.MANGA_WORLD
            hay.contains("manga") || hay.contains("webtoon") || hay.contains("manhwa") ->
                "Manga & World" to AiptPublisherFilter.MANGA_WORLD
            hay.contains("2000 ad") || hay.contains("rebellion") ->
                "2000 AD / Rebellion" to AiptPublisherFilter.MANGA_WORLD
            hay.contains("humanoids") -> "Humanoids" to AiptPublisherFilter.MANGA_WORLD
            hay.contains("europe comics") -> "Europe Comics" to AiptPublisherFilter.MANGA_WORLD
            hay.contains("ablaze") -> "ABLAZE" to AiptPublisherFilter.INDIE
            hay.contains("aftershock") -> "AfterShock" to AiptPublisherFilter.INDIE
            hay.contains("awa") -> "AWA Studios" to AiptPublisherFilter.INDIE
            hay.contains("zenescope") -> "Zenescope" to AiptPublisherFilter.INDIE
            hay.contains("magnetic press") -> "Magnetic Press" to AiptPublisherFilter.MANGA_WORLD
            hay.contains("bad idea") -> "Bad Idea" to AiptPublisherFilter.INDIE
            hay.contains("massive") -> "Massive Publishing" to AiptPublisherFilter.INDIE
            hay.contains("ahoy") -> "AHOY Comics" to AiptPublisherFilter.INDIE
            else -> "World & Indie" to AiptPublisherFilter.INDIE
        }
    }

    fun detectTargetMonth(title: String, fallbackPostDateIso: String? = null): MonthParseResult? {
        val m = monthYearRegex.find(title)
        if (m != null) {
            val monthNum = monthNameToNumber(m.groupValues[1])
            val yearNum = m.groupValues[2].toIntOrNull()
            if (monthNum != null && yearNum != null) {
                return buildMonthResult(yearNum, monthNum)
            }
        }
        // Fallback: use post publish date + 2 months (if post is about upcoming solicitations)
        if (!fallbackPostDateIso.isNullOrBlank()) {
            val parsed = runCatching {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(fallbackPostDateIso.take(10))
            }.getOrNull()
            if (parsed != null) {
                val cal = Calendar.getInstance().apply {
                    time = parsed
                    add(Calendar.MONTH, 2)
                }
                return buildMonthResult(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
            }
        }
        return null
    }

    fun parseSolicitationEntries(
        postId: Int,
        postTitle: String,
        articleUrl: String,
        publisherName: String,
        publisherFilter: AiptPublisherFilter,
        targetMonth: MonthParseResult?,
        heroImageUrl: String?,
        htmlContent: String
    ): List<UpcomingComicRelease> {
        val blocks = blockSplitRegex.findAll(htmlContent).map { it.value }.toList()
        if (blocks.isEmpty()) return emptyList()

        val defaultYear = targetMonth?.monthKey?.substringBefore('-')?.toIntOrNull()
            ?: Calendar.getInstance().get(Calendar.YEAR)

        data class MutableEntry(
            val title: String,
            var imageUrl: String?,
            val bodyLines: MutableList<String> = mutableListOf()
        )

        val entries = ArrayList<MutableEntry>()
        var current: MutableEntry? = null
        var pendingImageUrl: String? = null

        for (rawBlock in blocks) {
            val trimmed = rawBlock.trim()
            if (trimmed.startsWith("<hr", ignoreCase = true)) {
                current?.let { entries.add(it); current = null }
                pendingImageUrl = null
                continue
            }

            val blockImage = extractBestImageUrl(trimmed)
            val headingMatch = headingInnerRegex.find(trimmed)
            val strongMatch = if (headingMatch == null) strongStartRegex.find(trimmed) else null

            val candidateHeading = when {
                headingMatch != null -> cleanHtmlText(headingMatch.groupValues[1])
                strongMatch != null -> cleanHtmlText(strongMatch.groupValues[1])
                else -> null
            }?.takeIf { it.isNotBlank() }

            if (candidateHeading != null && isLikelyComicTitle(candidateHeading, trimmed, publisherName)) {
                current?.let { entries.add(it) }
                val chosenImg = blockImage ?: pendingImageUrl
                pendingImageUrl = null
                val entry = MutableEntry(
                    title = candidateHeading,
                    imageUrl = chosenImg
                )
                // If this was a <p><strong>TITLE</strong><br>Written by...</p>, capture the rest of the <p>
                if (headingMatch == null) {
                    val fullP = trimmed.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                    val lines = cleanMultilineText(fullP).lines().filter { it.isNotBlank() }
                    lines.drop(1).forEach { entry.bodyLines.add(it) }
                }
                current = entry
                continue
            }

            if (blockImage != null) {
                val active = current
                if (active != null && active.imageUrl == null && active.bodyLines.size <= 1) {
                    active.imageUrl = blockImage
                } else {
                    pendingImageUrl = blockImage
                }
            }

            val plain = cleanMultilineText(
                trimmed.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            )
            if (plain.isNotBlank()) {
                val active = current
                if (active != null) {
                    plain.lines().map { it.trim() }.filter { it.isNotBlank() }.forEach { line ->
                        if (!line.equals(active.title, ignoreCase = true) &&
                            !line.startsWith("Share this", ignoreCase = true) &&
                            !line.startsWith("Related", ignoreCase = true)
                        ) {
                            active.bodyLines.add(line)
                        }
                    }
                }
            }
        }
        current?.let { entries.add(it) }

        val validEntries = entries.filter { e ->
            e.bodyLines.isNotEmpty() || issueNumberRegex.containsMatchIn(e.title)
        }

        return validEntries.mapIndexed { idx, entry ->
            buildUpcomingRelease(
                postId = postId,
                index = idx,
                rawTitle = entry.title,
                lines = entry.bodyLines,
                coverUrl = entry.imageUrl ?: heroImageUrl,
                postTitle = postTitle,
                articleUrl = articleUrl,
                publisherName = publisherName,
                publisherFilter = publisherFilter,
                targetMonth = targetMonth,
                defaultYear = defaultYear
            )
        }
    }

    private fun buildUpcomingRelease(
        postId: Int,
        index: Int,
        rawTitle: String,
        lines: List<String>,
        coverUrl: String?,
        postTitle: String,
        articleUrl: String,
        publisherName: String,
        publisherFilter: AiptPublisherFilter,
        targetMonth: MonthParseResult?,
        defaultYear: Int
    ): UpcomingComicRelease {
        var writers: String? = null
        var artists: String? = null
        var coverArtists: String? = null
        var price: String? = null
        var parsedDate: ExactDateParseResult? = null
        val synopsisParts = mutableListOf<String>()

        for (line in lines) {
            val lower = line.lowercase(Locale.US)
            if (price == null) {
                priceRegex.find(line)?.let { price = it.groupValues[1].trim() }
            }
            if (parsedDate == null) {
                parsedDate = parseExactDateFromText(line, defaultYear)
            }
            when {
                lower.startsWith("written by") || lower.startsWith("writer:") || lower.startsWith("story by") || lower.startsWith("(w)") -> {
                    writers = cleanCreatorField(line)
                }
                lower.startsWith("art by") || lower.startsWith("artist:") || lower.startsWith("illustrated by") || lower.startsWith("(a)") -> {
                    artists = cleanCreatorField(line)
                }
                lower.startsWith("cover by") || lower.startsWith("cover:") || lower.startsWith("variant cover") || lower.startsWith("(ca)") -> {
                    coverArtists = cleanCreatorField(line)
                }
                lower.startsWith("in shops") || lower.startsWith("on sale") || lower.startsWith("on-sale") ||
                    lower.startsWith("release date") || lower.startsWith("srp") || lower.startsWith("retail") ||
                    (line.contains("$") && line.length < 75 && (lower.contains("page") || lower.contains("sale") || lower.contains("us"))) -> {
                    // Metadata line already parsed for price/date
                }
                else -> {
                    if (line.length > 20 || synopsisParts.isNotEmpty()) {
                        synopsisParts.add(line)
                    }
                }
            }
        }

        // Also check the combined text if date wasn't on a standalone metadata line
        if (parsedDate == null) {
            parsedDate = parseExactDateFromText(lines.joinToString(" "), defaultYear)
        }

        val finalDateLabel = parsedDate?.displayLabel ?: targetMonth?.shortLabel ?: "Upcoming"
        val finalMonthKey = parsedDate?.monthKey ?: targetMonth?.monthKey
        val finalSortMillis = parsedDate?.sortMillis ?: targetMonth?.sortMillis ?: Long.MAX_VALUE

        val issueNum = issueNumberRegex.find(rawTitle)?.groupValues?.getOrNull(1)
        val seriesGuess = rawTitle
            .replace(Regex("""\s*#\S+.*$"""), "")
            .replace(Regex("""\s*\([^)]*\)\s*$"""), "")
            .replace(Regex("""\s+VOL\.?\s*\d+.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+(?:TP|HC|GN|OGN)$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { rawTitle }

        return UpcomingComicRelease(
            id = "aipt_${postId}_$index",
            title = rawTitle,
            seriesNameGuess = seriesGuess,
            issueNumberGuess = issueNum,
            publisherName = publisherName,
            publisherFilter = publisherFilter,
            releaseDateLabel = finalDateLabel,
            releaseMonthKey = finalMonthKey,
            releaseSortMillis = finalSortMillis,
            price = price,
            writers = writers,
            artists = artists,
            coverArtists = coverArtists,
            synopsis = synopsisParts.joinToString("\n\n").trim().takeIf { it.isNotBlank() },
            coverImageUrl = coverUrl,
            sourceArticleTitle = postTitle,
            sourceArticleUrl = articleUrl
        )
    }

    private fun isLikelyComicTitle(heading: String, rawBlock: String, publisherName: String): Boolean {
        val lower = heading.lowercase(Locale.US).trim()
        if (heading.length < 3 || heading.length > 130) return false
        if (nonComicHeadings.any { lower.contains(it) }) return false
        if (lower.startsWith("written by") || lower.startsWith("art by") || lower.startsWith("cover by") ||
            lower.startsWith("in shops") || lower.startsWith("on sale") || lower.startsWith("variant cover")
        ) {
            return false
        }
        val pubFirst = publisherName.substringBefore(" ").lowercase(Locale.US)
        if (lower == "$pubFirst comics" || lower == "new series" || lower == "ongoing series" ||
            lower == "collected editions" || lower == "trade paperbacks" || lower == "graphic novels"
        ) {
            return false
        }

        if (rawBlock.trimStart().startsWith("<h", ignoreCase = true)) {
            return true
        }
        // For <p><strong>...</strong>, accept if it looks like a comic title (has #issue, Vol, TP/HC, all-caps, or metadata lines follow inside the <p>)
        val hasBreakMeta = rawBlock.contains("<br", ignoreCase = true) &&
            (rawBlock.contains("Written by", ignoreCase = true) ||
                rawBlock.contains("Art by", ignoreCase = true) ||
                rawBlock.contains("On sale", ignoreCase = true) ||
                rawBlock.contains("In shops", ignoreCase = true) ||
                rawBlock.contains("$"))
        val upperLetters = heading.count { it.isUpperCase() }
        val letters = heading.count { it.isLetter() }.coerceAtLeast(1)
        val mostlyUppercase = upperLetters.toFloat() / letters.toFloat() >= 0.65f
        return hasBreakMeta || issueNumberRegex.containsMatchIn(heading) ||
            mostlyUppercase ||
            Regex("""\b(?:vol\.?|volume|tpb?|hc|annual|special|one-shot)\b""", RegexOption.IGNORE_CASE)
                .containsMatchIn(heading)
    }

    private fun parseExactDateFromText(text: String, defaultYear: Int): ExactDateParseResult? {
        val m = fullTextDateRegex.find(text)
        if (m != null) {
            val monthNum = monthNameToNumber(m.groupValues[1])
            val dayNum = m.groupValues[2].toIntOrNull()
            val yearNum = m.groupValues[3].toIntOrNull() ?: defaultYear
            if (monthNum != null && dayNum != null && dayNum in 1..31) {
                val cal = Calendar.getInstance().apply {
                    clear()
                    set(yearNum, monthNum - 1, dayNum, 12, 0, 0)
                }
                val date = cal.time
                val label = SimpleDateFormat("MMM d, yyyy", Locale.US).format(date)
                val key = SimpleDateFormat("yyyy-MM", Locale.US).format(date)
                return ExactDateParseResult(label, key, cal.timeInMillis)
            }
        }
        val s = slashDateRegex.find(text)
        if (s != null) {
            val monthNum = s.groupValues[1].toIntOrNull()
            val dayNum = s.groupValues[2].toIntOrNull()
            val rawYear = s.groupValues[3].toIntOrNull()
            val yearNum = if (rawYear != null && rawYear < 100) 2000 + rawYear else rawYear
            if (monthNum != null && monthNum in 1..12 && dayNum != null && dayNum in 1..31 && yearNum != null) {
                val cal = Calendar.getInstance().apply {
                    clear()
                    set(yearNum, monthNum - 1, dayNum, 12, 0, 0)
                }
                val date = cal.time
                val label = SimpleDateFormat("MMM d, yyyy", Locale.US).format(date)
                val key = SimpleDateFormat("yyyy-MM", Locale.US).format(date)
                return ExactDateParseResult(label, key, cal.timeInMillis)
            }
        }
        val my = monthYearRegex.find(text)
        if (my != null) {
            val monthNum = monthNameToNumber(my.groupValues[1])
            val yearNum = my.groupValues[2].toIntOrNull()
            if (monthNum != null && yearNum != null) {
                val res = buildMonthResult(yearNum, monthNum)
                return ExactDateParseResult(res.shortLabel, res.monthKey, res.sortMillis)
            }
        }
        return null
    }

    private fun buildMonthResult(year: Int, monthOneBased: Int): MonthParseResult {
        val cal = Calendar.getInstance().apply {
            clear()
            set(year, monthOneBased - 1, 1, 12, 0, 0)
        }
        val date = cal.time
        return MonthParseResult(
            monthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(date),
            shortLabel = SimpleDateFormat("MMM yyyy", Locale.US).format(date),
            sortMillis = cal.timeInMillis
        )
    }

    private fun monthNameToNumber(raw: String): Int? {
        return when (raw.lowercase(Locale.US).trimEnd('.')) {
            "jan", "january" -> 1
            "feb", "february" -> 2
            "mar", "march" -> 3
            "apr", "april" -> 4
            "may" -> 5
            "jun", "june" -> 6
            "jul", "july" -> 7
            "aug", "august" -> 8
            "sep", "sept", "september" -> 9
            "oct", "october" -> 10
            "nov", "november" -> 11
            "dec", "december" -> 12
            else -> null
        }
    }

    private fun cleanCreatorField(line: String): String? {
        return line
            .replace(Regex("""^(?:written by|writer:|story by|art by|artist:|illustrated by|cover by|cover:|variant cover(?:s)?(?: by)?:?|\(w\)|\(a\)|\(ca\))\s*:?\s*""", RegexOption.IGNORE_CASE), "")
            .trim()
            .takeIf { it.isNotBlank() }
    }

    private fun extractBestImageUrl(html: String): String? {
        val raw = imgUrlRegex.find(html)?.groupValues?.getOrNull(1)
            ?: srcsetUrlRegex.find(html)?.groupValues?.getOrNull(1)
            ?: return null
        val lower = raw.lowercase(Locale.US)
        if (lower.contains("avatar") || lower.contains("gravatar") || lower.contains("logo") ||
            lower.contains("1x1") || lower.contains("pixel") || lower.contains("emoji")
        ) {
            return null
        }
        return raw.replace("http://", "https://")
    }

    fun cleanHtmlText(raw: String): String {
        val stripped = tagStripRegex.replace(raw, " ")
        val decoded = runCatching {
            HtmlCompat.fromHtml(stripped, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
        }.getOrDefault(stripped)
        return wsRegex.replace(decoded, " ").trim()
    }

    private fun cleanMultilineText(raw: String): String {
        val lines = raw.split('\n').map { cleanHtmlText(it) }.filter { it.isNotBlank() }
        return lines.joinToString("\n")
    }
}
