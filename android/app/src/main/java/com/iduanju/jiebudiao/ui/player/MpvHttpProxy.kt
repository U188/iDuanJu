package com.iduanju.jiebudiao.ui.player

import android.util.Log
import okhttp3.Request
import java.io.BufferedReader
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
) : AutoCloseable {
    private val client = PlayerHttp.client(lan, target)
    private val headers = PlayerHttp.safe(headers)
    private val token = UUID.randomUUID().toString().replace("-", "")
    private val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "mpv-proxy").apply { isDaemon = true } }
    @Volatile private var closed = false

    val url: String = "http://127.0.0.1:${server.localPort}/$token"

    init {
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
        val req = Request.Builder().url(target).apply {
            headers.forEach { (k, v) -> header(k, v) }
            range?.let { header("Range", it) }
            if (method == "HEAD") head()
        }.build()
        client.newCall(req).execute().use { resp ->
            val sb = StringBuilder("HTTP/1.1 ${resp.code} ${resp.message.ifBlank { "OK" }}\r\n")
            for (name in listOf("Content-Type", "Content-Length", "Content-Range", "Accept-Ranges", "Last-Modified", "ETag")) {
                resp.header(name)?.let { sb.append(name).append(": ").append(it).append("\r\n") }
            }
            sb.append("Connection: close\r\n\r\n")
            out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
            if (method != "HEAD") resp.body?.byteStream()?.use { it.copyTo(out, 64 * 1024) }
            out.flush()
        }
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
