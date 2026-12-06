package com.example.data

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import retrofit2.http.Url
import java.util.concurrent.TimeUnit

interface GcdApiService {
    @GET
    suspend fun getJson(
        @Url url: String,
        @Query("format") format: String = "json",
        @Header("Accept") accept: String = "application/json"
    ): Response<ResponseBody>

    @GET
    suspend fun getHtml(
        @Url url: String,
        @Header("Accept") accept: String = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
    ): Response<ResponseBody>
}

object GcdApiFactory {
    const val BASE_URL = "https://www.comics.org/api/"
    const val ALLOWED_HOST = "www.comics.org"
    const val SITE_BASE_URL = "https://www.comics.org"

    fun isSafeGcdUrl(rawUrl: String): Boolean {
        val parsed = rawUrl.toHttpUrlOrNull() ?: return false
        return parsed.scheme == "https" &&
            (parsed.host.equals(ALLOWED_HOST, ignoreCase = true) ||
                parsed.host.equals("comics.org", ignoreCase = true))
    }

    fun createService(): GcdApiService {
        val client = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) IssueSpin/1.0"
                    )
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .build()
                chain.proceed(request)
            }
            .build()

        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .build()
            .create(GcdApiService::class.java)
    }
}
