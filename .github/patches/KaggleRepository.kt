package com.leafai.leafdeck.data

import okhttp3.Credentials
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class KaggleRepository(private val storage: SecureStorage) {
    private fun api(): KaggleApi {
        val auth = Interceptor { chain ->
            val request = chain.request().newBuilder().apply {
                val token = storage.token()?.trim()
                val (username, key) = storage.credentials()
                when {
                    !token.isNullOrBlank() -> header("Authorization", "Bearer $token")
                    !username.isNullOrBlank() && !key.isNullOrBlank() ->
                        header("Authorization", Credentials.basic(username.trim(), key.trim()))
                }
            }.build()
            chain.proceed(request)
        }
        val client = OkHttpClient.Builder()
            .addInterceptor(auth)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        return Retrofit.Builder()
            .baseUrl("https://www.kaggle.com/api/v1/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(KaggleApi::class.java)
    }

    private fun <T> requireSuccess(response: retrofit2.Response<T>): T {
        if (!response.isSuccessful) {
            val details = response.errorBody()?.string()?.take(1200)
            val suffix = if (details.isNullOrBlank()) response.message() else details
            error("Kaggle returned HTTP ${response.code()}: $suffix")
        }
        return response.body() ?: error("Kaggle returned an empty response.")
    }

    suspend fun testConnection(): Result<String> = runCatching {
        require(storage.hasCredentials()) { "Add Kaggle credentials first." }
        val response = api().listDatasets(page = 1, pageSize = 1)
        requireSuccess(response)
        "Connection successful. Kaggle accepted your credentials."
    }

    suspend fun kernels(): Result<String> = runCatching {
        val response = api().listKernels(page = 1, pageSize = 20)
        requireSuccess(response).string()
    }

    suspend fun datasets(): Result<String> = runCatching {
        val response = api().listDatasets(page = 1, pageSize = 20)
        requireSuccess(response).string()
    }
}
