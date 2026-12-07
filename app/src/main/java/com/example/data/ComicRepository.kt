package com.example.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlin.random.Random

class ComicRepository(
    private val apiService: GcdApiService = GcdApiFactory.createService()
) {
    private val publisherCache = ConcurrentHashMap<String, String>()
    private val seriesIssueIdsCache = ConcurrentHashMap<Int, List<Int>>()
    private val pullIdGenerator = AtomicLong(System.currentTimeMillis())

    // Remembers if comics.org/api/ requires auth so subsequent attempts go straight to public pages
    private val usePublicPagesOnly = AtomicBoolean(false)

    fun getCachedSeriesPosition(seriesId: Int, issueId: String?): Pair<Int, Int>? {
        if (seriesId <= 0) return null
        val targetId = issueId?.toIntOrNull() ?: return null
        val list = seriesIssueIdsCache[seriesId] ?: return null
        val idx = list.indexOf(targetId)
        if (idx < 0) return null
        return (idx + 1) to list.size
    }

    suspend fun loadIssueInSameSeries(
        currentIssue: ComicIssueResult,
        step: SeriesStep,
        resolvePublisherNames: Boolean
    ): SameSeriesOutcome = withContext(Dispatchers.IO) {
        val seriesId = currentIssue.seriesId
        if (seriesId <= 0) {
            return@withContext SameSeriesOutcome.Error("Series ID unavailable for this issue.")
        }

        val issueIds = getOrFetchSeriesIssueIds(seriesId)
            ?: return@withContext SameSeriesOutcome.Error("Could not load issue list for this series.")

        if (issueIds.isEmpty()) {
            return@withContext SameSeriesOutcome.Error("No active issues found in this series.")
        }

        val currentId = currentIssue.issueId?.toIntOrNull()
        val currentIdx = if (currentId != null) issueIds.indexOf(currentId) else -1

        val nextIdx = when (step) {
            SeriesStep.PREVIOUS -> {
                if (issueIds.size <= 1) {
                    return@withContext SameSeriesOutcome.Boundary("Only 1 issue listed in this series.")
                }
                if (currentIdx == 0) {
                    return@withContext SameSeriesOutcome.Boundary("You're at the first issue in this series.")
                }
                if (currentIdx > 0) currentIdx - 1 else 0
            }
            SeriesStep.NEXT -> {
                if (issueIds.size <= 1) {
                    return@withContext SameSeriesOutcome.Boundary("Only 1 issue listed in this series.")
                }
                if (currentIdx == issueIds.lastIndex) {
                    return@withContext SameSeriesOutcome.Boundary("You're at the latest issue in this series.")
                }
                if (currentIdx >= 0) currentIdx + 1 else issueIds.lastIndex
            }
            SeriesStep.RANDOM -> {
                if (issueIds.size <= 1) {
                    return@withContext SameSeriesOutcome.Boundary("Only 1 issue listed in this series.")
                }
                val candidates = issueIds.indices.filter { it != currentIdx }
                candidates.random()
            }
        }

        val targetIssueId = issueIds[nextIdx]
        val fetched = fetchSingleIssueById(
            issueId = targetIssueId,
            fallbackSeriesId = seriesId,
            activeIssueCount = issueIds.size,
            resolvePublisherNames = resolvePublisherNames
        ) ?: return@withContext SameSeriesOutcome.Error("Could not load issue #$targetIssueId from comics.org.")

        SameSeriesOutcome.Success(
            issue = fetched,
            indexInSeries = nextIdx + 1,
            totalInSeries = issueIds.size
        )
    }

    private suspend fun getOrFetchSeriesIssueIds(seriesId: Int): List<Int>? {
        seriesIssueIdsCache[seriesId]?.let { if (it.isNotEmpty()) return it }

        if (!usePublicPagesOnly.get()) {
            when (val res = fetchJsonObject("${GcdApiFactory.BASE_URL}series/$seriesId/")) {
                is FetchJsonResult.Ok -> {
                    val ids = extractIssueIdsFromJsonArray(res.json.optJSONArray("active_issues"))
                    if (ids.isNotEmpty()) {
                        seriesIssueIdsCache[seriesId] = ids
                        return ids
                    }
                }
                is FetchJsonResult.AuthRequired -> usePublicPagesOnly.set(true)
                else -> {}
            }
        }

        return when (val html = fetchHtml("${GcdApiFactory.SITE_BASE_URL}/series/$seriesId/")) {
            is FetchHtmlResult.Ok -> {
                val ids = GcdHtmlParser.extractIssueIdsFromSeriesPage(html.html)
                if (ids.isNotEmpty()) {
                    seriesIssueIdsCache[seriesId] = ids
                }
                ids
            }
            else -> null
        }
    }

    private suspend fun fetchSingleIssueById(
        issueId: Int,
        fallbackSeriesId: Int,
        activeIssueCount: Int,
        resolvePublisherNames: Boolean
    ): ComicIssueResult? {
        if (!usePublicPagesOnly.get()) {
            val apiUrl = "${GcdApiFactory.BASE_URL}issue/$issueId/"
            when (val apiRes = fetchJsonObject(apiUrl)) {
                is FetchJsonResult.Ok -> {
                    val issueJson = apiRes.json
                    val seriesId = extractSeriesId(issueJson).takeIf { it > 0 } ?: fallbackSeriesId
                    val seriesJson = if (seriesId > 0) {
                        (fetchJsonObject("${GcdApiFactory.BASE_URL}series/$seriesId/") as? FetchJsonResult.Ok)?.json
                    } else null
                    val rawPub = seriesJson?.let(::extractPublisherRaw) ?: extractPublisherRaw(issueJson)
                    val publisherName = if (resolvePublisherNames) {
                        resolvePublisherDisplay(rawPub)
                    } else {
                        rawPub.ifBlank { "?" }
                    }
                    return mapJsonToComicIssue(
                        seriesId = seriesId,
                        seriesJson = seriesJson,
                        issueJson = issueJson,
                        issueUrl = apiUrl,
                        activeIssueCount = activeIssueCount,
                        publisherName = publisherName,
                        attemptsUsed = 1
                    )
                }
                is FetchJsonResult.AuthRequired -> usePublicPagesOnly.set(true)
                else -> {}
            }
        }

        return when (val htmlRes = fetchHtml("${GcdApiFactory.SITE_BASE_URL}/issue/$issueId/")) {
            is FetchHtmlResult.Ok -> GcdHtmlParser.parseIssuePage(
                html = htmlRes.html,
                issueId = issueId,
                fallbackSeriesId = fallbackSeriesId,
                activeIssueCount = activeIssueCount,
                attemptsUsed = 1,
                pullId = pullIdGenerator.incrementAndGet()
            )
            else -> null
        }
    }

    private fun extractIssueIdsFromJsonArray(array: JSONArray?): List<Int> {
        if (array == null || array.length() == 0) return emptyList()
        val ids = ArrayList<Int>(array.length())
        for (i in 0 until array.length()) {
            val item = array.opt(i) ?: continue
            val parsedId = when (item) {
                is Number -> item.toInt()
                is JSONObject -> firstNullable(item, listOf("id"))?.toIntOrNull()
                    ?: firstNullable(item, listOf("api_url", "url"))?.let { u ->
                        Regex("""/issue/(\d+)""").find(u)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    }
                else -> {
                    val text = item.toString().trim()
                    text.toIntOrNull()
                        ?: Regex("""/issue/(\d+)""").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
                }
            }
            if (parsedId != null && parsedId > 0) ids.add(parsedId)
        }
        return ids.distinct()
    }

    suspend fun rollRandomIssue(
        settings: SpinSettings,
        onProgress: (SpinProgress) -> Unit
    ): RollOutcome = withContext(Dispatchers.IO) {
        val maxAttempts = settings.maxAttempts.coerceIn(
            SpinSettings.MIN_MAX_ATTEMPTS,
            SpinSettings.MAX_MAX_ATTEMPTS
        )

        when (settings.rollMode) {
            RollMode.ALL_ISSUES -> rollFromAllIssues(settings, maxAttempts, onProgress)
            RollMode.RANDOM_SERIES -> rollFromRandomSeries(settings, maxAttempts, onProgress)
        }
    }

    private suspend fun rollFromAllIssues(
        settings: SpinSettings,
        maxAttempts: Int,
        onProgress: (SpinProgress) -> Unit
    ): RollOutcome {
        val maxIssueId = settings.maxIssueId.coerceIn(
            SpinSettings.MIN_MAX_ISSUE_ID,
            SpinSettings.MAX_MAX_ISSUE_ID
        )
        var skipped = 0

        for (attempt in 1..maxAttempts) {
            coroutineContext.ensureActive()
            val issueId = Random.nextInt(1, maxIssueId + 1)

            onProgress(
                SpinProgress(
                    attempt = attempt,
                    maxAttempts = maxAttempts,
                    currentTargetId = issueId,
                    isIssueLookup = true,
                    skippedCount = skipped,
                    stage = "Checking GCD issue #$issueId…"
                )
            )

            // 1) Try official JSON API if not already known to require auth
            if (!usePublicPagesOnly.get()) {
                val apiUrl = "${GcdApiFactory.BASE_URL}issue/$issueId/"
                when (val apiRes = fetchJsonObject(apiUrl)) {
                    is FetchJsonResult.Ok -> {
                        val issueJson = apiRes.json
                        val seriesId = extractSeriesId(issueJson)
                        val seriesJson = if (seriesId > 0) {
                            (fetchJsonObject("${GcdApiFactory.BASE_URL}series/$seriesId/") as? FetchJsonResult.Ok)?.json
                        } else null

                        val rawPub = seriesJson?.let(::extractPublisherRaw)
                            ?: extractPublisherRaw(issueJson)
                        val publisherName = if (settings.resolvePublisherNames) {
                            resolvePublisherDisplay(rawPub)
                        } else {
                            rawPub.ifBlank { "?" }
                        }

                        val comic = mapJsonToComicIssue(
                            seriesId = seriesId,
                            seriesJson = seriesJson,
                            issueJson = issueJson,
                            issueUrl = apiUrl,
                            activeIssueCount = seriesJson?.optJSONArray("active_issues")?.length() ?: 0,
                            publisherName = publisherName,
                            attemptsUsed = attempt
                        )
                        return RollOutcome.Success(comic)
                    }
                    is FetchJsonResult.NotFound -> {
                        skipped++
                        continue
                    }
                    is FetchJsonResult.AuthRequired -> {
                        usePublicPagesOnly.set(true)
                        // Fall through immediately to public GCD issue page below
                    }
                    is FetchJsonResult.RateLimited -> {
                        return RollOutcome.RateLimited(apiRes.message)
                    }
                    is FetchJsonResult.Error -> {
                        // Fall through to public page check before failing
                    }
                }
            }

            // 2) Public GCD issue page (no API key or login needed)
            val webUrl = "${GcdApiFactory.SITE_BASE_URL}/issue/$issueId/"
            when (val htmlRes = fetchHtml(webUrl)) {
                is FetchHtmlResult.Ok -> {
                    val parsed = GcdHtmlParser.parseIssuePage(
                        html = htmlRes.html,
                        issueId = issueId,
                        fallbackSeriesId = 0,
                        activeIssueCount = 0,
                        attemptsUsed = attempt,
                        pullId = pullIdGenerator.incrementAndGet()
                    )
                    if (parsed != null) {
                        return RollOutcome.Success(parsed)
                    }
                    skipped++
                }
                is FetchHtmlResult.NotFound -> {
                    skipped++
                }
                is FetchHtmlResult.RateLimited -> {
                    return RollOutcome.RateLimited(htmlRes.message)
                }
                is FetchHtmlResult.Error -> {
                    return RollOutcome.NetworkError(htmlRes.message)
                }
            }
        }

        return RollOutcome.NotFound(attemptsTried = maxAttempts)
    }

    private suspend fun rollFromRandomSeries(
        settings: SpinSettings,
        maxAttempts: Int,
        onProgress: (SpinProgress) -> Unit
    ): RollOutcome {
        val maxSeriesId = settings.maxSeriesId.coerceIn(
            SpinSettings.MIN_MAX_SERIES_ID,
            SpinSettings.MAX_MAX_SERIES_ID
        )
        var skipped = 0

        for (attempt in 1..maxAttempts) {
            coroutineContext.ensureActive()
            val seriesId = Random.nextInt(1, maxSeriesId + 1)

            onProgress(
                SpinProgress(
                    attempt = attempt,
                    maxAttempts = maxAttempts,
                    currentTargetId = seriesId,
                    isIssueLookup = false,
                    skippedCount = skipped,
                    stage = "Checking GCD series #$seriesId…"
                )
            )

            // 1) Try official JSON API if available without auth
            if (!usePublicPagesOnly.get()) {
                val seriesUrl = "${GcdApiFactory.BASE_URL}series/$seriesId/"
                when (val seriesRes = fetchJsonObject(seriesUrl)) {
                    is FetchJsonResult.Ok -> {
                        val seriesJson = seriesRes.json
                        val activeIssues = seriesJson.optJSONArray("active_issues")
                        if (activeIssues == null || activeIssues.length() == 0) {
                            skipped++
                            continue
                        }
                        val cachedIds = extractIssueIdsFromJsonArray(activeIssues)
                        if (cachedIds.isNotEmpty()) {
                            seriesIssueIdsCache[seriesId] = cachedIds
                        }
                        val pickedIndex = Random.nextInt(activeIssues.length())
                        val issueUrl = resolveIssueUrl(activeIssues.opt(pickedIndex))
                        if (issueUrl == null || !GcdApiFactory.isSafeGcdUrl(issueUrl)) {
                            skipped++
                            continue
                        }

                        onProgress(
                            SpinProgress(
                                attempt = attempt,
                                maxAttempts = maxAttempts,
                                currentTargetId = seriesId,
                                isIssueLookup = false,
                                skippedCount = skipped,
                                stage = "Found series · loading issue…"
                            )
                        )

                        when (val issueRes = fetchJsonObject(issueUrl)) {
                            is FetchJsonResult.Ok -> {
                                val rawPublisher = extractPublisherRaw(seriesJson)
                                val publisherName = if (settings.resolvePublisherNames) {
                                    resolvePublisherDisplay(rawPublisher)
                                } else {
                                    rawPublisher.ifBlank { "?" }
                                }
                                val comic = mapJsonToComicIssue(
                                    seriesId = seriesId,
                                    seriesJson = seriesJson,
                                    issueJson = issueRes.json,
                                    issueUrl = issueUrl,
                                    activeIssueCount = activeIssues.length(),
                                    publisherName = publisherName,
                                    attemptsUsed = attempt
                                )
                                return RollOutcome.Success(comic)
                            }
                            is FetchJsonResult.NotFound -> {
                                skipped++
                                continue
                            }
                            is FetchJsonResult.AuthRequired -> {
                                usePublicPagesOnly.set(true)
                            }
                            is FetchJsonResult.RateLimited -> {
                                return RollOutcome.RateLimited(issueRes.message)
                            }
                            is FetchJsonResult.Error -> {
                                return RollOutcome.NetworkError(issueRes.message)
                            }
                        }
                    }
                    is FetchJsonResult.NotFound -> {
                        skipped++
                        continue
                    }
                    is FetchJsonResult.AuthRequired -> {
                        usePublicPagesOnly.set(true)
                    }
                    is FetchJsonResult.RateLimited -> {
                        return RollOutcome.RateLimited(seriesRes.message)
                    }
                    is FetchJsonResult.Error -> {
                        // Fall through to public series page
                    }
                }
            }

            // 2) Public GCD series page -> pick a random issue -> fetch public issue page
            val seriesWebUrl = "${GcdApiFactory.SITE_BASE_URL}/series/$seriesId/"
            when (val seriesHtml = fetchHtml(seriesWebUrl)) {
                is FetchHtmlResult.Ok -> {
                    val issueIds = GcdHtmlParser.extractIssueIdsFromSeriesPage(seriesHtml.html)
                    if (issueIds.isEmpty()) {
                        skipped++
                        continue
                    }
                    seriesIssueIdsCache[seriesId] = issueIds
                    val pickedIssueId = issueIds.random()

                    onProgress(
                        SpinProgress(
                            attempt = attempt,
                            maxAttempts = maxAttempts,
                            currentTargetId = pickedIssueId,
                            isIssueLookup = true,
                            skippedCount = skipped,
                            stage = "Found series #$seriesId · opening issue…"
                        )
                    )

                    val issueWebUrl = "${GcdApiFactory.SITE_BASE_URL}/issue/$pickedIssueId/"
                    when (val issueHtml = fetchHtml(issueWebUrl)) {
                        is FetchHtmlResult.Ok -> {
                            val parsed = GcdHtmlParser.parseIssuePage(
                                html = issueHtml.html,
                                issueId = pickedIssueId,
                                fallbackSeriesId = seriesId,
                                activeIssueCount = issueIds.size,
                                attemptsUsed = attempt,
                                pullId = pullIdGenerator.incrementAndGet()
                            )
                            if (parsed != null) {
                                return RollOutcome.Success(parsed)
                            }
                            skipped++
                        }
                        is FetchHtmlResult.NotFound -> skipped++
                        is FetchHtmlResult.RateLimited -> return RollOutcome.RateLimited(issueHtml.message)
                        is FetchHtmlResult.Error -> return RollOutcome.NetworkError(issueHtml.message)
                    }
                }
                is FetchHtmlResult.NotFound -> skipped++
                is FetchHtmlResult.RateLimited -> return RollOutcome.RateLimited(seriesHtml.message)
                is FetchHtmlResult.Error -> return RollOutcome.NetworkError(seriesHtml.message)
            }
        }

        return RollOutcome.NotFound(attemptsTried = maxAttempts)
    }

    private suspend fun fetchJsonObject(url: String): FetchJsonResult {
        if (!GcdApiFactory.isSafeGcdUrl(url)) {
            return FetchJsonResult.Error("Blocked non-comics.org URL.")
        }
        return try {
            val response = apiService.getJson(url = url, format = "json")
            when (response.code()) {
                404 -> FetchJsonResult.NotFound
                401, 403 -> FetchJsonResult.AuthRequired
                429 -> FetchJsonResult.RateLimited(
                    "comics.org rate limit reached (HTTP 429). Wait a moment before spinning again."
                )
                in 200..299 -> {
                    val bodyText = response.body()?.string().orEmpty()
                    if (bodyText.isBlank() || !bodyText.trimStart().startsWith("{")) {
                        FetchJsonResult.AuthRequired
                    } else {
                        FetchJsonResult.Ok(JSONObject(bodyText))
                    }
                }
                else -> FetchJsonResult.Error("comics.org returned HTTP ${response.code()}.")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (ioe: IOException) {
            FetchJsonResult.Error(ioe.message ?: "Network error while contacting comics.org.")
        } catch (e: Exception) {
            FetchJsonResult.Error(e.message ?: "Unexpected error parsing comics.org response.")
        }
    }

    private suspend fun fetchHtml(url: String): FetchHtmlResult {
        if (!GcdApiFactory.isSafeGcdUrl(url)) {
            return FetchHtmlResult.Error("Blocked non-comics.org URL.")
        }
        return try {
            val response = apiService.getHtml(url = url)
            when (response.code()) {
                404, 410 -> FetchHtmlResult.NotFound
                429 -> FetchHtmlResult.RateLimited(
                    "comics.org asked us to slow down (HTTP 429). Please wait a few seconds and try again."
                )
                403 -> FetchHtmlResult.Error(
                    "comics.org temporarily blocked automated access (HTTP 403). Please try again shortly."
                )
                in 200..299 -> {
                    val html = response.body()?.string().orEmpty()
                    when {
                        html.isBlank() -> FetchHtmlResult.NotFound
                        GcdHtmlParser.isCloudflareOrBlocked(html) -> FetchHtmlResult.Error(
                            "comics.org returned a bot-protection check. Please try again in a moment."
                        )
                        else -> FetchHtmlResult.Ok(html)
                    }
                }
                else -> FetchHtmlResult.Error("comics.org returned HTTP ${response.code()}.")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (ioe: IOException) {
            FetchHtmlResult.Error(ioe.message ?: "Network error while contacting comics.org.")
        } catch (e: Exception) {
            FetchHtmlResult.Error(e.message ?: "Unexpected error loading comics.org page.")
        }
    }

    private fun extractSeriesId(issueJson: JSONObject): Int {
        val raw = issueJson.opt("series") ?: return 0
        if (raw == JSONObject.NULL) return 0
        if (raw is JSONObject) {
            return firstNullable(raw, listOf("id"))?.toIntOrNull()
                ?: firstNullable(raw, listOf("api_url", "url"))?.let(::parseSeriesIdFromUrl)
                ?: 0
        }
        val text = raw.toString().trim()
        return text.toIntOrNull() ?: parseSeriesIdFromUrl(text) ?: 0
    }

    private fun parseSeriesIdFromUrl(url: String): Int? =
        Regex("""/series/(\d+)""").find(url)?.groupValues?.getOrNull(1)?.toIntOrNull()

    private fun resolveIssueUrl(pick: Any?): String? {
        if (pick == null || pick == JSONObject.NULL) return null
        return when (pick) {
            is JSONObject -> {
                val apiUrl = firstNullable(pick, listOf("api_url", "url"))
                if (apiUrl != null) {
                    normalizeHttps(apiUrl)
                } else {
                    val id = firstNullable(pick, listOf("id"))
                    id?.let { "${GcdApiFactory.BASE_URL}issue/$it/" }
                }
            }
            else -> {
                val text = pick.toString().trim()
                if (text.isEmpty()) return null
                if (text.startsWith("http://", ignoreCase = true) ||
                    text.startsWith("https://", ignoreCase = true)
                ) {
                    normalizeHttps(text)
                } else {
                    val cleanId = text.trim('/')
                    "${GcdApiFactory.BASE_URL}issue/$cleanId/"
                }
            }
        }
    }

    private fun normalizeHttps(url: String): String {
        val upgraded = if (url.startsWith("http://www.comics.org/", ignoreCase = true)) {
            "https://" + url.removePrefix("http://")
        } else {
            url
        }
        return upgraded.substringBefore("?")
    }

    private fun extractPublisherRaw(json: JSONObject): String {
        val value = json.opt("publisher") ?: return "?"
        if (value == JSONObject.NULL) return "?"
        if (value is JSONObject) {
            return firstNullable(value, listOf("name", "api_url", "id")) ?: "?"
        }
        val text = value.toString().trim()
        return text.ifEmpty { "?" }
    }

    private suspend fun resolvePublisherDisplay(rawPublisher: String): String {
        if (rawPublisher.isBlank() || rawPublisher == "?") return "?"

        val lookupUrl = when {
            rawPublisher.startsWith("http://", ignoreCase = true) ||
                rawPublisher.startsWith("https://", ignoreCase = true) -> normalizeHttps(rawPublisher)
            rawPublisher.all { it.isDigit() } -> "${GcdApiFactory.BASE_URL}publisher/$rawPublisher/"
            else -> return rawPublisher
        }

        publisherCache[lookupUrl]?.let { return it }

        if (!GcdApiFactory.isSafeGcdUrl(lookupUrl)) return rawPublisher

        return when (val result = fetchJsonObject(lookupUrl)) {
            is FetchJsonResult.Ok -> {
                val resolved = firstNullable(result.json, listOf("name", "title")) ?: rawPublisher
                publisherCache[lookupUrl] = resolved
                resolved
            }
            else -> rawPublisher
        }
    }

    private fun mapJsonToComicIssue(
        seriesId: Int,
        seriesJson: JSONObject?,
        issueJson: JSONObject,
        issueUrl: String,
        activeIssueCount: Int,
        publisherName: String,
        attemptsUsed: Int
    ): ComicIssueResult {
        val seriesName = seriesJson?.let { firstNullable(it, listOf("name")) }
            ?: firstNullable(issueJson, listOf("series_name"))
            ?: extractNamedOrText(issueJson, "series")
            ?: "?"
        val issueNumber = firstValue(issueJson, listOf("number", "descriptor"))
        val publicationDate = firstValue(
            issueJson,
            listOf("publication_date", "key_date", "on_sale_date")
        )

        val issueId = firstNullable(issueJson, listOf("id"))
            ?: Regex("""/issue/(\d+)""").find(issueUrl)?.groupValues?.getOrNull(1)

        val rawCover = firstNullable(
            issueJson,
            listOf("cover_url", "image", "cover", "thumbnail_url")
        )
        val safeCoverUrl = rawCover?.let { candidate ->
            if (candidate.startsWith("https://", ignoreCase = true)) candidate else null
        }

        val siteUrl = firstNullable(issueJson, listOf("site_url"))
        val issueWebUrl = when {
            siteUrl != null && siteUrl.startsWith("/") -> "${GcdApiFactory.SITE_BASE_URL}$siteUrl"
            siteUrl != null && siteUrl.startsWith("https://", ignoreCase = true) -> siteUrl
            issueId != null -> "${GcdApiFactory.SITE_BASE_URL}/issue/$issueId/"
            else -> null
        }

        val seriesSiteUrl = seriesJson?.let { firstNullable(it, listOf("site_url")) }
        val seriesWebUrl = when {
            seriesSiteUrl != null && seriesSiteUrl.startsWith("/") ->
                "${GcdApiFactory.SITE_BASE_URL}$seriesSiteUrl"
            seriesSiteUrl != null && seriesSiteUrl.startsWith("https://", ignoreCase = true) ->
                seriesSiteUrl
            seriesId > 0 -> "${GcdApiFactory.SITE_BASE_URL}/series/$seriesId/"
            else -> issueWebUrl ?: GcdApiFactory.SITE_BASE_URL
        }

        val stories = parseStories(issueJson.optJSONArray("story_set"))

        return ComicIssueResult(
            pullId = pullIdGenerator.incrementAndGet(),
            pulledAtMillis = System.currentTimeMillis(),
            attemptsUsed = attemptsUsed,
            seriesId = seriesId,
            issueId = issueId,
            seriesName = seriesName,
            issueNumber = issueNumber,
            publicationDate = publicationDate,
            publisher = publisherName,
            yearBegan = seriesJson?.let { firstNullable(it, listOf("year_began")) },
            yearEnded = seriesJson?.let { firstNullable(it, listOf("year_ended")) },
            activeIssueCount = activeIssueCount,
            issueTitle = firstNullable(issueJson, listOf("title")),
            variantName = firstNullable(issueJson, listOf("variant_name")),
            price = firstNullable(issueJson, listOf("price")),
            pageCount = firstNullable(issueJson, listOf("page_count")),
            format = seriesJson?.let { firstNullable(it, listOf("format", "publishing_format")) },
            country = seriesJson?.let { extractNamedOrText(it, "country") },
            language = seriesJson?.let { extractNamedOrText(it, "language") },
            barcode = firstNullable(issueJson, listOf("barcode")),
            isbn = firstNullable(issueJson, listOf("isbn", "valid_isbn")),
            notes = firstNullable(issueJson, listOf("notes", "editing")),
            coverUrl = safeCoverUrl,
            issueWebUrl = issueWebUrl,
            seriesWebUrl = seriesWebUrl,
            stories = stories
        )
    }

    private fun parseStories(array: JSONArray?): List<ComicStory> {
        if (array == null || array.length() == 0) return emptyList()
        val result = mutableListOf<ComicStory>()
        val limit = minOf(array.length(), 15)
        for (i in 0 until limit) {
            val obj = array.optJSONObject(i) ?: continue
            val title = firstNullable(obj, listOf("title")) ?: "Untitled Sequence"
            val feature = firstNullable(obj, listOf("feature")) ?: ""
            val type = extractNamedOrText(obj, "type") ?: "story"
            val pages = firstNullable(obj, listOf("page_count"))
            val script = firstNullable(obj, listOf("script"))
            val pencils = firstNullable(obj, listOf("pencils"))
            result.add(
                ComicStory(
                    title = title,
                    feature = feature,
                    type = type,
                    pageCount = pages,
                    script = script,
                    pencils = pencils
                )
            )
        }
        return result
    }

    private fun extractNamedOrText(json: JSONObject, key: String): String? {
        val raw = json.opt(key) ?: return null
        if (raw == JSONObject.NULL) return null
        if (raw is JSONObject) {
            return firstNullable(raw, listOf("name", "code"))
        }
        val text = raw.toString().trim()
        if (text.isEmpty() || text.startsWith("http", ignoreCase = true)) return null
        return text
    }

    private fun firstValue(json: JSONObject, keys: List<String>): String =
        firstNullable(json, keys) ?: "?"

    private fun firstNullable(json: JSONObject, keys: List<String>): String? {
        for (key in keys) {
            if (!json.has(key) || json.isNull(key)) continue
            val value = json.opt(key) ?: continue
            val text = value.toString().trim()
            if (text.isNotEmpty() && !text.equals("null", ignoreCase = true)) {
                return text
            }
        }
        return null
    }

    private sealed interface FetchJsonResult {
        data class Ok(val json: JSONObject) : FetchJsonResult
        data object NotFound : FetchJsonResult
        data object AuthRequired : FetchJsonResult
        data class RateLimited(val message: String) : FetchJsonResult
        data class Error(val message: String) : FetchJsonResult
    }

    private sealed interface FetchHtmlResult {
        data class Ok(val html: String) : FetchHtmlResult
        data object NotFound : FetchHtmlResult
        data class RateLimited(val message: String) : FetchHtmlResult
        data class Error(val message: String) : FetchHtmlResult
    }
}
