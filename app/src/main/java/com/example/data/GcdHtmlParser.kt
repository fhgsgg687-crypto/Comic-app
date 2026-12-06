package com.example.data

import androidx.core.text.HtmlCompat

/**
 * Parses public Grand Comics Database (www.comics.org) HTML pages for series and issues
 * without requiring an API key or login.
 */
object GcdHtmlParser {

    private val titleTagRegex = Regex(
        """<title[^>]*>(.*?)</title>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val ogImageRegex = Regex(
        """<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val ogImageAltRegex = Regex(
        """<meta[^>]+content=["']([^"']+)["'][^>]+property=["']og:image["']""",
        RegexOption.IGNORE_CASE
    )
    private val coverImgRegex = Regex(
        """<img[^>]+src=["'](https://files\d*\.comics\.org/[^"']+\.(?:jpg|jpeg|png|webp)[^"']*)["']""",
        RegexOption.IGNORE_CASE
    )
    private val seriesLinkRegex = Regex(
        """<a[^>]+href=["']/series/(\d+)/["'][^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val publisherLinkRegex = Regex(
        """<a[^>]+href=["']/publisher/\d+/["'][^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val issueLinkRegex = Regex(
        """href=["']/issue/(\d+)/["']""",
        RegexOption.IGNORE_CASE
    )
    private val spanIssueNumberRegex = Regex(
        """class=["'][^"']*issue_number[^"']*["'][^>]*>(.*?)</""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val issueDateClassRegex = Regex(
        """(?:id|class)=["'][^"']*(?:issue_date|publication_date|key_date)[^"']*["'][^>]*>(.*?)</(?:span|div|dd|h\d|p)>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val dtDdRegex = Regex(
        """<dt[^>]*>(.*?)</dt>\s*<dd[^>]*>(.*?)</dd>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val thTdRegex = Regex(
        """<th[^>]*>(.*?)</th>\s*<td[^>]*>(.*?)</td>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val labelSpanRegex = Regex(
        """<(?:span|strong|b)[^>]*>\s*([^<:]{2,32})\s*:?\s*</(?:span|strong|b)>\s*([^<\n]{1,120})""",
        RegexOption.IGNORE_CASE
    )
    private val h1OrH2DateRegex = Regex(
        """\b((?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?|Spring|Summer|Fall|Autumn|Winter)\s+\d{0,2},?\s*(?:18|19|20)\d{2}|\[?(?:18|19|20)\d{2}\]?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val yearSpanRegex = Regex("""\b((?:18|19|20)\d{2})\s*[-–]\s*((?:18|19|20)\d{2}|present)\b""", RegexOption.IGNORE_CASE)
    private val tagStripRegex = Regex("""<[^>]+>""")
    private val whitespaceRegex = Regex("""\s+""")

    fun isCloudflareOrBlocked(html: String): Boolean {
        val lower = html.lowercase()
        return (lower.contains("just a moment...") && lower.contains("cloudflare")) ||
            lower.contains("cf-browser-verification") ||
            lower.contains("enable javascript and cookies to continue")
    }

    fun extractIssueIdsFromSeriesPage(html: String): List<Int> {
        return issueLinkRegex.findAll(html)
            .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
            .distinct()
            .toList()
    }

    fun parseIssuePage(
        html: String,
        issueId: Int,
        fallbackSeriesId: Int,
        activeIssueCount: Int,
        attemptsUsed: Int,
        pullId: Long
    ): ComicIssueResult? {
        val rawTitle = titleTagRegex.find(html)?.groupValues?.getOrNull(1)?.let(::cleanText) ?: return null
        if (rawTitle.isBlank() ||
            rawTitle.contains("Page Not Found", ignoreCase = true) ||
            rawTitle.contains("404", ignoreCase = true)
        ) {
            return null
        }

        // Parse "GCD :: Issue :: Series Name #42" (optional variant or date in brackets)
        val afterPrefix = rawTitle
            .substringAfter("GCD :: Issue ::", missingDelimiterValue = rawTitle)
            .trim()
        if (afterPrefix.isBlank()) return null

        val seriesMatch = seriesLinkRegex.find(html)
        val parsedSeriesId = seriesMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: fallbackSeriesId
        val seriesLinkName = seriesMatch?.groupValues?.getOrNull(2)?.let(::cleanText)?.takeIf { it.isNotBlank() }

        val (titleSeriesName, titleIssueNumber) = splitSeriesAndNumber(afterPrefix)
        val spanNumber = spanIssueNumberRegex.find(html)
            ?.groupValues?.getOrNull(1)
            ?.let(::cleanText)
            ?.removePrefix("#")
            ?.trim()
            ?.takeIf { it.isNotBlank() }

        val seriesName = (seriesLinkName ?: titleSeriesName).ifBlank { afterPrefix }
        val issueNumber = (spanNumber ?: titleIssueNumber).ifBlank { "1" }

        val fields = extractKeyValues(html)

        val publicationDate = firstField(
            fields,
            listOf("publication date", "cover date", "on-sale date", "on sale date", "key date", "release date", "date")
        )
            ?: issueDateClassRegex.find(html)?.groupValues?.getOrNull(1)?.let(::cleanText)?.takeIf { it.isNotBlank() }
            ?: extractHeaderDateFallback(html)
            ?: "?"

        val publisher = publisherLinkRegex.find(html)
            ?.groupValues?.getOrNull(1)
            ?.let(::cleanText)
            ?.takeIf { it.isNotBlank() }
            ?: firstField(fields, listOf("publisher", "imprint", "brand"))
            ?: "?"

        val price = firstField(fields, listOf("price", "cover price"))
        val pageCount = firstField(fields, listOf("pages", "page count"))
            ?.replace(Regex("""[^\d.?]"""), "")
            ?.takeIf { it.isNotBlank() }
        val format = firstField(fields, listOf("format", "publishing format", "binding"))
        val barcode = firstField(fields, listOf("barcode", "upc"))
        val isbn = firstField(fields, listOf("isbn", "valid isbn"))
        val variantName = firstField(fields, listOf("variant", "variant name"))
        val issueTitle = firstField(fields, listOf("title", "issue title"))
            ?.takeUnless { it.equals(seriesName, ignoreCase = true) }
        val country = firstField(fields, listOf("country"))
        val language = firstField(fields, listOf("language"))
        val notes = firstField(fields, listOf("notes", "indicia / colophon", "tracking"))

        val coverUrl = ogImageRegex.find(html)?.groupValues?.getOrNull(1)
            ?: ogImageAltRegex.find(html)?.groupValues?.getOrNull(1)
            ?: coverImgRegex.find(html)?.groupValues?.getOrNull(1)
        val safeCoverUrl = coverUrl?.trim()?.takeIf {
            it.startsWith("https://", ignoreCase = true) &&
                !it.contains("favicon", ignoreCase = true) &&
                !it.contains("logo", ignoreCase = true)
        }

        val spanMatch = yearSpanRegex.find(html.take(6000))
        val yearBegan = spanMatch?.groupValues?.getOrNull(1)
        val yearEnded = spanMatch?.groupValues?.getOrNull(2)?.takeUnless { it.equals("present", ignoreCase = true) }

        return ComicIssueResult(
            pullId = pullId,
            pulledAtMillis = System.currentTimeMillis(),
            attemptsUsed = attemptsUsed,
            seriesId = parsedSeriesId,
            issueId = issueId.toString(),
            seriesName = seriesName,
            issueNumber = issueNumber,
            publicationDate = publicationDate,
            publisher = publisher,
            yearBegan = yearBegan,
            yearEnded = yearEnded,
            activeIssueCount = activeIssueCount,
            issueTitle = issueTitle,
            variantName = variantName,
            price = price,
            pageCount = pageCount,
            format = format,
            country = country,
            language = language,
            barcode = barcode,
            isbn = isbn,
            notes = notes,
            coverUrl = safeCoverUrl,
            issueWebUrl = "${GcdApiFactory.SITE_BASE_URL}/issue/$issueId/",
            seriesWebUrl = if (parsedSeriesId > 0) {
                "${GcdApiFactory.SITE_BASE_URL}/series/$parsedSeriesId/"
            } else {
                "${GcdApiFactory.SITE_BASE_URL}/issue/$issueId/"
            },
            stories = emptyList()
        )
    }

    private fun splitSeriesAndNumber(text: String): Pair<String, String> {
        val hashIndex = text.lastIndexOf('#')
        if (hashIndex in 1 until text.lastIndex) {
            val series = text.substring(0, hashIndex).trim().trimEnd(',', '-', ':')
            val numberPart = text.substring(hashIndex + 1).trim()
                .substringBefore(" [")
                .substringBefore(" ::")
                .trim()
            if (series.isNotBlank() && numberPart.isNotBlank()) {
                return series to numberPart
            }
        }
        return text to "?"
    }

    private fun extractKeyValues(html: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (match in dtDdRegex.findAll(html)) {
            val k = cleanText(match.groupValues[1]).trimEnd(':').lowercase()
            val v = cleanText(match.groupValues[2])
            if (k.isNotBlank() && v.isNotBlank() && !map.containsKey(k)) {
                map[k] = v
            }
        }
        for (match in thTdRegex.findAll(html)) {
            val k = cleanText(match.groupValues[1]).trimEnd(':').lowercase()
            val v = cleanText(match.groupValues[2])
            if (k.isNotBlank() && v.isNotBlank() && !map.containsKey(k)) {
                map[k] = v
            }
        }
        if (map.isEmpty()) {
            for (match in labelSpanRegex.findAll(html.take(25_000))) {
                val k = cleanText(match.groupValues[1]).trimEnd(':').lowercase()
                val v = cleanText(match.groupValues[2])
                if (k.isNotBlank() && v.isNotBlank() && !map.containsKey(k)) {
                    map[k] = v
                }
            }
        }
        return map
    }

    private fun firstField(map: Map<String, String>, keys: List<String>): String? {
        for (key in keys) {
            map[key]?.takeIf { it.isNotBlank() && it != "?" && !it.equals("none", ignoreCase = true) }
                ?.let { return it }
        }
        return null
    }

    private fun extractHeaderDateFallback(html: String): String? {
        val bodyStart = html.indexOf("<body", ignoreCase = true).takeIf { it >= 0 } ?: 0
        val headerSlice = cleanText(html.substring(bodyStart, minOf(html.length, bodyStart + 4500)))
        return h1OrH2DateRegex.find(headerSlice)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun cleanText(raw: String): String {
        val stripped = tagStripRegex.replace(raw, " ")
        val decoded = runCatching {
            HtmlCompat.fromHtml(stripped, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
        }.getOrDefault(stripped)
        return whitespaceRegex.replace(decoded, " ").trim()
    }
}
