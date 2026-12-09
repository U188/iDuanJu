package com.iduanju.jiebudiao.debug

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import com.edde746.mpv.GpuVoPolicy
import com.edde746.mpv.MediaCodecQuery
import com.edde746.mpv.MpvEvent
import com.edde746.mpv.MpvPlayer
import com.edde746.mpv.PropertyChange

/**
 * MPV spike lane (debug only). Plays one address through edde746 libmpv with Dolby Vision routed by GpuVoPolicy:
 * P5 without a native P5 decoder -> dolby_vision=0, hwdec=mediacodec-copy, vo=gpu-next (libplacebo applies the RPU).
 * Logs once a second under IDJ-MPV: vo, hwdec, video-params colour, dropped/total frames.
 * Extras: url, headers ("K: V\n" joined), startMs, pauseAtMs (seek there and pause for a screenshot).
 */
class MpvLaneActivity : Activity(), SurfaceHolder.Callback, MpvPlayer.Listener {
    private val worker = HandlerThread("mpv-lane").apply { start() }
    private val h = Handler(worker.looper)
    private var player: MpvPlayer? = null
    private var generation = 0L
    private var t0 = 0L
    @Volatile private var paused = false
    private var winStart: Pair<Int, Int>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(SurfaceView(this).also { it.holder.addCallback(this) })
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val gen = ++generation
        h.post {
            try {
                val p = player ?: start().also { player = it }
                p.attachSurfaces(holder.surface, null, gen, 0L)
            } catch (e: Throwable) { Log.e(TAG, "attach failed", e) }
        }
    }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
    override fun surfaceDestroyed(holder: SurfaceHolder) {}

    private fun start(): MpvPlayer {
        val url = intent.getStringExtra("url") ?: error("no url")
        val headers = intent.getStringExtra("headers").orEmpty()
        val pauseAtMs = intent.getLongExtra("pauseAtMs", 0L)
        // Play 62 s of continuous video before the screenshot frame so the 60 s fps window is real playback.
        val startMs = if (pauseAtMs > 62_000) pauseAtMs - 62_000 else intent.getLongExtra("startMs", 0L)
        val dv = MediaCodecQuery.dvDecoderCandidates
        val nativeP5 = GpuVoPolicy.nativeDvDecoder(dv, 5) != null
        // forceReshape (debug.idj.mpvlane.reshape=1): route as if no native P5 decoder exists, to prove the libplacebo SDR reshape branch.
        val forceReshape = intent.getBooleanExtra("forceReshape", false)
        val routeNative = nativeP5 && !forceReshape
        // The track's DOVI record is only known after open; this lane exists for P5, so route as P5 up front.
        val opts = GpuVoPolicy.dvDecoderOptions("auto", displaySupportsDv = false, doviProfile = 5, nativeP5Decoder = routeNative)
        val reshape = GpuVoPolicy.needsDvReshaping(5, "auto", routeNative, softwareDecode = false)
        val vo = GpuVoPolicy.targetFor(if (reshape) setOf(GpuVoPolicy.REASON_DV_RESHAPE) else emptySet()) ?: "gpu-next"
        Log.i(TAG, "route dvCandidates=${dv.map { it.name }} nativeP5=$nativeP5 forceReshape=$forceReshape dolby_vision=${opts.dolbyVision} reshape=$reshape vo=$vo")
        val p = MpvPlayer.create(this, this, hookTimeoutMillis = 3_000) {
            setLogLevel("v")
            setOption("vo", vo)
            setOption("gpu-context", "android")
            setOption("hwdec", "mediacodec-copy")
            setOption("vd-lavc-o", "dolby_vision=${if (opts.dolbyVision) 1 else 0}")
            setOption("target-colorspace-hint", "no")
            if (headers.isNotBlank()) setOption("http-header-fields", headers.lines().filter { it.isNotBlank() }.joinToString(",") { it.replace(",", "\\,") })
            if (startMs > 0) setOption("start", "%.3f".format(startMs / 1000.0))
        }
        p.command("loadfile", url)
        t0 = System.currentTimeMillis()
        h.postDelayed(::tick, 1_000)
        return p
    }

    private fun tick() {
        val p = player ?: return
        val s = listOf("current-vo", "hwdec-current", "video-params/hw-pixelformat", "video-params/pixelformat", "video-params/colormatrix",
            "video-params/primaries", "video-params/gamma", "video-out-params/primaries", "video-out-params/gamma", "width", "height",
            "container-fps", "estimated-vf-fps", "frame-drop-count", "decoder-frame-drop-count", "estimated-frame-number", "time-pos",
            "paused-for-cache", "cache-buffering-state", "demuxer-cache-duration", "demuxer-cache-idle", "cache-speed",
            "video-params/w", "video-params/h", "dwidth", "dheight")
            .joinToString(" ") { "$it=${runCatching { p.getString(it) }.getOrNull()}" }
        Log.i(TAG, "stat t=${(System.currentTimeMillis() - t0) / 1000}s $s")
        val pauseAt = intent.getLongExtra("pauseAtMs", 0L)
        val pos = p.getDouble("time-pos") ?: 0.0
        if (winStart == null && pos > (pauseAt - 61_000) / 1000.0) winStart = Pair(p.getInt("frame-drop-count") ?: 0, p.getInt("estimated-frame-number") ?: 0)
        if (pauseAt > 0 && !paused && pos >= pauseAt / 1000.0) {
            paused = true
            p.setProperty("pause", true)
            val d = (p.getInt("frame-drop-count") ?: 0) - (winStart?.first ?: 0)
            val t = (p.getInt("estimated-frame-number") ?: 0) - (winStart?.second ?: 0)
            Log.i(TAG, "window60 dropped=$d total=$t fps=${"%.2f".format(t / 60.0)}")
            Log.i(TAG, "paused at ${pauseAt}ms pos=$pos for screenshot")
        }
        h.postDelayed(::tick, 1_000)
    }

    override fun onPropertyChange(change: PropertyChange) {}
    override fun onEvent(event: MpvEvent) {
        if (event is MpvEvent.LogMessage) {
            val l = event.toString()
            if (l.contains("vo/") || l.contains("hwdec") || l.contains("dolby", true) || l.contains("dovi", true) || l.contains("error", true)) Log.i(TAG, "mpv $l")
        } else Log.i(TAG, "event $event")
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        val p = player; player = null
        h.post { runCatching { p?.close() }; worker.quitSafely() }
        super.onDestroy()
    }

    companion object {
        const val TAG = "IDJ-MPV"
        /** Called reflectively from PlayerSession (debug only). */
        @JvmStatic fun launch(ctx: Context, url: String, headers: Map<String, String>, startMs: Long): Boolean {
            if (Build.VERSION.SDK_INT < 25) return false
            val pauseAt = runCatching { sysprop("debug.idj.mpvlane.pause").toLong() }.getOrDefault(0L)
            val forceReshape = sysprop("debug.idj.mpvlane.reshape") == "1"
            ctx.startActivity(Intent(ctx, MpvLaneActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("url", url).putExtra("headers", headers.entries.joinToString("\n") { "${it.key}: ${it.value}" })
                .putExtra("startMs", startMs).putExtra("pauseAtMs", pauseAt).putExtra("forceReshape", forceReshape))
            Log.i(TAG, "launch scheme=${url.substringBefore(':')} headers=${headers.keys} startMs=$startMs pauseAtMs=$pauseAt forceReshape=$forceReshape")
            return true
        }
        @JvmStatic fun sysprop(name: String): String = runCatching {
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, name) as String
        }.getOrDefault("")
    }
}
