package com.iduanju.jiebudiao.ui.player

import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SharedRangeBlockCacheTest {
    @Test
    fun repeatedLengthProbesReuseTheValidatedRangeMetadata() {
        val server = ServerSocket(0)
        val requestCount = AtomicInteger()
        val body = ByteArray(256) { (it and 0xff).toByte() }
        val thread = Thread {
            repeat(1) {
                server.accept().use { socket ->
                    handle(socket, body)
                    requestCount.incrementAndGet()
                }
            }
        }.apply { isDaemon = true; start() }
        val client = OkHttpClient()
        val url = "http://127.0.0.1:${server.localPort}/length?cache-test=${System.nanoTime()}"
        try {
            assertEquals(body.size.toLong(), SharedRangeBlockCache.probeLength(client, url, emptyMap()))
            assertEquals(body.size.toLong(), SharedRangeBlockCache.probeLength(client, url, emptyMap()))
            assertEquals("video/test", SharedRangeBlockCache.responseHeaders(url, emptyMap())["Content-Type"]?.firstOrNull())
            thread.join(1_000)
            assertEquals("cached length must avoid a second CDN RTT", 1, requestCount.get())
        } finally {
            server.close()
            thread.join(1_000)
        }
    }

    @Test
    fun concurrentAndRepeatedExactRangesShareOneFetch() {
        val server = ServerSocket(0)
        val requestCount = AtomicInteger()
        val accepted = CountDownLatch(1)
        val body = ByteArray(256) { (it and 0xff).toByte() }
        val thread = Thread {
            server.accept().use { socket ->
                handle(socket, body)
                requestCount.incrementAndGet()
                accepted.countDown()
            }
        }.apply { isDaemon = true; start() }
        val client = OkHttpClient()
        val url = "http://127.0.0.1:${server.localPort}/resource?cache-test=${System.nanoTime()}"
        val headers = mapOf("Authorization" to "test-secret")
        try {
            val results = arrayOfNulls<ByteArray>(2)
            val gate = CountDownLatch(1)
            val done = CountDownLatch(2)
            repeat(2) { index ->
                Thread {
                    gate.await()
                    results[index] = SharedRangeBlockCache.get(client, url, headers, 0, body.lastIndex.toLong())
                    done.countDown()
                }.apply { isDaemon = true; start() }
            }
            gate.countDown()
            check(done.await(5, TimeUnit.SECONDS)) { "range callers timed out" }
            check(accepted.await(5, TimeUnit.SECONDS)) { "upstream was not called" }
            assertArrayEquals(body, results[0])
            assertArrayEquals(body, results[1])
            assertArrayEquals(body, SharedRangeBlockCache.get(client, url, headers, 0, body.lastIndex.toLong()))
            assertEquals(1, requestCount.get())
        } finally {
            server.close()
            thread.join(1_000)
        }
    }

    private fun handle(socket: Socket, bytes: ByteArray) {
        val input = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.ISO_8859_1))
        var range = ""
        while (true) {
            val line = input.readLine() ?: break
            if (line.isEmpty()) break
            if (line.startsWith("Range:", true)) range = line.substringAfter(':').trim()
        }
        val match = Regex("bytes=(\\d+)-(\\d+)").matchEntire(range) ?: error("unexpected range $range")
        val start = match.groupValues[1].toInt()
        val end = match.groupValues[2].toInt()
        val payload = bytes.copyOfRange(start, end + 1)
        val output = socket.getOutputStream()
        output.write("HTTP/1.1 206 Partial Content\r\nContent-Type: video/test\r\nContent-Length: ${payload.size}\r\nContent-Range: bytes $start-$end/${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
        output.write(payload)
        output.flush()
    }
}
