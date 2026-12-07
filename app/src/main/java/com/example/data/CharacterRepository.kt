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
import java.util.concurrent.TimeUnit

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
