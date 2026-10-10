package com.slotremind.app.api

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.create

/**
 * Builds the API the way docs/app-android.md §2 describes: OkHttp with [AuthInterceptor] first, then any other
 * interceptor (the Debug fake server), and Retrofit with `ApiJson` as the converter.
 */
object ApiClientFactory {
    private val json = "application/json".toMediaType()

    /**
     * @param baseUrl `API_BASE_URL`, e.g. `https://api.slotremind.com/v1`; a trailing slash is added for Retrofit.
     * @param auth the interceptor that attaches the token and reports 401s.
     * @param interceptors what runs after it, in order; a fake server that answers instead of the network goes here.
     */
    fun make(baseUrl: String, auth: AuthInterceptor, interceptors: List<Interceptor> = emptyList()): SlotRemindApi {
        val client = OkHttpClient.Builder()
            .addInterceptor(auth)
            .apply { interceptors.forEach { addInterceptor(it) } }
            .build()
        return make(baseUrl, client)
    }

    fun make(baseUrl: String, client: OkHttpClient): SlotRemindApi =
        Retrofit.Builder()
            .baseUrl(baseUrl.trimEnd('/') + "/")
            .client(client)
            .addConverterFactory(ApiJson.asConverterFactory(json))
            .build()
            .create()
}
