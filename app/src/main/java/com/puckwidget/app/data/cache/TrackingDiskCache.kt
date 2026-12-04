package com.puckwidget.app.data.cache

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Lightweight 15 MB gzip disk LRU cache for immutable finished-game tracking payloads
 * (NHL 10Hz sprite replays, Liiga shotmaps, EHL Wisehockey shots) so re-opening or replaying
 * a goal is instant and avoids repeated network fetches.
 */
class TrackingDiskCache(
    context: Context,
    private val maxBytes: Long = 15L * 1024L * 1024L
) {
    private val cacheDir: File = File(context.cacheDir, "tracking_cache").apply { mkdirs() }

    suspend fun get(key: String): String? = withContext(Dispatchers.IO) {
        val file = fileFor(key)
        if (!file.exists() || file.length() == 0L) return@withContext null
        runCatching {
            file.setLastModified(System.currentTimeMillis())
            GZIPInputStream(file.inputStream().buffered()).bufferedReader(Charsets.UTF_8).use {
                it.readText()
            }
        }.getOrNull()
    }

    suspend fun put(key: String, rawJson: String) = withContext(Dispatchers.IO) {
        if (rawJson.isBlank()) return@withContext
        runCatching {
            val file = fileFor(key)
            GZIPOutputStream(file.outputStream().buffered()).bufferedWriter(Charsets.UTF_8).use {
                it.write(rawJson)
            }
            evictIfNeeded()
        }
    }

    private fun evictIfNeeded() {
        val files = cacheDir.listFiles()?.toList().orEmpty()
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        val oldestFirst = files.sortedBy { it.lastModified() }
        for (f in oldestFirst) {
            if (total <= maxBytes) break
            val len = f.length()
            if (f.delete()) {
                total -= len
            }
        }
    }

    private fun fileFor(key: String): File {
        val safe = key.lowercase().replace(Regex("[^a-z0-9._-]"), "_")
        return File(cacheDir, "$safe.json.gz")
    }
}
