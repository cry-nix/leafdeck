package com.leafai.leafdeck.data

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotebookStoreTest {
    @Test
    fun notebookRoundTripsAsStandardIpynb() {
        val original = DeckNotebook(
            title = "Model experiment",
            cells = listOf(
                NotebookCell(type = "code", source = "x = 2\nprint(x)"),
                NotebookCell(type = "markdown", source = "# Results\nA short note.")
            )
        )

        val encoded = encodeNotebookIpynb(original)
        val root = JsonParser.parseString(encoded).asJsonObject
        assertEquals(4, root.get("nbformat").asInt)
        assertEquals(2, root.getAsJsonArray("cells").size())

        val restored = decodeNotebookIpynb(encoded, "Model experiment.ipynb")
        assertEquals("Model experiment", restored.title)
        assertEquals(2, restored.cells.size)
        assertEquals("code", restored.cells[0].type)
        assertEquals("x = 2\nprint(x)", restored.cells[0].source)
        assertEquals("markdown", restored.cells[1].type)
        assertEquals("# Results\nA short note.", restored.cells[1].source)
    }

    @Test
    fun importedNotebookMustContainCells() {
        val result = runCatching { decodeNotebookIpynb("{\"nbformat\":4}", "invalid.ipynb") }
        assertTrue(result.isFailure)
    }
}
