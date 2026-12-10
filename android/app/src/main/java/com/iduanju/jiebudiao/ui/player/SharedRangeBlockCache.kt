package com.iduanju.jiebudiao.ui.player

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.security.MessageDigest
import java.util.LinkedHashMap
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask

/** Bounded process-wide LRU cache for exact ranges, shared by demand reads and MPV warm-up. */
internal object SharedRangeBlockCache {
    data class ByteRange(val start: Long, val end: Long)
    private data class Key(val url: String, val headerHash: String, val start: Long, val end: Long)

    private const val MAX_CACHE_BYTES = 16L * 1024 * 1024
    // Only warm the first startup block. A sequential 4 MiB speculative download can hold the
    // single warmer for many RTTs, compete with mpv's opening reads, and warm work already passed
    // after an immediate seek. The demand reader expands the cache along its actual read window.
    private const val WARM_BYTES = 64L * 1024
    private const val STARTUP_CHUNK_END = 16L * 1024 * 1024
    private const val MEDIUM_CHUNK_END = 64L * 1024 * 1024
    private const val LARGE_CHUNK_BYTES = 512 * 1024L
    private const val LENGTH_TTL_MS = 5 * 60 * 1000L
    private val lock = Any()
    private var cacheBytes = 0L
    private val cache = LinkedHashMap<Key, ByteArray>(32, 0.75f, true)
    private val inFlight = HashMap<Key, FutureTask<ByteArray>>()
    private data class LengthKey(val url: String, val headerHash: String)
    private data class LengthEntry(val length: Long, val atMs: Long, val headers: Map<String, List<String>>)
    private data class ProbeResult(val length: Long, val headers: Map<String, List<String>>)
    private val lengths = HashMap<LengthKey, LengthEntry>()
    private val lengthInFlight = HashMap<LengthKey, FutureTask<ProbeResult?>>()
    private val warmer = Executors.newSingleThreadExecutor { r ->
        Thread(r, "range-warm").apply { isDaemon = true }
    }

    /** Stable absolute byte grid shared by warm-up, normal reads and arbitrary seek ranges. */
    fun rangeAt(position: Long, configuredBlockBytes: Int, resourceEnd: Long, startupStart: Long = 16L * 1024 * 1024, mediumStart: Long = 64L * 1024 * 1024): ByteRange? {
        if (position < 0L || position > resourceEnd) return null
        val (base, step) = when {
            position < startupStart -> 0L to (64L * 1024)
            position < mediumStart -> startupStart to (128L * 1024)
            else -> mediumStart to maxOf(LARGE_CHUNK_BYTES, configuredBlockBytes.coerceIn(64 * 1024, 4 * 1024 * 1024).toLong())
        }
        val start = base + ((position - base) / step) * step
        return ByteRange(start, minOf(resourceEnd, start + step - 1))
    }

    internal fun forwardBufferedStart(playheadMs: Long, endMs: Long, durationMs: Long): Long {
        val end = endMs.coerceAtLeast(0L).let { if (durationMs > 0L) it.coerceAtMost(durationMs) else it }
        return playheadMs.coerceAtLeast(0L).coerceAtMost(end)
    }

    /** Exact duplicate requests, including warm-up and playback reads, share one upstream fetch. */
    fun get(client: OkHttpClient, url: String, headers: Map<String, String>, start: Long, end: Long): ByteArray {
        val key = Key(url, headerHash(headers), start, end)
        var owner = false
        val task = synchronized(lock) {
            cache[key]?.let { return it }
            inFlight[key] ?: FutureTask<ByteArray> { fetch(client, url, headers, start, end) }
                .also { inFlight[key] = it; owner = true }
        }
        if (owner) {
            task.run()
            runCatching { task.get() }.getOrNull()?.let { bytes -> synchronized(lock) {
                cache[key] = bytes
                cacheBytes += bytes.size
                evictLocked()
            } }
            synchronized(lock) { inFlight.remove(key, task) }
        }
        return try {
            task.get()
        } catch (e: java.util.concurrent.ExecutionException) {
            val cause = e.cause ?: e
            if (cause is IOException) throw cause
            throw IOException("shared range fetch failed", cause)
        }
    }

