package com.example.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

data class AiptFetchBatch(
    val articles: List<AiptSolicitationArticle>,
    val comics: List<UpcomingComicRelease>,
    val hasMorePages: Boolean,
    val sourceMethod: String
)

/**
 * Fetches upcoming comic book solicitations & releases (next 6 months) across
 * Marvel, DC, Image, Dark Horse, IDW, BOOM!, Dynamite, Oni, Titan, Valiant,
 * Archie, Manga & World publishers directly from aiptcomics.com.
 */
class AiptReleasesRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    @Volatile
    private var cachedSolicitationsTagId: Int? = null

    suspend fun fetchUpcomingSolicitations(
        page: Int = 1,
        validMonthKeys: Set<String>
    ): Result<AiptFetchBatch> = withContext(Dispatchers.IO) {
        // Strategy 1: WordPress REST API (fast JSON with full article HTML & featured images)
        val wpResult = fetchViaWordPressApi(page, validMonthKeys)
        if (wpResult.isSuccess) {
            val batch = wpResult.getOrThrow()
            if (batch.articles.isNotEmpty()) {
                return@withContext Result.success(batch)
            }
        }

        // Strategy 2: RSS feed fallback (includes <content:encoded> full HTML)
        val rssResult = fetchViaRssFeeds(page, validMonthKeys)
        if (rssResult.isSuccess && rssResult.getOrThrow().articles.isNotEmpty()) {
            return@withContext rssResult
        }

        val err = wpResult.exceptionOrNull() ?: rssResult.exceptionOrNull()
        Result.failure(
            err ?: IOException("Could not load upcoming comic releases from aiptcomics.com.")
        )
    }

    suspend fun fetchArticleDetailComics(
        article: AiptSolicitationArticle
    ): Result<List<UpcomingComicRelease>> = withContext(Dispatchers.IO) {
        if (article.postId > 0) {
            val url = "https://aiptcomics.com/wp-json/wp/v2/posts/${article.postId}"
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter("_embed", "wp:featuredmedia")
                .build()
                .toString()
            val body = httpGet(url)
            if (body is HttpRes.Ok) {
                runCatching {
                    val obj = JSONObject(body.text)
                    val html = obj.optJSONObject("content")?.optString("rendered").orEmpty()
                    val targetMonth = AiptSolicitationsParser.detectTargetMonth(
                        article.title,
                        obj.optString("date")
                    )
                    val parsed = AiptSolicitationsParser.parseSolicitationEntries(
                        postId = article.postId,
                        postTitle = article.title,
                        articleUrl = article.articleUrl,
                        publisherName = article.publisherName,
                        publisherFilter = article.publisherFilter,
                        targetMonth = targetMonth,
                        heroImageUrl = article.heroImageUrl,
                        htmlContent = html
                    )
                    return@withContext Result.success(parsed)
                }
            }
        }

        // HTML page fallback
        when (val pageRes = httpGet(article.articleUrl, accept = "text/html")) {
            is HttpRes.Ok -> {
                val entryHtml = extractArticleBodyHtml(pageRes.text)
                val targetMonth = AiptSolicitationsParser.detectTargetMonth(article.title)
                val parsed = AiptSolicitationsParser.parseSolicitationEntries(
                    postId = article.postId.takeIf { it > 0 } ?: article.articleUrl.hashCode(),
                    postTitle = article.title,
                    articleUrl = article.articleUrl,
                    publisherName = article.publisherName,
                    publisherFilter = article.publisherFilter,
                    targetMonth = targetMonth,
                    heroImageUrl = article.heroImageUrl,
                    htmlContent = entryHtml
                )
                Result.success(parsed)
            }
            is HttpRes.Err -> Result.failure(IOException(pageRes.message))
        }
    }

    private fun fetchViaWordPressApi(
        page: Int,
        validMonthKeys: Set<String>
    ): Result<AiptFetchBatch> {
        val tagId = resolveSolicitationsTagId()
        val combinedPosts = LinkedHashMap<Int, JSONObject>()
        var hasMore = false

        if (tagId != null) {
            val tagUrl = "https://aiptcomics.com/wp-json/wp/v2/posts".toHttpUrl().newBuilder()
                .addQueryParameter("tags", tagId.toString())
                .addQueryParameter("per_page", "35")
                .addQueryParameter("page", page.toString())
                .addQueryParameter("orderby", "date")
                .addQueryParameter("order", "desc")
                .addQueryParameter("_embed", "wp:featuredmedia")
                .build()
                .toString()
            when (val res = httpGet(tagUrl)) {
                is HttpRes.Ok -> {
                    val arr = runCatching { JSONArray(res.text) }.getOrNull()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val id = obj.optInt("id", 0)
                            if (id > 0) combinedPosts[id] = obj
                        }
                        if (arr.length() >= 30) hasMore = true
                    }
                }
                is HttpRes.Err -> {
                    // Continue to search fallback below
                }
            }
        }

        // Also query search=solicitations to catch publisher posts not carrying the exact tag
        val searchUrl = "https://aiptcomics.com/wp-json/wp/v2/posts".toHttpUrl().newBuilder()
            .addQueryParameter("search", "solicitations")
            .addQueryParameter("per_page", "35")
            .addQueryParameter("page", page.toString())
            .addQueryParameter("orderby", "date")
            .addQueryParameter("order", "desc")
            .addQueryParameter("_embed", "wp:featuredmedia")
            .build()
            .toString()

        var searchError: String? = null
        when (val res = httpGet(searchUrl)) {
            is HttpRes.Ok -> {
                val arr = runCatching { JSONArray(res.text) }.getOrNull()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optInt("id", 0)
                        if (id > 0 && !combinedPosts.containsKey(id)) {
                            combinedPosts[id] = obj
                        }
                    }
                    if (arr.length() >= 30) hasMore = true
                }
            }
            is HttpRes.Err -> {
                searchError = res.message
            }
        }

        if (combinedPosts.isEmpty()) {
            return Result.failure(IOException(searchError ?: "No solicitation posts returned from AIPT API."))
        }

        val articles = ArrayList<AiptSolicitationArticle>()
        val allComics = ArrayList<UpcomingComicRelease>()
        val minValidMonth = validMonthKeys.minOrNull()
        val maxValidMonth = validMonthKeys.maxOrNull()

        for (obj in combinedPosts.values) {
            val postId = obj.optInt("id", 0)
            val rawTitle = obj.optJSONObject("title")?.optString("rendered").orEmpty()
            val cleanTitle = AiptSolicitationsParser.cleanHtmlText(rawTitle)
            if (cleanTitle.isBlank()) continue

            val link = obj.optString("link").trim()
            if (!link.startsWith("https://", ignoreCase = true) && !link.startsWith("http://", ignoreCase = true)) {
                continue
            }
            val safeLink = link.replace("http://", "https://")
            val dateIso = obj.optString("date").trim()
            val publishedMillis = parseWpIsoMillis(dateIso)
            val publishedLabel = formatWpDateLabel(dateIso)

            val slug = obj.optString("slug")
            val (publisherName, publisherFilter) = AiptSolicitationsParser.detectPublisher(cleanTitle, slug)
            val targetMonth = AiptSolicitationsParser.detectTargetMonth(cleanTitle, dateIso)

            // Skip clearly older solicitation roundups (e.g. > 1 month before current window)
            if (targetMonth != null && minValidMonth != null && maxValidMonth != null) {
                val looksLikeSolicitation = cleanTitle.contains("solicitation", ignoreCase = true) ||
                    cleanTitle.contains("previews", ignoreCase = true) ||
                    cleanTitle.contains("upcoming", ignoreCase = true) ||
                    cleanTitle.contains("releases", ignoreCase = true)
                if (!looksLikeSolicitation && targetMonth.monthKey < minValidMonth) continue
                if (targetMonth.monthKey < minValidMonth) {
                    // Still allow if inside 1-month grace? Actually skip old past-month solicitations on page 2+
                    continue
                }
            }

            val heroImg = extractFeaturedImage(obj)
            val excerptHtml = obj.optJSONObject("excerpt")?.optString("rendered").orEmpty()
            val excerpt = AiptSolicitationsParser.cleanHtmlText(excerptHtml)
            val contentHtml = obj.optJSONObject("content")?.optString("rendered").orEmpty()

            val parsedComics = AiptSolicitationsParser.parseSolicitationEntries(
                postId = postId,
                postTitle = cleanTitle,
                articleUrl = safeLink,
                publisherName = publisherName,
                publisherFilter = publisherFilter,
                targetMonth = targetMonth,
                heroImageUrl = heroImg,
                htmlContent = contentHtml
            )

            // Filter parsed comics to the 6-month upcoming window when month key is known
            val windowComics = if (validMonthKeys.isNotEmpty()) {
                parsedComics.filter { comic ->
                    val mk = comic.releaseMonthKey
                    mk == null || (minValidMonth != null && maxValidMonth != null && mk >= minValidMonth && mk <= maxValidMonth)
                }
            } else {
                parsedComics
            }

            // Skip non-solicitation unrelated posts if they didn't yield comic releases and don't mention solicitations
            val isSolicitationPost = cleanTitle.contains("solicitation", ignoreCase = true) ||
                slug.contains("solicitation", ignoreCase = true) ||
                windowComics.isNotEmpty()
            if (!isSolicitationPost) continue

            articles.add(
                AiptSolicitationArticle(
                    postId = postId,
                    title = cleanTitle,
                    articleUrl = safeLink,
                    publishedDateLabel = publishedLabel,
                    publishedAtMillis = publishedMillis,
                    publisherName = publisherName,
                    publisherFilter = publisherFilter,
                    targetMonthKey = targetMonth?.monthKey,
                    targetMonthLabel = targetMonth?.shortLabel,
                    heroImageUrl = heroImg,
                    excerpt = excerpt,
                    parsedComicsCount = windowComics.size
                )
            )
            allComics.addAll(windowComics)
        }

        // Sort upcoming comics chronologically by release date
        val sortedComics = allComics
            .distinctBy { "${it.publisherName}_${it.title}_${it.releaseDateLabel}".lowercase(Locale.US) }
            .sortedWith(compareBy<UpcomingComicRelease> { it.releaseSortMillis }.thenBy { it.title })

        val sortedArticles = articles.sortedByDescending { it.publishedAtMillis }

        return Result.success(
            AiptFetchBatch(
                articles = sortedArticles,
                comics = sortedComics,
                hasMorePages = hasMore && page < 4,
                sourceMethod = "WordPress REST API"
            )
        )
    }

    private fun resolveSolicitationsTagId(): Int? {
        cachedSolicitationsTagId?.let { return it }
        val url = "https://aiptcomics.com/wp-json/wp/v2/tags".toHttpUrl().newBuilder()
            .addQueryParameter("slug", "solicitations")
            .build()
            .toString()
        val res = httpGet(url)
        if (res is HttpRes.Ok) {
            val id = runCatching {
                val arr = JSONArray(res.text)
                if (arr.length() > 0) arr.getJSONObject(0).optInt("id", 0).takeIf { it > 0 } else null
            }.getOrNull()
            if (id != null) {
                cachedSolicitationsTagId = id
                return id
            }
        }
        return null
    }

    private fun fetchViaRssFeeds(
        page: Int,
        validMonthKeys: Set<String>
    ): Result<AiptFetchBatch> {
        val feedUrl = if (page <= 1) {
            "https://aiptcomics.com/tag/solicitations/feed/"
        } else {
            "https://aiptcomics.com/tag/solicitations/feed/?paged=$page"
        }
        val res = httpGet(feedUrl, accept = "application/rss+xml, application/xml, text/xml")
        if (res is HttpRes.Err) return Result.failure(IOException(res.message))
        val xml = (res as HttpRes.Ok).text

        val itemRegex = Regex("""<item>(.*?)</item>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val titleRegex = Regex("""<title>(?:<!\[CDATA\[)?(.*?)(?:\]\]>)?</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val linkRegex = Regex("""<link>(.*?)</link>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val pubDateRegex = Regex("""<pubDate>(.*?)</pubDate>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val contentRegex = Regex("""<content:encoded><!\[CDATA\[(.*?)\]\]></content:encoded>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val descRegex = Regex("""<description>(?:<!\[CDATA\[)?(.*?)(?:\]\]>)?</description>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

        val articles = ArrayList<AiptSolicitationArticle>()
        val comics = ArrayList<UpcomingComicRelease>()
        val minValidMonth = validMonthKeys.minOrNull()
        val maxValidMonth = validMonthKeys.maxOrNull()

        itemRegex.findAll(xml).forEachIndexed { idx, match ->
            val block = match.groupValues[1]
            val title = AiptSolicitationsParser.cleanHtmlText(titleRegex.find(block)?.groupValues?.getOrNull(1).orEmpty())
            val link = linkRegex.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                .replace("http://", "https://")
            if (title.isBlank() || link.isBlank()) return@forEachIndexed

            val pubDate = pubDateRegex.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val (pubName, pubFilter) = AiptSolicitationsParser.detectPublisher(title, link)
            val targetMonth = AiptSolicitationsParser.detectTargetMonth(title)
            val contentHtml = contentRegex.find(block)?.groupValues?.getOrNull(1).orEmpty()
            val excerpt = AiptSolicitationsParser.cleanHtmlText(descRegex.find(block)?.groupValues?.getOrNull(1).orEmpty())

            val parsed = AiptSolicitationsParser.parseSolicitationEntries(
                postId = kotlin.math.abs(link.hashCode()) + idx,
                postTitle = title,
                articleUrl = link,
                publisherName = pubName,
                publisherFilter = pubFilter,
                targetMonth = targetMonth,
                heroImageUrl = null,
                htmlContent = contentHtml
            ).filter { comic ->
                val mk = comic.releaseMonthKey
                mk == null || (minValidMonth != null && maxValidMonth != null && mk >= minValidMonth && mk <= maxValidMonth)
            }

            articles.add(
                AiptSolicitationArticle(
                    postId = kotlin.math.abs(link.hashCode()) + idx,
                    title = title,
                    articleUrl = link,
                    publishedDateLabel = pubDate.take(16).ifBlank { "AIPT" },
                    publishedAtMillis = System.currentTimeMillis() - idx * 60_000L,
                    publisherName = pubName,
                    publisherFilter = pubFilter,
                    targetMonthKey = targetMonth?.monthKey,
                    targetMonthLabel = targetMonth?.shortLabel,
                    heroImageUrl = parsed.firstOrNull { it.coverImageUrl != null }?.coverImageUrl,
                    excerpt = excerpt,
                    parsedComicsCount = parsed.size
                )
            )
            comics.addAll(parsed)
        }

        return Result.success(
            AiptFetchBatch(
                articles = articles,
                comics = comics.sortedBy { it.releaseSortMillis },
                hasMorePages = articles.size >= 8 && page < 3,
                sourceMethod = "AIPT RSS Feed"
            )
        )
    }

    private fun extractFeaturedImage(obj: JSONObject): String? {
        val mediaArr = obj.optJSONObject("_embedded")?.optJSONArray("wp:featuredmedia")
        val first = mediaArr?.optJSONObject(0)
        val direct = first?.optString("source_url")?.trim()
        if (!direct.isNullOrBlank() && direct.startsWith("http", ignoreCase = true)) {
            return direct.replace("http://", "https://")
        }
        val jetpack = obj.optString("jetpack_featured_media_url").trim()
        if (jetpack.startsWith("http", ignoreCase = true)) {
            return jetpack.replace("http://", "https://")
        }
        return null
    }

    private fun extractArticleBodyHtml(html: String): String {
        val startIdx = html.indexOf("entry-content", ignoreCase = true)
            .takeIf { it >= 0 }
            ?: html.indexOf("<article", ignoreCase = true)
            .takeIf { it >= 0 }
            ?: 0
        val endIdx = html.indexOf("</article>", startIdx, ignoreCase = true)
            .takeIf { it > startIdx }
            ?: minOf(html.length, startIdx + 250_000)
        return html.substring(startIdx, endIdx)
    }

    private fun parseWpIsoMillis(raw: String): Long {
        if (raw.isBlank()) return 0L
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).parse(raw.take(19))?.time ?: 0L
        }.getOrDefault(0L)
    }

    private fun formatWpDateLabel(raw: String): String {
        if (raw.length < 10) return raw
        return runCatching {
            val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(raw.take(10))
            if (date != null) SimpleDateFormat("MMM d, yyyy", Locale.US).format(date) else raw.take(10)
        }.getOrDefault(raw.take(10))
    }

    private fun httpGet(
        url: String,
        accept: String = "application/json"
    ): HttpRes {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", accept)
                .header(
                    "User-Agent",
                    "IssueSpin-Android/1.0 (https://github.com/fhgsgg687-crypto/Comic-app)"
                )
                .build()
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    429 -> HttpRes.Err("AIPT rate limit reached. Wait a moment and tap Retry.")
                    in 200..299 -> {
                        val body = response.body?.string().orEmpty()
                        if (body.isBlank()) HttpRes.Err("Empty response from aiptcomics.com.")
                        else HttpRes.Ok(body)
                    }
                    else -> HttpRes.Err("aiptcomics.com returned HTTP ${response.code}.")
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (ioe: IOException) {
            HttpRes.Err(ioe.message ?: "Network error while contacting aiptcomics.com.")
        } catch (e: Exception) {
            HttpRes.Err(e.message ?: "Unexpected error loading AIPT solicitations.")
        }
    }

    private sealed interface HttpRes {
        data class Ok(val text: String) : HttpRes
        data class Err(val message: String) : HttpRes
    }
}
