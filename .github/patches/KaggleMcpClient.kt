package com.leafai.leafdeck.data

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class KaggleOutputFile(val name: String, val url: String)
data class KaggleSessionOutput(val log: String, val files: List<KaggleOutputFile>)

class KaggleMcpClient(private val storage: SecureStorage) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()
    private var nextId = 1
    private var sessionId: String? = null
    private var initialized = false

    private fun bearer(): String = storage.token()?.trim()
        ?.takeIf { it.isNotBlank() }
        ?: error("Kaggle MCP requires a KGAT access token. Add your Kaggle API token.")

    private fun parseResponse(raw: String): JsonObject {
        val jsonLine = raw.lineSequence().filter { it.startsWith("data:") }
            .map { it.removePrefix("data:").trim() }.lastOrNull()
        val payload = jsonLine ?: raw.trim()
        return JsonParser.parseString(payload).asJsonObject
    }

    private suspend fun rpc(method: String, params: JsonObject): JsonObject = withContext(Dispatchers.IO) {
        val id = nextId++
        val body = JsonObject().apply {
            addProperty("jsonrpc", "2.0")
            addProperty("id", id)
            addProperty("method", method)
            add("params", params)
        }
        val request = Request.Builder()
            .url("https://www.kaggle.com/mcp")
            .header("Authorization", "Bearer ${bearer()}")
            .header("Accept", "application/json, text/event-stream")
            .apply { sessionId?.let { header("MCP-Session-Id", it) } }
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            response.header("MCP-Session-Id")?.let { sessionId = it }
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("Kaggle MCP HTTP ${response.code}: ${text.take(700)}")
            val envelope = parseResponse(text)
            envelope.getAsJsonObject("error")?.let { error(it.toString()) }
            envelope.getAsJsonObject("result") ?: error("Kaggle MCP returned no result.")
        }
    }

    private suspend fun ensureInitialized() {
        if (initialized) return
        rpc("initialize", JsonObject().apply {
            addProperty("protocolVersion", "2025-03-26")
            add("capabilities", JsonObject())
            add("clientInfo", JsonObject().apply {
                addProperty("name", "Leaf Deck Android")
                addProperty("version", "0.3.0")
            })
        })
        val notification = JsonObject().apply {
            addProperty("jsonrpc", "2.0")
            addProperty("method", "notifications/initialized")
        }
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("https://www.kaggle.com/mcp")
                .header("Authorization", "Bearer ${bearer()}")
                .header("Accept", "application/json, text/event-stream")
                .apply { sessionId?.let { header("MCP-Session-Id", it) } }
                .post(notification.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("Kaggle MCP initialization failed: HTTP ${response.code}")
            }
        }
        initialized = true
    }

    suspend fun callTool(name: String, request: JsonObject): JsonObject {
        ensureInitialized()
        val args = JsonObject().apply { add("request", request) }
        val result = rpc("tools/call", JsonObject().apply {
            addProperty("name", name)
            add("arguments", args)
        })
        if (result.get("isError")?.asBoolean == true) error(result.getAsJsonArray("content")?.toString() ?: "Kaggle tool failed.")
        return result
    }

    suspend fun getNotebook(owner: String, slug: String): DeckNotebook {
        val result = callTool("get_notebook_info", JsonObject().apply {
            addProperty("user_name", owner)
            addProperty("kernel_slug", slug)
        })
        val content = result.getAsJsonArray("content")?.firstOrNull()?.asJsonObject?.get("text")?.asString
            ?: error("Kaggle returned no notebook content.")
        val payload = JsonParser.parseString(content).asJsonObject
        val metadata = payload.getAsJsonObject("metadata") ?: payload
        val blob = payload.getAsJsonObject("blob")
        val source = blob?.get("source")?.asString
            ?: payload.get("source")?.asString
            ?: error("Kaggle response did not contain notebook source.")
        val title = metadata.get("title")?.takeIf { !it.isJsonNull }?.asString ?: slug
        val notebook = runCatching { decodeNotebookIpynb(source, title) }.getOrElse {
            val lang = blob?.get("language")?.asString ?: "python"
            DeckNotebook(title = title, cells = listOf(NotebookCell(source = source)), kaggleRef = "$owner/$slug")
        }
        return notebook.copy(kaggleRef = "$owner/$slug")
    }

    suspend fun sessionOutput(owner: String, slug: String): KaggleSessionOutput {
        val result = callTool("list_notebook_session_output", JsonObject().apply {
            addProperty("user_name", owner)
            addProperty("kernel_slug", slug)
            addProperty("page_size", 100)
        })
        val content = result.getAsJsonArray("content")?.firstOrNull()?.asJsonObject?.get("text")?.asString
            ?: error("Kaggle returned no session output.")
        val data = JsonParser.parseString(content).asJsonObject
        val files = data.getAsJsonArray("files")?.map { raw ->
            val item = raw.asJsonObject
            KaggleOutputFile(item.get("file_name")?.asString.orEmpty(), item.get("url")?.asString.orEmpty())
        }.orEmpty()
        return KaggleSessionOutput(data.get("log")?.takeIf { !it.isJsonNull }?.asString.orEmpty(), files)
    }

    suspend fun createInteractiveSession(owner: String, slug: String, machine: String): String {
        val result = callTool("create_notebook_session", JsonObject().apply {
            addProperty("slug", "$owner/$slug")
            addProperty("language", "python")
            addProperty("kernel_type", "notebook")
            addProperty("docker_image", "")
            addProperty("machine_shape", machine.ifBlank { "None" })
            addProperty("enable_internet", true)
        })
        return result.toString()
    }
}
