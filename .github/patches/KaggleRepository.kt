package com.leafai.leafdeck.data

import okhttp3.Credentials
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

data class KagglePushResult(val ref: String, val version: String, val url: String)

class KaggleRepository(private val storage: SecureStorage) {
    private val mcp by lazy { KaggleMcpClient(storage) }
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

    suspend fun pushNotebook(notebook: DeckNotebook, ownerInput: String, accelerator: String): Result<KagglePushResult> = runCatching {
        require(storage.hasCredentials()) { "Connect your Kaggle account first." }
        val owner = ownerInput.trim()
        require(owner.matches(Regex("[A-Za-z0-9_-]{2,50}"))) { "Enter a valid Kaggle username." }
        val title = notebook.title.trim()
        require(title.length >= 5) { "Kaggle notebook titles must contain at least 5 characters." }
        val slug = title.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(50)
        require(slug.isNotBlank()) { "Choose a notebook title containing letters or numbers." }

        val request = JsonObject().apply {
            addProperty("slug", "$owner/$slug")
            addProperty("newTitle", title)
            addProperty("text", encodeNotebookIpynb(notebook))
            addProperty("language", "python")
            addProperty("kernelType", "notebook")
            addProperty("isPrivate", true)
            addProperty("enableGpu", accelerator.startsWith("Nvidia"))
            addProperty("enableTpu", accelerator.startsWith("Tpu"))
            addProperty("enableInternet", true)
            if (accelerator.isNotBlank()) addProperty("machineShape", accelerator)
            add("datasetDataSources", com.google.gson.JsonArray())
            add("competitionDataSources", com.google.gson.JsonArray())
            add("kernelDataSources", com.google.gson.JsonArray())
            add("modelDataSources", com.google.gson.JsonArray())
            add("categoryIds", com.google.gson.JsonArray())
        }
        val response = api().pushKernel(request)
        val body = requireSuccess(response).string()
        val json = JsonParser.parseString(body).asJsonObject
        val error = json.get("error")?.takeIf { !it.isJsonNull }?.asString
        require(error.isNullOrBlank()) { "Kaggle rejected the notebook: $error" }
        val version = json.get("versionNumber")?.takeIf { !it.isJsonNull }?.asString
            ?: json.get("versionNumber")?.takeIf { !it.isJsonNull }?.asInt?.toString()
            ?: "submitted"
        val url = json.get("url")?.takeIf { !it.isJsonNull }?.asString
            ?: "https://www.kaggle.com/code/$owner/$slug"
        KagglePushResult("$owner/$slug", version, url)
    }

    suspend fun kernelStatus(ref: String): Result<String> = runCatching {
        val parts = ref.split("/")
        require(parts.size == 2) { "Notebook reference must look like owner/notebook-slug." }
        val response = api().kernelStatus(parts[0], parts[1])
        requireSuccess(response).string()
    }

    suspend fun pullNotebook(ref: String): Result<DeckNotebook> = runCatching {
        val parts = ref.trim().split("/")
        require(parts.size == 2) { "Notebook reference must be owner/slug." }
        mcp.getNotebook(parts[0], parts[1])
    }

    suspend fun notebookSessionOutput(ref: String): Result<KaggleSessionOutput> = runCatching {
        val parts = ref.trim().split("/")
        require(parts.size == 2) { "Notebook reference must be owner/slug." }
        mcp.sessionOutput(parts[0], parts[1])
    }

    suspend fun startInteractiveSession(ref: String, machine: String): Result<String> = runCatching {
        val parts = ref.trim().split("/")
        require(parts.size == 2) { "Notebook reference must be owner/slug." }
        mcp.createInteractiveSession(parts[0], parts[1], machine)
    }

    suspend fun datasets(): Result<String> = runCatching {
        val response = api().listDatasets(page = 1, pageSize = 20)
        requireSuccess(response).string()
    }
}

