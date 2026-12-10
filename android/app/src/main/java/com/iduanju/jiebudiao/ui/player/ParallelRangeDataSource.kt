package com.iduanju.jiebudiao.ui.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.TreeMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

/**
 * Parallel Range fetching for progressive files (plugin-declared `proxy.parallelRange`).
 *
 * Some CDNs throttle a single HTTP connection hard (e.g. anonymous Quark download links at
 * ~0.1 MB/s), which starves a 4K file. This source fetches the requested window in blocks
 * over several connections and hands the reader ordered blocks from a bounded buffer.
 * If the upstream does not honour Range (probe is not 206) it transparently delegates to
 * the regular HTTP data source, so behaviour degrades to the pre-feature path.
 */
internal class ParallelRangeDataSource(
    private val client: OkHttpClient,
    private val headers: Map<String, String>,
    private val connections: Int,
    private val blockBytes: Int,
    private val fallbackFactory: DataSource.Factory,
    private val knownLength: Long? = null,
    private val lengthProbeAttempted: Boolean = false,
) : DataSource {

    class Factory(
        private val client: OkHttpClient,
        private val headers: Map<String, String>,
        private val connections: Int,
        private val blockBytes: Int,
        private val fallbackFactory: DataSource.Factory,
        private val knownLength: Long? = null,
        private val lengthProbeAttempted: Boolean = false,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            ParallelRangeDataSource(client, headers, connections, blockBytes, fallbackFactory, knownLength, lengthProbeAttempted)
    }

    private var listener: TransferListener? = null
    private var delegate: DataSource? = null
    private var spec: DataSpec? = null
    private var uri: Uri? = null

    private val lock = Object()
    private val buffer = TreeMap<Long, ByteArray>()
    private val blockEnds = HashMap<Long, Long>()
    private var bufferedBytes = 0L
    private var inFlightBytes = 0L
    private val workerCount = connections.coerceIn(1, MAX_WORKERS)
    private var executor = Executors.newFixedThreadPool(workerCount) { r ->
        Thread(r, "parallel-range").apply { isDaemon = true }
    }
    private val nextBlock = AtomicLong(0)
    private var endPos = -1L
    private var total = -1L
    private var sendAt = 0L
    private var sendOffset = 0
    private var failure: Throwable? = null
    @Volatile private var closed = false
    /** Distinguishes late network completions from a subsequent open() on this same instance. */
    private var generation = 0L

    /** Total object length discovered by the 0-0 probe, or the fallback HTTP response headers. */
    internal val resourceLength: Long
        get() {
            if (total > 0L) return total
            val response = delegate?.responseHeaders.orEmpty()
            response.entries.firstOrNull { it.key.equals("Content-Range", true) }
                ?.value?.firstOrNull()?.let { value ->
                    Regex("""/(\d+)\s*$""").find(value)?.groupValues?.get(1)?.toLongOrNull()?.let { return it }
                }
            return response.entries.firstOrNull { it.key.equals("Content-Length", true) }
                ?.value?.firstOrNull()?.toLongOrNull() ?: -1L
        }

    /** Total resource size discovered by the Range probe or exposed by the normal HTTP fallback. */
    internal val totalBytes: Long
        get() {
            if (total > 0L) return total
            val h = delegate?.responseHeaders.orEmpty()
            h.entries.firstOrNull { it.key.equals("Content-Range", true) }?.value?.firstOrNull()?.let { value ->
                Regex("""/(\d+)\s*$""").find(value)?.groupValues?.get(1)?.toLongOrNull()?.let { return it }
            }
            return h.entries.firstOrNull { it.key.equals("Content-Length", true) }?.value?.firstOrNull()?.toLongOrNull() ?: -1L
        }

    override fun addTransferListener(transferListener: TransferListener) {
        listener = transferListener
        delegate?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        uri = dataSpec.uri
        val openGeneration: Long
        // 同一实例可能在 close() 后被再次 open（seek 重开），先重置全部状态。
        synchronized(lock) {
            openGeneration = ++generation
            buffer.clear()
            blockEnds.clear()
            bufferedBytes = 0L
            inFlightBytes = 0L
            failure = null
            closed = false
            sendOffset = 0
            total = -1L
            endPos = -1L
            sendAt = dataSpec.position
            nextBlock.set(SharedRangeBlockCache.rangeAt(dataSpec.position, blockBytes, Long.MAX_VALUE)?.start ?: dataSpec.position)
            lock.notifyAll()
        }
        if (executor.isShutdown) {
            executor = Executors.newFixedThreadPool(workerCount) { r ->
                Thread(r, "parallel-range").apply { isDaemon = true }
            }
        }
        // The MPV loopback proxy can share its already completed length probe with this source.
        // Without this hint every seek incurred an avoidable second bytes=0-0 request.
        val probedTotal = knownLength?.takeIf { it > 0L }
            ?: (if (lengthProbeAttempted) null else probeTotal())
            ?: return openDelegate(dataSpec)
        val start = dataSpec.position
        val end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) probedTotal - 1
            else min(probedTotal - 1, dataSpec.position + dataSpec.length - 1)
        if (start > end) throw IOException("Range not satisfiable: $start-$end/$probedTotal")
        synchronized(lock) {
            if (generation != openGeneration || closed) throw IOException("Range source closed during open")
            total = probedTotal
            endPos = end
            sendAt = start
            nextBlock.set(SharedRangeBlockCache.rangeAt(start, blockBytes, end)?.start ?: start)
        }
        listener?.onTransferStart(this, dataSpec, false)
        repeat(workerCount) { spawnWorker(openGeneration) }
        return end - start + 1
    }

    private fun openDelegate(dataSpec: DataSpec): Long {
        val d = fallbackFactory.createDataSource()
        listener?.let { d.addTransferListener(it) }
        delegate = d
        return d.open(dataSpec)
    }

    private fun probeTotal(): Long? {
        val url = uri?.toString() ?: return null
        return SharedRangeBlockCache.probeLength(client, url, headers)
    }

    private fun requestBuilder(url: String, range: String): Request {
        val b = Request.Builder().url(url).header("Range", range)
        for ((k, v) in headers) {
            if (k.equals("range", true)) continue
            b.header(k, v)
        }
        return b.build()
    }

    private fun spawnWorker(workerGeneration: Long) {
        executor.execute {
            while (isCurrent(workerGeneration)) {
                var bs = 0L
                var be = 0L
                synchronized(lock) {
                    while (isCurrent(workerGeneration) && failure == null) {
                        val candidate = nextBlock.get()
                        if (candidate > endPos) return@execute
                        // Small startup ranges reduce first-byte latency; grow ranges as playback advances.
                        val segment = SharedRangeBlockCache.rangeAt(candidate, blockBytes, endPos) ?: return@execute
                        val bsAligned = segment.start
                        val candidateEnd = segment.end
                        val bytesNeeded = candidateEnd - bsAligned + 1
                        val prefetchEnd = min(endPos + 1, sendAt + prefetchWindowBytes())
                        // Always permit the block containing the current read position. For
                        // speculative blocks, keep the complete block inside the byte window.
                        val containsReadPosition = candidate <= sendAt && candidateEnd >= sendAt
                        val withinLookahead = containsReadPosition || candidateEnd < prefetchEnd
                        if (withinLookahead && bufferedBytes + inFlightBytes + bytesNeeded <= MAX_BUFFERED_BYTES) {
                            bs = bsAligned
                            be = candidateEnd
                            nextBlock.set(candidateEnd + 1)
                            inFlightBytes += bytesNeeded
                            break
                        }
                        try { lock.wait() } catch (_: InterruptedException) { return@execute }
                    }
                    if (!isCurrent(workerGeneration) || failure != null) return@execute
                }
                try {
                    val bytes = fetchBlock(bs, be)
                    synchronized(lock) {
                        if (generation != workerGeneration || closed) return@synchronized
                        inFlightBytes -= (be - bs + 1)
                        buffer.remove(bs)?.let { bufferedBytes -= it.size }
                        bufferedBytes += bytes.size
                        buffer[bs] = bytes
                        blockEnds[bs] = be + 1
                        lock.notifyAll()
                    }
                } catch (e: Exception) {
                    synchronized(lock) {
                        if (generation != workerGeneration || closed) return@synchronized
                        inFlightBytes -= (be - bs + 1)
                        if (failure == null) failure = e
                        lock.notifyAll()
                    }
                    return@execute
                }
            }
        }
    }

    private fun fetchBlock(start: Long, end: Long): ByteArray {
        var last: Exception = IOException("range fetch failed")
        repeat(2) {
            try {
                return SharedRangeBlockCache.get(client, uri.toString(), headers, start, end)
            } catch (e: Exception) {
                last = e
            }
        }
        throw last
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        delegate?.let { return it.read(buffer, offset, length) }
        if (length == 0) return 0
        val sp = spec ?: return C.RESULT_END_OF_INPUT
        val taken: Int = synchronized(lock) {
            val cachedEntry = { this.buffer.floorEntry(sendAt)?.takeIf { sendAt < (blockEnds[it.key] ?: Long.MIN_VALUE) } }
            while (cachedEntry() == null && failure == null && !closed) {
                if (sendAt > endPos) return C.RESULT_END_OF_INPUT
                try { lock.wait() } catch (_: InterruptedException) { Thread.currentThread().interrupt(); throw IOException("interrupted") }
            }
            // 已缓冲的块优先于后续块的失败：先把手头这块喂完，缺块时才抛错。
            val entry = cachedEntry()
            val chunk = entry?.value
            if (chunk == null || entry == null) {
                failure?.let { throw IOException(it) }
                return C.RESULT_END_OF_INPUT
            }
            val chunkStart = entry.key
            val chunkOffset = (sendAt - chunkStart).toInt()
            val available = chunk.size - chunkOffset
            val take = min(length, available)
            System.arraycopy(chunk, chunkOffset, buffer, offset, take)
            sendAt += take
            if (sendAt >= (blockEnds[chunkStart] ?: Long.MAX_VALUE)) {
                this.buffer.remove(chunkStart)
                bufferedBytes -= chunk.size
                blockEnds.remove(chunkStart)
                lock.notifyAll()
            }
            take
        }
        // 监听器回调放到锁外，避免与上层（如 CacheDataSource）的锁顺序交叉。
        listener?.onBytesTransferred(this, sp, false, taken)
        return taken
    }

    override fun getUri(): Uri? = delegate?.uri ?: uri

    override fun getResponseHeaders(): Map<String, List<String>> = delegate?.responseHeaders ?: emptyMap()

    private fun isCurrent(workerGeneration: Long): Boolean = synchronized(lock) {
        generation == workerGeneration && !closed
    }

    override fun close() {
        synchronized(lock) {
            generation++
            closed = true
            buffer.clear(); blockEnds.clear(); bufferedBytes = 0L
            lock.notifyAll()
        }
        executor.shutdownNow()
        delegate?.close()
        delegate = null
        spec?.let { listener?.onTransferEnd(this, it, false) }
    }

    private companion object {
        // Inspired by VIP模板.py: bounded lookahead, not connections × a fixed large block.
        const val MAX_BUFFERED_BYTES = 16L * 1024 * 1024
        const val MAX_WORKERS = 16

        fun prefetchWindowBytes(): Long = 4L * 1024 * 1024
    }
}
