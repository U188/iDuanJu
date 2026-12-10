package com.iduanju.jiebudiao.ui.player

import android.util.Log
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import okhttp3.Request
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Loopback proxy for the MPV route: mpv talks plain HTTP/1.1 to 127.0.0.1, we fetch upstream with the same OkHttp
 * client / headers as ExoPlayer (HTTP/2, media guard, LAN binding). Serves exactly one target; Range is forwarded.
 */
internal class MpvHttpProxy(
    private val target: String,
    headers: Map<String, String>,
    lan: Boolean,
    private val parallelConnections: Int,
    private val parallelBlockBytes: Int,
) : AutoCloseable {
    private val headers = PlayerHttp.safe(headers)
    private val client = PlayerHttp.rangeClient(lan, target, parallelConnections)
    private val httpFactory = PlayerSources.http(this.headers, lan, target)
    private val token = UUID.randomUUID().toString().replace("-", "")
    private val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "mpv-proxy").apply { isDaemon = true } }
    @Volatile private var closed = false

    val url: String = "http://127.0.0.1:${server.localPort}/$token"

    init {
        // Best-effort async warm-up; demand reads reuse these exact cached Range blocks.
        if (parallelConnections > 1 && parallelBlockBytes > 0) {
            SharedRangeBlockCache.warm(client, target, this.headers, parallelBlockBytes)
        }
        pool.execute {
            while (!closed) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                pool.execute { runCatching { serve(s) }.onFailure { if (!closed) Log.d(TAG, "conn: ${it.message}") }; runCatching { s.close() } }
            }
        }
    }

    private fun serve(s: Socket) {
        s.soTimeout = 30_000
        val input = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.ISO_8859_1))
        val line = input.readLine() ?: return
        val parts = line.split(' ')
        val out = s.getOutputStream()
        if (parts.size < 2 || parts[1].trimStart('/').substringBefore('?') != token) {
            out.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return
        }
        val method = parts[0]
        var range: String? = null
        while (true) {
            val h = input.readLine() ?: break
            if (h.isEmpty()) break
            val i = h.indexOf(':')
            if (i > 0 && h.substring(0, i).trim().equals("range", true)) range = h.substring(i + 1).trim()
        }
        if (method == "HEAD" || parallelConnections <= 1) {
            serveDirect(method, range, out)
        } else {
            serveRange(range, out)
        }
    }

    /** The request exposed to mpv can now use the plugin's declared N-way Range parallelism. */
    private fun serveRange(range: String?, out: java.io.OutputStream) {
        val requestStarted = android.os.SystemClock.elapsedRealtime()
        val parsed = parseRange(range) ?: if (range == null) Range(0L, C.LENGTH_UNSET.toLong()) else {
            serveDirect("GET", range, out); return
        }
        val probeStarted = android.os.SystemClock.elapsedRealtime()
        val knownLength = SharedRangeBlockCache.probeLength(client, target, headers)
        val probeMs = android.os.SystemClock.elapsedRealtime() - probeStarted
        // Without a validated 206 + Content-Range length, do not synthesize a partial
        // response from the DataSource fallback: forward the request and upstream status/headers.
        if (knownLength == null) {
            serveDirect("GET", range, out)
            return
        }
        val source = ParallelRangeDataSource(
            client = client,
            headers = headers,
            connections = parallelConnections.coerceIn(2, 16),
            blockBytes = parallelBlockBytes,
            fallbackFactory = httpFactory,
            // A seek makes mpv reopen the loopback URL. Reuse the proxy's shared
            // length probe instead of adding another CDN RTT inside open().
            knownLength = knownLength,
            lengthProbeAttempted = false,
        )
        val spec = DataSpec.Builder().setUri(target).setPosition(parsed.start)
            .apply { if (parsed.length != C.LENGTH_UNSET.toLong()) setLength(parsed.length) }
            .build()
        try {
            val opened = try {
                source.open(spec)
            } catch (e: IOException) {
                if (parsed.start >= knownLength) {
                    out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$knownLength\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }
                throw e
            }
            val openMs = android.os.SystemClock.elapsedRealtime() - requestStarted
            val total = source.resourceLength
            val upstreamHeaders = source.responseHeaders.ifEmpty {
                SharedRangeBlockCache.responseHeaders(target, headers)
            }
            val start = parsed.start
            val end = if (opened >= 0L) start + opened - 1 else -1L
            // Any Range request must be answered with 206, including bytes=0-.
            val partial = range != null
            val code = if (partial) 206 else 200
            val length = opened.takeIf { it >= 0L } ?: -1L
            val h = buildString {
                append("HTTP/1.1 $code ${if (code == 206) "Partial Content" else "OK"}\r\n")
                append("Content-Type: ${upstreamHeaders.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value?.firstOrNull() ?: "application/octet-stream"}\r\n")
                if (length >= 0) append("Content-Length: $length\r\n")
                if (total > 0L && end >= start) append("Content-Range: bytes $start-$end/$total\r\n")
                append("Accept-Ranges: bytes\r\nConnection: close\r\n\r\n")
            }
            out.write(h.toByteArray(Charsets.ISO_8859_1)); out.flush()
            var firstByteMs = -1L
            var sentBytes = 0L
            if (length >= 0L) {
                val buffer = ByteArray(64 * 1024)
                var remain = length
                while (remain > 0L) {
                    val n = source.read(buffer, 0, minOf(buffer.size.toLong(), remain).toInt())
                    if (n < 0) break
                    if (n == 0) continue
                    if (firstByteMs < 0L) firstByteMs = android.os.SystemClock.elapsedRealtime() - requestStarted
                    out.write(buffer, 0, n); remain -= n
                    sentBytes += n
                }
            } else {
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = source.read(buffer, 0, buffer.size)
                    if (n < 0) break
                    if (n > 0) {
                        if (firstByteMs < 0L) firstByteMs = android.os.SystemClock.elapsedRealtime() - requestStarted
                        out.write(buffer, 0, n); sentBytes += n
                    }
                }
            }
            out.flush()
            Log.i(TAG, "range start=${parsed.start} length=$length probeMs=$probeMs openMs=$openMs firstByteMs=$firstByteMs sent=$sentBytes elapsedMs=${android.os.SystemClock.elapsedRealtime() - requestStarted}")
        } finally { runCatching { source.close() } }
    }

    private fun serveDirect(method: String, range: String?, out: java.io.OutputStream) {
        val req = Request.Builder().url(target).apply {
            headers.forEach { (k, v) -> header(k, v) }
            range?.let { header("Range", it) }
            if (method == "HEAD") head()
        }.build()
        client.newCall(req).execute().use { resp ->
            // HEAD has no body, but its Content-Length describes the GET representation.
            val bodyLength = resp.header("Content-Length")?.toLongOrNull()
                ?: if (method == "HEAD") -1L else resp.body?.contentLength() ?: -1L
            val sb = StringBuilder("HTTP/1.1 ${resp.code} ${resp.message.ifBlank { "OK" }}\r\n")
            for (name in listOf("Content-Type", "Content-Range", "Accept-Ranges", "Last-Modified", "ETag")) {
                resp.header(name)?.let { sb.append(name).append(": ").append(it).append("\r\n") }
            }
            if (bodyLength >= 0) sb.append("Content-Length: ").append(bodyLength).append("\r\n")
            sb.append("Connection: close\r\n\r\n")
            out.write(sb.toString().toByteArray(Charsets.ISO_8859_1)); out.flush()
            if (method != "HEAD") resp.body?.byteStream()?.use { it.copyTo(out, 64 * 1024) }
            out.flush()
        }
    }

    private data class Range(val start: Long, val length: Long)

    private fun parseRange(value: String?): Range? {
        if (value == null) return Range(0L, C.LENGTH_UNSET.toLong())
        val match = Regex("bytes=(\\d+)-(\\d*)", RegexOption.IGNORE_CASE).matchEntire(value.trim()) ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val endText = match.groupValues[2]
        val length = if (endText.isEmpty()) C.LENGTH_UNSET.toLong() else {
            val end = endText.toLongOrNull() ?: return null
            if (end < start) return null
            end - start + 1
        }
        return Range(start, length)
    }

    override fun close() {
        closed = true
        runCatching { server.close() }
        pool.shutdownNow()
    }

    companion object {
        private const val TAG = "MpvHttpProxy"
        /** Progressive http(s) only: HLS playlists carry relative URIs the proxy would break. */
        fun eligible(url: String, hls: Boolean, live: Boolean): Boolean =
            !hls && !live && (url.startsWith("http://", true) || url.startsWith("https://", true))
    }
}
