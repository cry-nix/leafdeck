package com.leafai.leafdeck.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.util.UUID

private val Context.ledgerStore by preferencesDataStore("leaf_deck_quota")

class QuotaLedger(private val context: Context) {
    private val capKey = longPreferencesKey("weekly_cap_minutes")
    private val entriesKey = stringPreferencesKey("entries")

    suspend fun setWeeklyCapHours(hours: Int) {
        context.ledgerStore.edit { it[capKey] = hours.coerceIn(1, 200) * 60L }
    }

    suspend fun weeklyCapMinutes(): Long = context.ledgerStore.data.first()[capKey] ?: 1800L

    suspend fun recordRun(kernel: String, accelerator: String, startedAt: Long, endedAt: Long? = null): String {
        val id = UUID.randomUUID().toString()
        val line = listOf(id, kernel, accelerator, startedAt.toString(), endedAt?.toString().orEmpty()).joinToString("|")
        context.ledgerStore.edit { prefs ->
            val old = prefs[entriesKey].orEmpty().lines().filter { it.isNotBlank() }
            prefs[entriesKey] = (old + line).takeLast(250).joinToString("\n")
        }
        return id
    }

    suspend fun finishRun(id: String, endedAt: Long = System.currentTimeMillis()) {
        context.ledgerStore.edit { prefs ->
            prefs[entriesKey] = prefs[entriesKey].orEmpty().lines().map { line ->
                val parts = line.split('|')
                if (parts.firstOrNull() == id && parts.size == 5) parts.dropLast(1).plus(endedAt.toString()).joinToString("|") else line
            }.joinToString("\n")
        }
    }

    suspend fun usedMinutesSince(weekStart: Long): Long {
        val lines = context.ledgerStore.data.first()[entriesKey].orEmpty().lines()
        return lines.sumOf { line ->
            val p = line.split('|')
            if (p.size != 5) 0L else {
                val start = p[3].toLongOrNull() ?: 0L
                val end = p[4].toLongOrNull() ?: System.currentTimeMillis()
                ((end - maxOf(start, weekStart)).coerceAtLeast(0) / 60_000L)
            }
        }
    }
}
