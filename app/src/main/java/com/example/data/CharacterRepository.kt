package com.example.data

import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Fetches worldwide comic, superhero, manga, Indian, European, and indie characters
 * with names and pictures using 3 free, zero-API-key public endpoints:
 *  1. Akabab Superhero API CDN (560+ Western/global comic characters with portraits & powerstats)
 *  2. Jikan API v4 / MyAnimeList (100,000+ Japanese manga, manhwa & manhua characters)
 *  3. Wikipedia Action API (global comic characters: Indian, Franco-Belgian, British, indie, etc.)
 */
class CharacterRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(18, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    @Volatile
    private var cachedComicsRoster: List<ComicCharacter>? = null

    @Volatile
    private var cachedComicVineTotal: Int = 150_000

    fun hasComicVineKey(): Boolean {
        val key = BuildConfig.COMIC_VINE_API_KEY.trim()
        return key.isNotEmpty() && !key.equals("YOUR_COMIC_VINE_API_KEY", ignoreCase = true)
    }

    suspend fun loadComicVineCharacters(
        query: String,
        offset: Int = 0
    ): CharacterPageResult = withContext(Dispatchers.IO) {
        if (!hasComicVineKey()) {
            return@withContext CharacterPageResult(
                items = emptyList(),
                hasMore = false,
                errorMessage = "Add COMIC_VINE_API_KEY in the AI Studio Secrets panel (or GitHub Repo Secrets for CI APK) to unlock 160,000+ Comic Vine characters. Meanwhile, Comics, Manga, and World tabs work without any key."
            )
        }

        val apiKey = BuildConfig.COMIC_VINE_API_KEY.trim()
        val trimmed = query.trim()
        val pageSize = 24
        val fieldList = "id,name,real_name,aliases,deck,gender,birth,image,publisher,first_appeared_in_issue,count_of_issue_appearances,site_detail_url"

        val urlBuilder = "https://comicvine.gamespot.com/api/characters/".toHttpUrl().newBuilder()
            .addQueryParameter("api_key", apiKey)
            .addQueryParameter("format", "json")
            .addQueryParameter("limit", pageSize.toString())
            .addQueryParameter("offset", offset.coerceAtLeast(0).toString())
            .addQueryParameter("field_list", fieldList)
            .addQueryParameter("sort", "count_of_issue_appearances:desc")

        if (trimmed.isNotEmpty()) {
            urlBuilder.addQueryParameter("filter", "name:$trimmed")
        }

        when (val res = httpGet(urlBuilder.build().toString())) {
            is HttpGetResult.Ok -> {
                runCatching {
                    val root = JSONObject(res.body)
                    val statusCode = root.optInt("status_code", 0)
                    if (statusCode != 1) {
                        val apiErr = root.optString("error", "Comic Vine API error ($statusCode).")
                        return@runCatching CharacterPageResult(
                            items = emptyList(),
                            hasMore = false,
                            errorMessage = when (statusCode) {
                                100 -> "Invalid Comic Vine API key. Check COMIC_VINE_API_KEY in Secrets."
                                107 -> "Comic Vine rate limit reached. Wait a moment and try again."
                                else -> "Comic Vine: $apiErr"
                            }
                        )
                    }
                    val total = root.optInt("number_of_total_results", 0)
                    if (trimmed.isEmpty() && total > 0) {
                        cachedComicVineTotal = total
                    }
                    val results = root.optJSONArray("results") ?: JSONArray()
                    val items = parseComicVineArray(results)
                    val hasMore = (offset + items.size) < total && items.isNotEmpty()
                    CharacterPageResult(
                        items = items,
                        hasMore = hasMore,
                        totalResults = total.takeIf { it > 0 }
                    )
                }.getOrElse { e ->
                    CharacterPageResult(
                        items = emptyList(),
                        hasMore = false,
                        errorMessage = e.message ?: "Error parsing Comic Vine response."
                    )
                }
            }
            is HttpGetResult.Error -> {
                CharacterPageResult(items = emptyList(), hasMore = false, errorMessage = res.message)
            }
        }
    }

    suspend fun loadRandomComicVineCharacter(): ComicCharacter? = withContext(Dispatchers.IO) {
        if (!hasComicVineKey()) return@withContext null
        val maxOffset = cachedComicVineTotal.coerceAtLeast(1000)
        val randomOffset = Random.nextInt(0, maxOffset)
        val apiKey = BuildConfig.COMIC_VINE_API_KEY.trim()
        val fieldList = "id,name,real_name,aliases,deck,gender,birth,image,publisher,first_appeared_in_issue,count_of_issue_appearances,site_detail_url"

        val url = "https://comicvine.gamespot.com/api/characters/".toHttpUrl().newBuilder()
            .addQueryParameter("api_key", apiKey)
            .addQueryParameter("format", "json")
            .addQueryParameter("limit", "1")
            .addQueryParameter("offset", randomOffset.toString())
            .addQueryParameter("field_list", fieldList)
            .build()
            .toString()

        when (val res = httpGet(url)) {
            is HttpGetResult.Ok -> {
                runCatching {
                    val root = JSONObject(res.body)
                    if (root.optInt("status_code", 0) != 1) return@runCatching null
                    val total = root.optInt("number_of_total_results", 0)
                    if (total > 0) cachedComicVineTotal = total
                    val arr = root.optJSONArray("results") ?: return@runCatching null
                    if (arr.length() == 0) return@runCatching null
                    parseComicVineCharacter(arr.getJSONObject(0))
                }.getOrNull()
            }
            is HttpGetResult.Error -> null
        }
    }

    private fun parseComicVineArray(array: JSONArray): List<ComicCharacter> {
        val result = ArrayList<ComicCharacter>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            parseComicVineCharacter(obj)?.let { result.add(it) }
        }
        return result
    }

    private fun parseComicVineCharacter(obj: JSONObject): ComicCharacter? {
        val id = obj.optInt("id", 0)
        val name = obj.optString("name").trim()
        if (name.isBlank()) return null

        val realName = obj.optString("real_name").cleanDash()
        val deck = obj.optString("deck").cleanDash()
        val publisher = obj.optJSONObject("publisher")
            ?.optString("name")
            ?.cleanDash()
            ?: "Comics"

        val imageObj = obj.optJSONObject("image")
        val rawImage = imageObj?.optString("medium_url")?.cleanDash()
            ?: imageObj?.optString("small_url")?.cleanDash()
            ?: imageObj?.optString("super_url")?.cleanDash()
            ?: imageObj?.optString("thumb_url")?.cleanDash()
        val imageUrl = rawImage?.takeIf {
            it.startsWith("https://", ignoreCase = true) &&
                !it.contains("question_mark", ignoreCase = true) &&
                !it.contains("blank.", ignoreCase = true)
        }

        val firstIssueObj = obj.optJSONObject("first_appeared_in_issue")
        val firstAppearance = firstIssueObj?.let { fi ->
            val issueName = fi.optString("name").cleanDash()
            val issueNum = fi.optString("issue_number").cleanDash()
            when {
                issueName != null && issueNum != null -> "$issueName (#$issueNum)"
                issueName != null -> issueName
                issueNum != null -> "Issue #$issueNum"
                else -> null
            }
        }

        val genderCode = obj.optInt("gender", 0)
        val gender = when (genderCode) {
            1 -> "Male"
            2 -> "Female"
            3 -> "Other"
            else -> null
        }

        val aliasesRaw = obj.optString("aliases").cleanDash()
        val aliases = aliasesRaw
            ?.split('\n', '\r')
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() && it != "-" }
            ?.distinct()
            ?: emptyList()

        val appearances = obj.optInt("count_of_issue_appearances", 0).takeIf { it > 0 }
        val siteUrl = obj.optString("site_detail_url").cleanDash()
            ?.takeIf { it.startsWith("https://", ignoreCase = true) }

        return ComicCharacter(
            id = "cv_$id",
            catalog = CharacterCatalog.COMIC_VINE,
            name = name,
            subtitle = realName?.takeUnless { it.equals(name, ignoreCase = true) },
            imageUrl = imageUrl,
            publisher = publisher,
            alignment = null,
            firstAppearance = firstAppearance,
            placeOfBirth = null,
            race = null,
            gender = gender,
            occupation = null,
            aliases = aliases,
            bio = deck,
            favoritesCount = null,
            issueAppearancesCount = appearances,
            powerStats = null,
            sourceUrl = siteUrl
        )
    }

    suspend fun loadComicsRoster(): CharacterPageResult = withContext(Dispatchers.IO) {
        cachedComicsRoster?.let { cached ->
            return@withContext CharacterPageResult(items = cached, hasMore = false)
        }

        val urls = listOf(
            "https://cdn.jsdelivr.net/gh/akabab/superhero-api@0.3.0/api/all.json",
            "https://akabab.github.io/superhero-api/api/all.json"
        )

        var lastError = "Could not load comic characters."
        for (url in urls) {
            when (val res = httpGet(url)) {
                is HttpGetResult.Ok -> {
                    val parsed = runCatching { parseSuperheroArray(JSONArray(res.body)) }
                        .getOrElse { e ->
                            lastError = e.message ?: "Failed to parse character catalog."
                            emptyList()
                        }
                    if (parsed.isNotEmpty()) {
                        cachedComicsRoster = parsed
                        return@withContext CharacterPageResult(items = parsed, hasMore = false)
                    }
                }
                is HttpGetResult.Error -> {
                    lastError = res.message
                }
            }
        }

        CharacterPageResult(items = emptyList(), hasMore = false, errorMessage = lastError)
    }

    suspend fun loadMangaCharacters(
        query: String,
        page: Int
    ): CharacterPageResult = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        val urlBuilder = if (trimmed.isEmpty()) {
            "https://api.jikan.moe/v4/top/characters".toHttpUrl().newBuilder()
                .addQueryParameter("page", page.toString())
                .addQueryParameter("limit", "24")
        } else {
            "https://api.jikan.moe/v4/characters".toHttpUrl().newBuilder()
                .addQueryParameter("q", trimmed)
                .addQueryParameter("page", page.toString())
                .addQueryParameter("limit", "24")
                .addQueryParameter("order_by", "favorites")
                .addQueryParameter("sort", "desc")
        }

        when (val res = httpGet(urlBuilder.build().toString())) {
            is HttpGetResult.Ok -> {
                runCatching {
                    val root = JSONObject(res.body)
                    val data = root.optJSONArray("data") ?: JSONArray()
                    val pagination = root.optJSONObject("pagination")
                    val hasNext = pagination?.optBoolean("has_next_page", false) ?: false
                    val items = parseJikanArray(data)
                    CharacterPageResult(items = items, hasMore = hasNext)
                }.getOrElse { e ->
                    CharacterPageResult(
                        items = emptyList(),
                        hasMore = false,
                        errorMessage = e.message ?: "Error reading manga characters."
                    )
                }
            }
            is HttpGetResult.Error -> {
                CharacterPageResult(items = emptyList(), hasMore = false, errorMessage = res.message)
            }
        }
    }

    suspend fun loadRandomMangaCharacter(): ComicCharacter? = withContext(Dispatchers.IO) {
        when (val res = httpGet("https://api.jikan.moe/v4/random/characters")) {
            is HttpGetResult.Ok -> {
                runCatching {
                    val data = JSONObject(res.body).optJSONObject("data") ?: return@runCatching null
                    parseJikanCharacter(data)
                }.getOrNull()
            }
            is HttpGetResult.Error -> null
        }
    }

    suspend fun searchWorldCharacters(
        query: String,
        offset: Int = 0
    ): CharacterPageResult = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        val searchTerm = if (trimmed.isEmpty()) {
            "fictional comic book character superhero"
        } else {
            "$trimmed comic character"
        }

        val url = "https://en.wikipedia.org/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "query")
            .addQueryParameter("generator", "search")
            .addQueryParameter("gsrsearch", searchTerm)
            .addQueryParameter("gsrlimit", "24")
            .addQueryParameter("gsroffset", offset.toString())
            .addQueryParameter("prop", "pageimages|description|extracts|info")
            .addQueryParameter("inprop", "url")
            .addQueryParameter("piprop", "thumbnail")
            .addQueryParameter("pithumbsize", "480")
            .addQueryParameter("pilicense", "any")
            .addQueryParameter("exintro", "1")
            .addQueryParameter("explaintext", "1")
            .addQueryParameter("exsentences", "4")
            .addQueryParameter("format", "json")
            .build()
            .toString()

        when (val res = httpGet(url)) {
            is HttpGetResult.Ok -> {
                runCatching {
                    val root = JSONObject(res.body)
                    val pagesObj = root.optJSONObject("query")?.optJSONObject("pages")
                    val hasMore = root.has("continue")
                    if (pagesObj == null) {
                        return@runCatching CharacterPageResult(items = emptyList(), hasMore = false)
                    }
                    val list = mutableListOf<Pair<Int, ComicCharacter>>()
                    val keys = pagesObj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val page = pagesObj.optJSONObject(key) ?: continue
                        val title = page.optString("title").trim()
                        if (title.isBlank() ||
                            title.startsWith("List of ", ignoreCase = true) ||
                            title.startsWith("Category:", ignoreCase = true)
                        ) {
                            continue
                        }
                        val index = page.optInt("index", 999)
                        val thumb = page.optJSONObject("thumbnail")
                            ?.optString("source")
                            ?.takeIf { it.startsWith("https://", ignoreCase = true) }
                        val desc = page.optString("description").trim().takeIf { it.isNotBlank() }
                        val extract = page.optString("extract").trim().takeIf { it.isNotBlank() }
                        val fullUrl = page.optString("fullurl").trim().takeIf {
                            it.startsWith("https://", ignoreCase = true)
                        }

                        list.add(
                            index to ComicCharacter(
                                id = "wiki_${page.optLong("pageid", title.hashCode().toLong())}",
                                catalog = CharacterCatalog.WORLD,
                                name = title,
                                subtitle = desc,
                                imageUrl = thumb,
                                publisher = inferWorldOrigin(desc, extract),
                                alignment = null,
                                firstAppearance = null,
                                placeOfBirth = null,
                                race = null,
                                gender = null,
                                occupation = desc,
                                aliases = emptyList(),
                                bio = extract,
                                favoritesCount = null,
                                powerStats = null,
                                sourceUrl = fullUrl
                            )
                        )
                    }
                    // Prioritize items with pictures while preserving search relevance
                    val sorted = list
                        .sortedWith(compareByDescending<Pair<Int, ComicCharacter>> { it.second.imageUrl != null }.thenBy { it.first })
                        .map { it.second }
                    CharacterPageResult(items = sorted, hasMore = hasMore)
                }.getOrElse { e ->
                    CharacterPageResult(
                        items = emptyList(),
                        hasMore = false,
                        errorMessage = e.message ?: "Error reading Wikipedia results."
                    )
                }
            }
            is HttpGetResult.Error -> {
                CharacterPageResult(items = emptyList(), hasMore = false, errorMessage = res.message)
            }
        }
    }

    private fun parseSuperheroArray(array: JSONArray): List<ComicCharacter> {
        val result = ArrayList<ComicCharacter>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optInt("id", i)
            val name = obj.optString("name").trim()
            if (name.isBlank()) continue

            val bio = obj.optJSONObject("biography")
            val appearance = obj.optJSONObject("appearance")
            val work = obj.optJSONObject("work")
            val images = obj.optJSONObject("images")
            val stats = obj.optJSONObject("powerstats")

            val fullName = bio?.optString("fullName")?.cleanDash()
            val publisher = bio?.optString("publisher")?.cleanDash() ?: "Comics"
            val alignment = bio?.optString("alignment")?.cleanDash()?.replaceFirstChar { it.uppercase() }
            val firstAppearance = bio?.optString("firstAppearance")?.cleanDash()
            val placeOfBirth = bio?.optString("placeOfBirth")?.cleanDash()
            val race = appearance?.optString("race")?.cleanDash()
            val gender = appearance?.optString("gender")?.cleanDash()
            val occupation = work?.optString("occupation")?.cleanDash()

            val aliasesArr = bio?.optJSONArray("aliases")
            val aliases = buildList {
                if (aliasesArr != null) {
                    for (j in 0 until aliasesArr.length()) {
                        aliasesArr.optString(j).cleanDash()?.let { add(it) }
                    }
                }
            }

            val imageUrl = images?.optString("md")?.takeIf { it.startsWith("https://") }
                ?: images?.optString("lg")?.takeIf { it.startsWith("https://") }
                ?: images?.optString("sm")?.takeIf { it.startsWith("https://") }

            val powerStats = stats?.let {
                CharacterPowerStats(
                    intelligence = it.optInt("intelligence", 0).coerceIn(0, 100),
                    strength = it.optInt("strength", 0).coerceIn(0, 100),
                    speed = it.optInt("speed", 0).coerceIn(0, 100),
                    durability = it.optInt("durability", 0).coerceIn(0, 100),
                    power = it.optInt("power", 0).coerceIn(0, 100),
                    combat = it.optInt("combat", 0).coerceIn(0, 100)
                )
            }

            val connections = obj.optJSONObject("connections")
                ?.optString("groupAffiliation")
                ?.cleanDash()

            val summary = buildString {
                if (fullName != null && !fullName.equals(name, ignoreCase = true)) {
                    append("Real name: $fullName. ")
                }
                if (occupation != null) {
                    append("Occupation: $occupation. ")
                }
                if (connections != null) {
                    append("Affiliations: $connections.")
                }
            }.trim().takeIf { it.isNotBlank() }

            val wikiSearchUrl = "https://en.wikipedia.org/wiki/Special:Search?search=${
                java.net.URLEncoder.encode("$name $publisher", "UTF-8")
            }"

            result.add(
                ComicCharacter(
                    id = "sh_$id",
                    catalog = CharacterCatalog.COMICS,
                    name = name,
                    subtitle = fullName?.takeUnless { it.equals(name, ignoreCase = true) },
                    imageUrl = imageUrl,
                    publisher = publisher,
                    alignment = alignment,
                    firstAppearance = firstAppearance,
                    placeOfBirth = placeOfBirth,
                    race = race,
                    gender = gender,
                    occupation = occupation,
                    aliases = aliases,
                    bio = summary,
                    favoritesCount = null,
                    powerStats = powerStats,
                    sourceUrl = wikiSearchUrl
                )
            )
        }
        return result
    }

    private fun parseJikanArray(array: JSONArray): List<ComicCharacter> {
        val result = ArrayList<ComicCharacter>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            parseJikanCharacter(obj)?.let { result.add(it) }
        }
        return result
    }

    private fun parseJikanCharacter(obj: JSONObject): ComicCharacter? {
        val malId = obj.optInt("mal_id", 0)
        val name = obj.optString("name").trim()
        if (name.isBlank()) return null

        val kanji = obj.optString("name_kanji").cleanDash()
        val about = obj.optString("about").cleanDash()
        val favorites = obj.optInt("favorites", -1).takeIf { it >= 0 }
        val url = obj.optString("url").takeIf { it.startsWith("https://") }

        val images = obj.optJSONObject("images")
        val jpg = images?.optJSONObject("jpg")?.optString("image_url")
        val webp = images?.optJSONObject("webp")?.optString("image_url")
        val imageUrl = (webp ?: jpg)?.takeIf {
            it.startsWith("https://") && !it.contains("questionmark", ignoreCase = true)
        }

        val nickArr = obj.optJSONArray("nicknames")
        val aliases = buildList {
            if (nickArr != null) {
                for (j in 0 until nickArr.length()) {
                    nickArr.optString(j).cleanDash()?.let { add(it) }
                }
            }
        }

        return ComicCharacter(
            id = "mal_$malId",
            catalog = CharacterCatalog.MANGA,
            name = name,
            subtitle = kanji,
            imageUrl = imageUrl,
            publisher = "Manga / Anime",
            alignment = null,
            firstAppearance = null,
            placeOfBirth = null,
            race = null,
            gender = null,
            occupation = null,
            aliases = aliases,
            bio = about,
            favoritesCount = favorites,
            powerStats = null,
            sourceUrl = url
        )
    }

    private fun inferWorldOrigin(desc: String?, extract: String?): String {
        val combined = "${desc.orEmpty()} ${extract.orEmpty()}".lowercase()
        return when {
            combined.contains("raj comics") -> "Raj Comics (India)"
            combined.contains("diamond comics") -> "Diamond Comics (India)"
            combined.contains("tinkle") -> "Tinkle (India)"
            combined.contains("amar chitra katha") -> "Amar Chitra Katha"
            combined.contains("indian comic") -> "Indian Comics"
            combined.contains("marvel") -> "Marvel Comics"
            combined.contains("dc comics") -> "DC Comics"
            combined.contains("belgian") || combined.contains("french") || combined.contains("bande dessin") ->
                "Franco-Belgian"
            combined.contains("british") || combined.contains("2000 ad") || combined.contains("beano") ->
                "British Comics"
            combined.contains("italian") || combined.contains("bonelli") -> "Italian Comics"
            combined.contains("manga") || combined.contains("japanese") -> "Manga (Japan)"
            combined.contains("manhwa") || combined.contains("korean") -> "Manhwa (Korea)"
            combined.contains("image comics") -> "Image Comics"
            combined.contains("dark horse") -> "Dark Horse"
            combined.contains("archie") -> "Archie Comics"
            combined.contains("disney") -> "Disney Comics"
            else -> "World Comics"
        }
    }

    private fun String.cleanDash(): String? {
        val t = trim()
        return if (t.isEmpty() || t == "-" || t.equals("null", ignoreCase = true) || t == "None") {
            null
        } else {
            t
        }
    }

    private fun httpGet(url: String): HttpGetResult {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header(
                    "User-Agent",
                    "IssueSpin-Android/1.0 (https://github.com/fhgsgg687-crypto/Comic-app)"
                )
                .build()
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    429 -> HttpGetResult.Error("Rate limit reached. Please wait a second and retry.")
                    in 200..299 -> {
                        val body = response.body?.string().orEmpty()
                        if (body.isBlank()) HttpGetResult.Error("Empty response from server.")
                        else HttpGetResult.Ok(body)
                    }
                    else -> HttpGetResult.Error("Server returned HTTP ${response.code}.")
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (ioe: IOException) {
            HttpGetResult.Error(ioe.message ?: "Network error while loading characters.")
        } catch (e: Exception) {
            HttpGetResult.Error(e.message ?: "Unexpected error loading characters.")
        }
    }

    private sealed interface HttpGetResult {
        data class Ok(val body: String) : HttpGetResult
        data class Error(val message: String) : HttpGetResult
    }
}
