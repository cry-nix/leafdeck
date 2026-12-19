package com.leafai.leafdeck.domain

data class KaggleKernel(
    val ref: String,
    val title: String,
    val language: String = "Python",
    val status: String = "Unknown",
    val lastRun: String = "—",
    val accelerator: String = "Not reported"
)

data class KaggleDataset(val ref: String, val title: String, val creator: String = "")

data class QuotaEntry(
    val id: Long = System.currentTimeMillis(),
    val kernelRef: String,
    val accelerator: String,
    val startedAt: Long,
    val endedAt: Long? = null
) {
    val elapsedMillis: Long get() = ((endedAt ?: System.currentTimeMillis()) - startedAt).coerceAtLeast(0)
}

enum class DeckTab(val label: String) { Dashboard("Home"), Notebooks("Notebooks"), Jobs("Jobs"), Datasets("Data"), Quota("Compute") }
