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
                val token = storage.token()
                val (username, key) = storage.credentials()
                when {
                    !token.isNullOrBlank() -> header("Authorization", "Bearer $token")
                    !username.isNullOrBlank() && !key.isNullOrBlank() -> header("Authorization", Credentials.basic(username, key))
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
            .build().create(KaggleApi::class.java)
    }

    suspend fun testConnection(): Result<String> = runCatching {
        require(storage.hasCredentials()) { "Add Kaggle credentials first." }
        val response = api().listKernels(pageSize = 1)
        if (response.isSuccessful) "Connection successful" else error("Kaggle returned HTTP ${response.code()}: ${response.message()}")
    }

    suspend fun kernels(): Result<String> = runCatching {
        val response = api().listKernels()
        if (!response.isSuccessful) error("HTTP ${response.code()}")
        response.body()?.string().orEmpty()
    }

    suspend fun datasets(): Result<String> = runCatching {
        val response = api().listDatasets()
        if (!response.isSuccessful) error("HTTP ${response.code()}")
        response.body()?.string().orEmpty()
    }
}
