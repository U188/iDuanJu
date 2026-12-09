package com.iduanju.jiebudiao.ui.player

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

/** In-process progress hand-off from the MPV page back to the PlayerSession that launched it. */
object MpvProgressBus {
    /** (token, posMs, durMs, final) */
    @Volatile var sink: ((Long, Long, Long, Boolean) -> Unit)? = null
    internal fun post(token: Long, pos: Long, dur: Long, final: Boolean) {
        runCatching { sink?.invoke(token, pos, dur, final) }.onFailure { Log.w(MpvPlayerActivity.TAG, "progress sink failed", it) }
    }
}

/**
 * MPV playback page (GPL-3.0 libmpv). Routed from PlayerSession only when SDK >= 25 and either the device has a native
 * Dolby Vision P5 decoder or the user enabled 实验性 MPV 播放器. Dolby Vision route chosen by GpuVoPolicy.
 */
class MpvPlayerActivity : Activity(), SurfaceHolder.Callback, MpvPlayer.Listener {
    private val worker = HandlerThread("mpv-player").apply { start() }
    private val h = Handler(worker.looper)
    private var player: MpvPlayer? = null
    private var generation = 0L
    private var token = 0L
    @Volatile private var lastPos = 0L
    @Volatile private var lastDur = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        token = intent.getLongExtra(EXTRA_TOKEN, 0L)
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
        val url = intent.getStringExtra(EXTRA_URL) ?: error("no url")
        val headers = intent.getStringExtra(EXTRA_HEADERS).orEmpty()
        val startMs = intent.getLongExtra(EXTRA_START_MS, 0L)
        val nativeP5 = hasNativeP5()
        val opts = GpuVoPolicy.dvDecoderOptions("auto", displaySupportsDv = false, doviProfile = 5, nativeP5Decoder = nativeP5)
        val reshape = GpuVoPolicy.needsDvReshaping(5, "auto", nativeP5, softwareDecode = false)
        val vo = GpuVoPolicy.targetFor(if (reshape) setOf(GpuVoPolicy.REASON_DV_RESHAPE) else emptySet()) ?: "gpu-next"
        Log.i(TAG, "route nativeP5=$nativeP5 dolby_vision=${opts.dolbyVision} reshape=$reshape vo=$vo")
        val p = MpvPlayer.create(this, this, hookTimeoutMillis = 3_000) {
            setOption("vo", vo)
            setOption("gpu-context", "android")
            setOption("hwdec", "mediacodec-copy")
            setOption("vd-lavc-o", "dolby_vision=${if (opts.dolbyVision) 1 else 0}")
            setOption("target-colorspace-hint", "no")
            if (headers.isNotBlank()) setOption("http-header-fields", headers.lines().filter { it.isNotBlank() }.joinToString(",") { it.replace(",", "\\,") })
            if (startMs > 0) setOption("start", "%.3f".format(startMs / 1000.0))
        }
        p.command("loadfile", url)
        h.postDelayed(::tick, PROGRESS_MS)
        return p
    }

    private fun sample() {
        val p = player ?: return
        p.getDouble("time-pos")?.let { lastPos = (it * 1000).toLong() }
        p.getDouble("duration")?.let { lastDur = (it * 1000).toLong() }
    }

    private fun tick() {
        sample()
        if (lastPos > 0L) MpvProgressBus.post(token, lastPos, lastDur, final = false)
        h.postDelayed(::tick, PROGRESS_MS)
    }

    override fun onPause() {
        super.onPause()
        h.post { sample(); if (lastPos > 0L) MpvProgressBus.post(token, lastPos, lastDur, final = false) }
    }

    override fun onPropertyChange(change: PropertyChange) {}
    override fun onEvent(event: MpvEvent) {
        if (event is MpvEvent.LogMessage) {
            val l = event.toString()
            if (l.contains("error", true)) Log.w(TAG, "mpv $l")
        }
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        val p = player; player = null
        h.post {
            runCatching { p?.getDouble("time-pos")?.let { lastPos = (it * 1000).toLong() } }
            MpvProgressBus.post(token, lastPos, lastDur, final = true)
            runCatching { p?.close() }
            worker.quitSafely()
        }
        super.onDestroy()
    }

    companion object {
        const val TAG = "IDJ-MPV"
        private const val PROGRESS_MS = 5_000L
        private const val EXTRA_URL = "url"
        private const val EXTRA_HEADERS = "headers"
        private const val EXTRA_START_MS = "startMs"
        private const val EXTRA_TOKEN = "token"

        fun hasNativeP5(): Boolean = runCatching { GpuVoPolicy.nativeDvDecoder(MediaCodecQuery.dvDecoderCandidates, 5) != null }.getOrDefault(false)

        /** True when this device should play through MPV: native DV P5 decoder, or user opted in. */
        /** Opt-in only until the MPV page has controls (seek bar, settings) and stalls are fixed; native DV P5 auto-route disabled. */
        fun eligible(experimentalOptIn: Boolean): Boolean = Build.VERSION.SDK_INT >= 25 && experimentalOptIn

        fun launch(ctx: Context, url: String, headers: Map<String, String>, startMs: Long, token: Long) {
            ctx.startActivity(Intent(ctx, MpvPlayerActivity::class.java)
                .apply { if (ctx !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_HEADERS, headers.entries.joinToString("\n") { "${it.key}: ${it.value}" })
                .putExtra(EXTRA_START_MS, startMs)
                .putExtra(EXTRA_TOKEN, token))
        }
    }
}
