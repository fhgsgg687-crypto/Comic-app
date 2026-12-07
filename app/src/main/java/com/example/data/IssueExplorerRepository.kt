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
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Fetches per-issue character appearances (with batch-hydrated portraits & real names)
 * and full series issue lists with release/cover dates from Comic Vine.
 */
class IssueExplorerRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(18, TimeUnit.SECONDS)
        .readTimeout(24, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun hasApiKey(): Boolean {
        val key = BuildConfig.COMIC_VINE_API_KEY.trim()
        return key.isNotEmpty() && !key.equals("YOUR_COMIC_VINE_API_KEY", ignoreCase = true)
    }

    private fun apiKey(): String = BuildConfig.COMIC_VINE_API_KEY.trim()

    suspend fun searchMatchingVolumes(
        seriesName: String,
        yearBegan: String?,
        publisherHint: String?
    ): Result<List<VolumeSummary>> = withContext(Dispatchers.IO) {
        if (!hasApiKey()) {
            return@withContext Result.failure(
                IllegalStateException(
                    "COMIC_VINE_API_KEY missing. Add it in Secrets to load per-issue character portraits and release dates."
                )
            )
        }

        val cleanedName = seriesName
            .replace(Regex("""\s*\([^)]*\)\s*"""), " ")
            .trim()
            .ifBlank { seriesName.trim() }

        val url = "https://comicvine.gamespot.com/api/volumes/".toHttpUrl().newBuilder()
            .addQueryParameter("api_key", apiKey())
            .addQueryParameter("format", "json")
            .addQueryParameter("filter", "name:$cleanedName")
            .addQueryParameter("limit", "12")
            .addQueryParameter(
                "field_list",
                "id,name,start_year,count_of_issues,publisher,image,site_detail_url"
            )
            .build()
            .toString()

        val root = fetchComicVineJson(url).getOrElse { return@withContext Result.failure(it) }
        val results = root.optJSONArray("results") ?: JSONArray()
        val parsed = ArrayList<VolumeSummary>(results.length())
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val id = obj.optInt("id", 0)
            val name = obj.optString("name").trim()
            if (id <= 0 || name.isBlank()) continue
            val startYear = obj.optString("start_year").cleanDash()
            val count = obj.optInt("count_of_issues", 0)
            val publisher = obj.optJSONObject("publisher")?.optString("name")?.cleanDash()
            val img = obj.optJSONObject("image")?.optString("small_url")?.cleanDash()
                ?.takeIf { it.startsWith("https://", ignoreCase = true) }
            val siteUrl = obj.optString("site_detail_url").cleanDash()
                ?.takeIf { it.startsWith("https://", ignoreCase = true) }
            parsed.add(
                VolumeSummary(
                    id = id,
                    name = name,
                    startYear = startYear,
                    issueCount = count,
                    publisher = publisher,
                    imageUrl = img,
                    siteUrl = siteUrl
                )
            )
        }

        val targetLower = cleanedName.lowercase(Locale.US)
        val pubLower = publisherHint?.lowercase(Locale.US)?.takeIf { it != "?" }
        val ranked = parsed.sortedByDescending { vol ->
            var score = 0
            val vName = vol.name.lowercase(Locale.US)
            if (vName == targetLower) score += 100
            else if (vName.startsWith(targetLower)) score += 45
            if (yearBegan != null && vol.startYear == yearBegan) score += 80
            if (pubLower != null && vol.publisher?.lowercase(Locale.US)?.contains(pubLower.take(6)) == true) {
                score += 35
            }
            score += minOf(vol.issueCount, 30)
            score
        }

        Result.success(ranked)
    }

    suspend fun loadVolumeIssues(
        volumeId: Int,
        offset: Int = 0,
        limit: Int = 50
    ): Result<Pair<List<SeriesIssueItem>, Int>> = withContext(Dispatchers.IO) {
        if (!hasApiKey()) {
            return@withContext Result.failure(
                IllegalStateException("COMIC_VINE_API_KEY missing.")
            )
        }

        val url = "https://comicvine.gamespot.com/api/issues/".toHttpUrl().newBuilder()
            .addQueryParameter("api_key", apiKey())
            .addQueryParameter("format", "json")
            .addQueryParameter("filter", "volume:$volumeId")
            .addQueryParameter("sort", "cover_date:asc")
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("offset", offset.coerceAtLeast(0).toString())
            .addQueryParameter(
                "field_list",
                "id,name,issue_number,cover_date,store_date,image,site_detail_url"
            )
            .build()
            .toString()

        val root = fetchComicVineJson(url).getOrElse { return@withContext Result.failure(it) }
        val total = root.optInt("number_of_total_results", 0)
        val arr = root.optJSONArray("results") ?: JSONArray()
        val items = ArrayList<SeriesIssueItem>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optInt("id", 0)
            if (id <= 0) continue
            val number = obj.optString("issue_number").cleanDash() ?: "?"
            val title = obj.optString("name").cleanDash()
            val coverDate = formatIsoDate(obj.optString("cover_date").cleanDash())
            val storeDate = formatIsoDate(obj.optString("store_date").cleanDash())
            val imgObj = obj.optJSONObject("image")
            val coverUrl = (imgObj?.optString("small_url")?.cleanDash()
                ?: imgObj?.optString("thumb_url")?.cleanDash()
                ?: imgObj?.optString("medium_url")?.cleanDash())
                ?.takeIf { it.startsWith("https://", ignoreCase = true) }
            val siteUrl = obj.optString("site_detail_url").cleanDash()
                ?.takeIf { it.startsWith("https://", ignoreCase = true) }

            items.add(
                SeriesIssueItem(
                    id = id,
                    issueNumber = number,
                    title = title,
                    coverDate = coverDate,
                    storeDate = storeDate,
                    coverUrl = coverUrl,
                    siteUrl = siteUrl
                )
            )
        }

        Result.success(items to total)
    }

    suspend fun findSpecificIssueInVolume(
        volumeId: Int,
        issueNumber: String
    ): SeriesIssueItem? = withContext(Dispatchers.IO) {
        if (!hasApiKey()) return@withContext null
        val cleanNum = issueNumber.trim().removePrefix("#").trim()
        if (cleanNum.isEmpty() || cleanNum == "?") return@withContext null

        val url = "https://comicvine.gamespot.com/api/issues/".toHttpUrl().newBuilder()
            .addQueryParameter("api_key", apiKey())
            .addQueryParameter("format", "json")
            .addQueryParameter("filter", "volume:$volumeId,issue_number:$cleanNum")
            .addQueryParameter("limit", "1")
            .addQueryParameter(
                "field_list",
                "id,name,issue_number,cover_date,store_date,image,site_detail_url"
            )
            .build()
            .toString()

        val root = fetchComicVineJson(url).getOrNull() ?: return@withContext null
        val obj = root.optJSONArray("results")?.optJSONObject(0) ?: return@withContext null
        val id = obj.optInt("id", 0).takeIf { it > 0 } ?: return@withContext null
        val imgObj = obj.optJSONObject("image")
        SeriesIssueItem(
            id = id,
            issueNumber = obj.optString("issue_number").cleanDash() ?: cleanNum,
            title = obj.optString("name").cleanDash(),
            coverDate = formatIsoDate(obj.optString("cover_date").cleanDash()),
            storeDate = formatIsoDate(obj.optString("store_date").cleanDash()),
            coverUrl = (imgObj?.optString("small_url")?.cleanDash()
                ?: imgObj?.optString("thumb_url")?.cleanDash())
                ?.takeIf { it.startsWith("https://", ignoreCase = true) },
            siteUrl = obj.optString("site_detail_url").cleanDash()
                ?.takeIf { it.startsWith("https://", ignoreCase = true) }
        )
    }

    suspend fun loadIssueDetailsWithCharacters(
        issueId: Int,
        fallbackPublisher: String
    ): Result<IssueDetailPayload> = withContext(Dispatchers.IO) {
        if (!hasApiKey()) {
            return@withContext Result.failure(IllegalStateException("COMIC_VINE_API_KEY missing."))
        }

        val url = "https://comicvine.gamespot.com/api/issue/4000-$issueId/".toHttpUrl().newBuilder()
            .addQueryParameter("api_key", apiKey())
            .addQueryParameter("format", "json")
            .addQueryParameter(
                "field_list",
                "id,name,issue_number,cover_date,store_date,image,deck,character_credits,first_appearance_characters,team_credits,site_detail_url"
            )
            .build()
            .toString()

        val root = fetchComicVineJson(url).getOrElse { return@withContext Result.failure(it) }
        val res = root.optJSONObject("results")
            ?: return@withContext Result.failure(IllegalStateException("Issue details not found."))

        val firstAppIds = HashSet<Int>()
        val firstAppArr = res.optJSONArray("first_appearance_characters")
        if (firstAppArr != null) {
            for (i in 0 until firstAppArr.length()) {
                val id = firstAppArr.optJSONObject(i)?.optInt("id", 0) ?: 0
                if (id > 0) firstAppIds.add(id)
            }
        }

        val creditsArr = res.optJSONArray("character_credits") ?: JSONArray()
        val orderedStubs = ArrayList<Triple<Int, String, String?>>(creditsArr.length())
        for (i in 0 until minOf(creditsArr.length(), 60)) {
            val c = creditsArr.optJSONObject(i) ?: continue
            val cid = c.optInt("id", 0)
            val cname = c.optString("name").trim()
            val curl = c.optString("site_detail_url").cleanDash()
            if (cid > 0 && cname.isNotBlank()) {
                orderedStubs.add(Triple(cid, cname, curl))
            }
        }

        // Batch-hydrate character portraits & real names in a single Comic Vine API call!
        val hydratedMap = if (orderedStubs.isNotEmpty()) {
            batchFetchCharacters(orderedStubs.map { it.first })
        } else {
            emptyMap()
        }

        val characterCredits = orderedStubs.mapIndexed { index, (cid, cname, curl) ->
            val hydrated = hydratedMap[cid]
            val isFirstApp = firstAppIds.contains(cid)
            val isLead = !isFirstApp && index < 2 && orderedStubs.size >= 3
            val roleLabel = when {
                isFirstApp -> "FIRST APP"
                isLead -> "MAIN"
                else -> "SUPPORTING"
            }

            val character = hydrated ?: ComicCharacter(
                id = "cv_$cid",
                catalog = CharacterCatalog.COMIC_VINE,
                name = cname,
                subtitle = null,
                imageUrl = null,
                publisher = fallbackPublisher,
                alignment = null,
                firstAppearance = null,
                placeOfBirth = null,
                race = null,
                gender = null,
                occupation = null,
                aliases = emptyList(),
                bio = null,
                favoritesCount = null,
                issueAppearancesCount = null,
                powerStats = null,
                sourceUrl = curl
            )

            IssueCharacterCredit(
                character = character,
                roleLabel = roleLabel,
                isHighlighted = isFirstApp || isLead
            )
        }.sortedByDescending { it.roleLabel == "FIRST APP" }

        val teamsArr = res.optJSONArray("team_credits")
        val teams = buildList {
            if (teamsArr != null) {
                for (i in 0 until teamsArr.length()) {
                    teamsArr.optJSONObject(i)?.optString("name")?.cleanDash()?.let { add(it) }
                }
            }
        }

        val imgObj = res.optJSONObject("image")
        val coverUrl = (imgObj?.optString("medium_url")?.cleanDash()
            ?: imgObj?.optString("small_url")?.cleanDash())
            ?.takeIf { it.startsWith("https://", ignoreCase = true) }

        Result.success(
            IssueDetailPayload(
                issueId = issueId,
                issueNumber = res.optString("issue_number").cleanDash() ?: "?",
                title = res.optString("name").cleanDash(),
                coverDate = formatIsoDate(res.optString("cover_date").cleanDash()),
                storeDate = formatIsoDate(res.optString("store_date").cleanDash()),
                coverUrl = coverUrl,
                deck = res.optString("deck").cleanDash(),
                siteUrl = res.optString("site_detail_url").cleanDash()
                    ?.takeIf { it.startsWith("https://", ignoreCase = true) },
                characters = characterCredits,
                teams = teams
            )
        )
    }

    private fun batchFetchCharacters(ids: List<Int>): Map<Int, ComicCharacter> {
        if (ids.isEmpty()) return emptyMap()
        val filterIds = ids.distinct().take(60).joinToString("|")
        val url = "https://comicvine.gamespot.com/api/characters/".toHttpUrl().newBuilder()
            .addQueryParameter("api_key", apiKey())
            .addQueryParameter("format", "json")
            .addQueryParameter("filter", "id:$filterIds")
            .addQueryParameter("limit", "60")
            .addQueryParameter(
                "field_list",
                "id,name,real_name,aliases,deck,gender,image,publisher,first_appeared_in_issue,count_of_issue_appearances,site_detail_url"
            )
            .build()
            .toString()

        val root = fetchComicVineJson(url).getOrNull() ?: return emptyMap()
        val arr = root.optJSONArray("results") ?: return emptyMap()
        val map = HashMap<Int, ComicCharacter>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optInt("id", 0)
            val name = obj.optString("name").trim()
            if (id <= 0 || name.isBlank()) continue
            val realName = obj.optString("real_name").cleanDash()
            val publisher = obj.optJSONObject("publisher")?.optString("name")?.cleanDash() ?: "Comics"
            val imgObj = obj.optJSONObject("image")
            val rawImg = imgObj?.optString("small_url")?.cleanDash()
                ?: imgObj?.optString("medium_url")?.cleanDash()
                ?: imgObj?.optString("thumb_url")?.cleanDash()
            val imageUrl = rawImg?.takeIf {
                it.startsWith("https://", ignoreCase = true) &&
                    !it.contains("question_mark", ignoreCase = true) &&
                    !it.contains("blank.", ignoreCase = true)
            }
            val firstIssue = obj.optJSONObject("first_appeared_in_issue")?.let { fi ->
                val n = fi.optString("name").cleanDash()
                val num = fi.optString("issue_number").cleanDash()
                when {
                    n != null && num != null -> "$n (#$num)"
                    n != null -> n
                    num != null -> "Issue #$num"
                    else -> null
                }
            }
            val gender = when (obj.optInt("gender", 0)) {
                1 -> "Male"
                2 -> "Female"
                3 -> "Other"
                else -> null
            }
            val aliases = obj.optString("aliases").cleanDash()
                ?.split('\n', '\r')
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() && it != "-" }
                ?.distinct()
                ?: emptyList()
            val appearances = obj.optInt("count_of_issue_appearances", 0).takeIf { it > 0 }
            val siteUrl = obj.optString("site_detail_url").cleanDash()
                ?.takeIf { it.startsWith("https://", ignoreCase = true) }

            map[id] = ComicCharacter(
                id = "cv_$id",
                catalog = CharacterCatalog.COMIC_VINE,
                name = name,
                subtitle = realName?.takeUnless { it.equals(name, ignoreCase = true) },
                imageUrl = imageUrl,
                publisher = publisher,
                alignment = null,
                firstAppearance = firstIssue,
                placeOfBirth = null,
                race = null,
                gender = gender,
                occupation = null,
                aliases = aliases,
                bio = obj.optString("deck").cleanDash(),
                favoritesCount = null,
                issueAppearancesCount = appearances,
                powerStats = null,
                sourceUrl = siteUrl
            )
        }
        return map
    }

    private fun fetchComicVineJson(url: String): Result<JSONObject> {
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
                    429 -> Result.failure(IOException("Comic Vine rate limit reached. Wait a moment and retry."))
                    in 200..299 -> {
                        val text = response.body?.string().orEmpty()
                        if (text.isBlank()) {
                            Result.failure(IOException("Empty response from Comic Vine."))
                        } else {
                            val json = JSONObject(text)
                            val status = json.optInt("status_code", 0)
                            if (status == 1) {
                                Result.success(json)
                            } else {
                                val msg = when (status) {
                                    100 -> "Invalid COMIC_VINE_API_KEY. Check your secret."
                                    107 -> "Comic Vine rate limit reached. Please wait a moment."
                                    else -> json.optString("error", "Comic Vine error ($status).")
                                }
                                Result.failure(IllegalStateException(msg))
                            }
                        }
                    }
                    else -> Result.failure(IOException("Comic Vine returned HTTP ${response.code}."))
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun formatIsoDate(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        val formats = listOf("yyyy-MM-dd", "yyyy-MM")
        val outFull = SimpleDateFormat("MMM d, yyyy", Locale.US)
        val outMonth = SimpleDateFormat("MMM yyyy", Locale.US)
        for ((idx, pattern) in formats.withIndex()) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(trimmed)
            }.getOrNull()
            if (parsed != null) {
                return if (idx == 0) outFull.format(parsed) else outMonth.format(parsed)
            }
        }
        return trimmed
    }

    private fun String.cleanDash(): String? {
        val t = trim()
        return if (t.isEmpty() || t == "-" || t.equals("null", ignoreCase = true) || t == "None") {
            null
        } else {
            t
        }
    }
}
