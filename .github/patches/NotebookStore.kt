package com.leafai.leafdeck.data

import android.content.Context
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.util.UUID

data class NotebookCell(
    val id: String = UUID.randomUUID().toString(),
    val type: String = "code",
    val source: String = "",
    val output: String = ""
)

data class DeckNotebook(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Untitled notebook",
    val cells: List<NotebookCell> = listOf(NotebookCell(source = "import numpy as np\nprint('Hello from Leaf Deck')")),
    val kaggleRef: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

class NotebookStore(context: Context) {
    private val directory = File(context.filesDir, "notebooks").apply { mkdirs() }
    private val gson = GsonBuilder().setPrettyPrinting().create()

    fun list(): List<DeckNotebook> = directory.listFiles { file -> file.extension == "json" }
        ?.mapNotNull { file -> runCatching { gson.fromJson(file.readText(), DeckNotebook::class.java) }.getOrNull() }
        ?.sortedByDescending { it.updatedAt } ?: emptyList()

    fun load(id: String): DeckNotebook? = runCatching {
        File(directory, "$id.json").takeIf { it.exists() }?.readText()?.let {
            gson.fromJson(it, DeckNotebook::class.java)
        }
    }.getOrNull()

    fun save(notebook: DeckNotebook): DeckNotebook {
        val updated = notebook.copy(updatedAt = System.currentTimeMillis())
        File(directory, "${updated.id}.json").writeText(gson.toJson(updated))
        return updated
    }

    fun delete(id: String) { File(directory, "$id.json").delete() }

    fun toIpynb(notebook: DeckNotebook): String = encodeNotebookIpynb(notebook)

    fun fromIpynb(json: String, fallbackTitle: String): DeckNotebook = decodeNotebookIpynb(json, fallbackTitle)
}
fun decodeNotebookIpynb(json: String, fallbackTitle: String): DeckNotebook {

        val root = JsonParser.parseString(json).asJsonObject
        require(root.has("cells")) { "This file is not a valid Jupyter notebook." }
        val cells = root.getAsJsonArray("cells").map { raw ->
            val item = raw.asJsonObject
            val rawSource = item.get("source")
            val source = when {
                rawSource == null -> ""
                rawSource.isJsonArray -> rawSource.asJsonArray.joinToString("") { it.asString }
                else -> rawSource.asString
            }
            val outputText = item.getAsJsonArray("outputs")?.joinToString("\\n") { outputRaw ->
                val output = outputRaw.asJsonObject
                val type = output.get("output_type")?.asString.orEmpty()
                when (type) {
                    "stream" -> output.get("text")?.let { value ->
                        if (value.isJsonArray) value.asJsonArray.joinToString("") { it.asString } else value.asString
                    }.orEmpty()
                    "error" -> {
                        val traceback = output.getAsJsonArray("traceback")
                        traceback?.joinToString("\\n") { it.asString }
                            ?: "${output.get("ename")?.asString.orEmpty()}: ${output.get("evalue")?.asString.orEmpty()}"
                    }
                    else -> {
                        val data = output.getAsJsonObject("data")
                        val plain = data?.get("text/plain")
                        when {
                            plain == null -> ""
                            plain.isJsonArray -> plain.asJsonArray.joinToString("") { it.asString }
                            else -> plain.asString
                        }
                    }
                }
            }.orEmpty()
            NotebookCell(
                type = if (item.get("cell_type")?.asString == "markdown") "markdown" else "code",
                source = source,
                output = outputText
            )
        }
        return DeckNotebook(title = fallbackTitle.removeSuffix(".ipynb"), cells = cells.ifEmpty { listOf(NotebookCell()) })
    
}


fun encodeNotebookIpynb(notebook: DeckNotebook): String {
    val gson = GsonBuilder().setPrettyPrinting().create()
    val root = JsonObject()
    root.addProperty("nbformat", 4)
    root.addProperty("nbformat_minor", 5)
    val metadata = JsonObject()
    metadata.add("kernelspec", JsonObject().apply {
        addProperty("display_name", "Python 3")
        addProperty("language", "python")
        addProperty("name", "python3")
    })
    metadata.add("language_info", JsonObject().apply { addProperty("name", "python") })
    root.add("metadata", metadata)
    val cells = JsonArray()
    notebook.cells.forEach { cell ->
        val item = JsonObject()
        item.addProperty("cell_type", if (cell.type == "markdown") "markdown" else "code")
        item.add("metadata", JsonObject())
        val source = JsonArray()
        cell.source.split(Regex("(?<=\\n)")).forEach { source.add(it) }
        item.add("source", source)
        if (cell.type == "code") {
            val outputs = JsonArray()
            if (cell.output.isNotBlank()) {
                val output = JsonObject()
                output.addProperty("output_type", "stream")
                output.addProperty("name", "stdout")
                val textLines = JsonArray()
                cell.output.split(Regex("(?<=\\n)")).forEach { textLines.add(it) }
                output.add("text", textLines)
                outputs.add(output)
            }
            item.addProperty("execution_count", if (cell.output.isBlank()) null as Int? else 1)
            item.add("outputs", outputs)
        }
        cells.add(item)
    }
    root.add("cells", cells)
    return gson.toJson(root)
}
