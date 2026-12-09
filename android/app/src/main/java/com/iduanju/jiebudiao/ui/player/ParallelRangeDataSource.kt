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
) : DataSource {

    class Factory(
        private val client: OkHttpClient,
        private val headers: Map<String, String>,
        private val connections: Int,
        private val blockBytes: Int,
        private val fallbackFactory: DataSource.Factory,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            ParallelRangeDataSource(client, headers, connections, blockBytes, fallbackFactory)
    }

    private var listener: TransferListener? = null
    private var delegate: DataSource? = null
    private var spec: DataSpec? = null
    private var uri: Uri? = null

    private val lock = Object()
    private val buffer = TreeMap<Long, ByteArray>()
    private var executor = Executors.newFixedThreadPool(connections.coerceAtLeast(1)) { r ->
        Thread(r, "parallel-range").apply { isDaemon = true }
    }
    private val nextBlock = AtomicLong(0)
    private var endPos = -1L
    private var total = -1L
    private var sendAt = 0L
    private var sendOffset = 0
    private var failure: Throwable? = null
    @Volatile private var closed = false

    override fun addTransferListener(transferListener: TransferListener) {
        listener = transferListener
        delegate?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        uri = dataSpec.uri
        // 同一实例可能在 close() 后被再次 open（seek 重开），先重置全部状态。
        synchronized(lock) {
            buffer.clear()
            failure = null
            closed = false
            sendOffset = 0
            lock.notifyAll()
        }
        if (executor.isShutdown) {
            executor = Executors.newFixedThreadPool(connections.coerceAtLeast(1)) { r ->
                Thread(r, "parallel-range").apply { isDaemon = true }
            }
        }
        val block = blockBytes.coerceIn(64 * 1024, 4 * 1024 * 1024)
        val probedTotal = probeTotal() ?: return openDelegate(dataSpec)
        total = probedTotal
        val start = dataSpec.position
        val end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) probedTotal - 1
            else min(probedTotal - 1, dataSpec.position + dataSpec.length - 1)
        if (start > end) throw IOException("Range not satisfiable: $start-$end/$probedTotal")
        endPos = end
        sendAt = start
        nextBlock.set(start)
        listener?.onTransferStart(this, dataSpec, false)
        repeat(connections.coerceAtLeast(1)) { spawnWorker(block) }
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
        val req = requestBuilder(url, "bytes=0-0")
        return try {
            client.newCall(req).execute().use { resp ->
                if (resp.code != 206) return null
                val cr = resp.header("Content-Range") ?: return null
                Regex("""/(\d+)\s*$""").find(cr)?.groupValues?.get(1)?.toLongOrNull()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun requestBuilder(url: String, range: String): Request {
        val b = Request.Builder().url(url).header("Range", range)
        for ((k, v) in headers) {
            if (k.equals("range", true)) continue
            b.header(k, v)
        }
        return b.build()
    }

    private fun spawnWorker(block: Int) {
        executor.execute {
            while (!closed) {
                synchronized(lock) {
                    while (buffer.size >= connections * 2 && !closed && failure == null) {
                        try { lock.wait() } catch (_: InterruptedException) { return@execute }
                    }
                    if (closed || failure != null) return@execute
                }
                val bs = nextBlock.getAndAdd(block.toLong())
                if (bs > endPos) return@execute
                val be = min(endPos, bs + block - 1)
                try {
                    val bytes = fetchBlock(bs, be)
                    synchronized(lock) {
                        buffer[bs] = bytes
                        lock.notifyAll()
                    }
                } catch (e: Exception) {
                    synchronized(lock) {
                        if (failure == null) failure = e
                        lock.notifyAll()
                    }
                    return@execute
                }
            }
        }
    }

    private fun fetchBlock(start: Long, end: Long): ByteArray {
        val expected = (end - start + 1).toInt()
        var last: Exception = IOException("range fetch failed")
        repeat(2) {
            try {
                val req = requestBuilder(uri.toString(), "bytes=$start-$end")
                client.newCall(req).execute().use { resp ->
                    if (resp.code != 206) throw IOException("upstream HTTP ${resp.code}")
                    val bytes = resp.body?.bytes() ?: throw IOException("empty range response")
                    if (bytes.size != expected) throw IOException("range length mismatch ${bytes.size} != $expected")
                    return bytes
                }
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
            while (!this.buffer.containsKey(sendAt) && failure == null && !closed) {
                if (sendAt > endPos) return C.RESULT_END_OF_INPUT
                try { lock.wait() } catch (_: InterruptedException) { Thread.currentThread().interrupt(); throw IOException("interrupted") }
            }
            // 已缓冲的块优先于后续块的失败：先把手头这块喂完，缺块时才抛错。
            val chunk = this.buffer[sendAt]
            if (chunk == null) {
                failure?.let { throw IOException(it) }
                return C.RESULT_END_OF_INPUT
            }
            val available = chunk.size - sendOffset
            val take = min(length, available)
            System.arraycopy(chunk, sendOffset, buffer, offset, take)
            sendOffset += take
            if (sendOffset >= chunk.size) {
                this.buffer.remove(sendAt)
                sendAt += blockBytes.coerceIn(64 * 1024, 4 * 1024 * 1024).toLong()
                sendOffset = 0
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

    override fun close() {
        closed = true
        synchronized(lock) { lock.notifyAll() }
        executor.shutdownNow()
        delegate?.close()
        delegate = null
        spec?.let { listener?.onTransferEnd(this, it, false) }
    }
}