    /** Reuse the object length across MPV's repeated local-proxy opens after a seek. */
    fun probeLength(client: OkHttpClient, url: String, headers: Map<String, String>): Long? {
        val key = LengthKey(url, headerHash(headers))
        val now = System.currentTimeMillis()
        var owner = false
        val task = synchronized(lock) {
            lengths[key]?.takeIf { now - it.atMs < LENGTH_TTL_MS }?.let { return it.length }
            lengths.remove(key)
            lengthInFlight[key] ?: FutureTask<ProbeResult?> {
                val request = Request.Builder().url(url).header("Range", "bytes=0-0").apply {
                    headers.forEach { (name, value) -> if (!name.equals("range", true)) header(name, value) }
                }.build()
                client.newCall(request).execute().use { response ->
                    if (response.code != 206) return@FutureTask null
                    val contentRange = response.header("Content-Range") ?: return@FutureTask null
                    val length = Regex("""/(\d+)\s*$""").find(contentRange)?.groupValues?.get(1)?.toLongOrNull()
                    length?.let { ProbeResult(it, response.headers.toMultimap()) }
                }
            }.also { lengthInFlight[key] = it; owner = true }
        }
        if (owner) {
            task.run()
            val result = runCatching { task.get() }.getOrNull()
            synchronized(lock) {
                if (result != null && result.length > 0L) lengths[key] = LengthEntry(result.length, now, result.headers)
                lengthInFlight.remove(key, task)
            }
        }
        return runCatching { task.get()?.length }.getOrNull()
    }

    fun responseHeaders(url: String, headers: Map<String, String>): Map<String, List<String>> = synchronized(lock) {
        lengths[LengthKey(url, headerHash(headers))]?.headers.orEmpty()
    }

    /** Best-effort async first-block warm-up; it never blocks proxy creation or MPV load. */
    fun warm(client: OkHttpClient, url: String, headers: Map<String, String>, blockBytes: Int) {
        warmer.execute {
        val size = runCatching { probeLength(client, url, headers) }.getOrNull() ?: return@execute
            val warmEnd = minOf(size, WARM_BYTES)
            var start = 0L
            while (start < warmEnd) {
                val range = rangeAt(start, blockBytes, warmEnd - 1) ?: break
                // One low-priority speculative fetch at a time. The demand path is never queued
                // behind a burst of warm jobs; an overlapping demand read joins only this block.
                if (runCatching { get(client, url, headers, range.start, range.end) }.isFailure) break
                start = range.end + 1
            }
        }
    }

    private fun fetch(client: OkHttpClient, url: String, headers: Map<String, String>, start: Long, end: Long): ByteArray {
        val request = Request.Builder().url(url).header("Range", "bytes=$start-$end").apply {
            headers.forEach { (name, value) -> if (!name.equals("range", true)) header(name, value) }
        }.build()
        client.newCall(request).execute().use { response ->
            if (response.code != 206) throw IOException("upstream HTTP ${response.code} for range $start-$end")
            val bytes = response.body?.bytes() ?: throw IOException("empty range response")
            val expected = (end - start + 1).toInt()
            if (bytes.size != expected) throw IOException("range length mismatch ${bytes.size} != $expected")
            return bytes
        }
    }

    private fun headerHash(headers: Map<String, String>): String {
        val canonical = headers.entries.sortedBy { it.key.lowercase() }
            .joinToString("\n") { "${it.key.lowercase()}:${it.value}" }
        return MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }
    }

    private fun evictLocked() {
        val iterator = cache.entries.iterator()
        while (cacheBytes > MAX_CACHE_BYTES && iterator.hasNext()) {
            val entry = iterator.next()
            cacheBytes -= entry.value.size
            iterator.remove()
        }
    }
}
