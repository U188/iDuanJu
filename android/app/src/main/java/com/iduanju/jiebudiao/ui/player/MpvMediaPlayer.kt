package com.iduanju.jiebudiao.ui.player

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import com.edde746.mpv.GpuVoPolicy
import com.edde746.mpv.MediaCodecQuery
import com.edde746.mpv.MpvEvent
import com.edde746.mpv.MpvPlayer
import com.edde746.mpv.PropertyChange
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * libmpv (GPL-3.0) behind the media3 Player interface, so PlayerView / seek bar / gestures / PlayerSession listeners
 * work unchanged. Start playback with [load]; track selection is not offered (commands not advertised).
 */
@OptIn(UnstableApi::class)
class MpvMediaPlayer(private val ctx: Context) : SimpleBasePlayer(Looper.getMainLooper()), MpvPlayer.Listener {
    private val worker = HandlerThread("mpv-player").apply { start() }
    private val h = Handler(worker.looper)
    private val main = Handler(Looper.getMainLooper())
    private var mpv: MpvPlayer? = null
    private var generation = 0L
    @Volatile private var surface: Surface? = null
    private var textureView: TextureView? = null
    private var released = false

    // snapshot written on the mpv worker, read on main
    @Volatile private var loaded = false
    @Volatile private var playWhenReady = true
    @Volatile private var posMs = 0L
    @Volatile private var durMs = C.TIME_UNSET
    @Volatile private var cacheSec = 0.0
    @Volatile private var waitingCache = false
    @Volatile private var seeking = false
    @Volatile private var eof = false
    @Volatile private var width = 0
    @Volatile private var height = 0
    @Volatile private var speed = 1f
    private var firstFrameSent = false
    private var newFrame = false
    private var lastDiag = 0L

    override fun getState(): State {
        val cmds = Player.Commands.Builder().addAll(
            COMMAND_PLAY_PAUSE, COMMAND_PREPARE, COMMAND_STOP, COMMAND_RELEASE, COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            COMMAND_SEEK_TO_DEFAULT_POSITION, COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD, COMMAND_SET_SPEED_AND_PITCH,
            COMMAND_SET_VIDEO_SURFACE, COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_TIMELINE,
        ).build()
        val b = State.Builder().setAvailableCommands(cmds)
            .setPlayWhenReady(playWhenReady, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackParameters(PlaybackParameters(speed))
        if (!loaded) return b.setPlaybackState(STATE_IDLE).build()
        val state = when {
            eof -> STATE_ENDED
            waitingCache || seeking || width == 0 -> STATE_BUFFERING
            else -> STATE_READY
        }
        val item = MediaItemData.Builder("mpv").setIsSeekable(true)
            .setDurationUs(if (durMs > 0) durMs * 1000 else C.TIME_UNSET).build()
        return b.setPlaylist(listOf(item)).setPlaybackState(state)
            .setIsLoading(waitingCache)
            .setContentPositionMs { posMs }
            .setContentBufferedPositionMs { posMs + (cacheSec * 1000).toLong() }
            .setVideoSize(if (width > 0) VideoSize(width, height) else VideoSize.UNKNOWN)
            .setNewlyRenderedFirstFrame(newFrame)
            .build()
    }

    /** loadfile waiting for the first surface; touched only on the mpv worker thread. */
    private var pendingLoad: (() -> Unit)? = null

    /** Replaces setMediaSource for the MPV route. */
    fun load(url: String, headers: Map<String, String>, startMs: Long) {
        loaded = true; eof = false; width = 0; height = 0; posMs = startMs.coerceAtLeast(0L); firstFrameSent = false
        h.post {
            val p = mpv ?: create().also { mpv = it }
            surface?.let { p.attachSurfaces(it, null, ++generation, 0L) }
            if (headers.isNotEmpty()) p.setProperty("http-header-fields", headers.entries.joinToString(",") { "${it.key}: ${it.value}".replace(",", "\\,") })
            p.setProperty("start", if (startMs > 0) "%.3f".format(startMs / 1000.0) else "none")
            p.setProperty("pause", !playWhenReady)
            val go: () -> Unit = { p.command("loadfile", url); Log.i(TAG, "load startMs=$startMs headers=${headers.keys} surface=${surface != null}") }
            if (surface != null) go() else {
                // Without a surface the decoder initialises against NULL and only recovers on a later vid reinit (~15 s).
                pendingLoad = go
                h.postDelayed({ pendingLoad?.let { pendingLoad = null; Log.w(TAG, "no surface after 1.5s, loading anyway"); it() } }, 1_500)
            }
        }
        invalidateState()
    }

    private fun create(): MpvPlayer {
        val nativeP5 = hasNativeP5()
        val opts = GpuVoPolicy.dvDecoderOptions("auto", displaySupportsDv = false, doviProfile = 5, nativeP5Decoder = nativeP5)
        val reshape = GpuVoPolicy.needsDvReshaping(5, "auto", nativeP5, softwareDecode = false)
        val vo = GpuVoPolicy.targetFor(if (reshape) setOf(GpuVoPolicy.REASON_DV_RESHAPE) else emptySet()) ?: "gpu-next"
        Log.i(TAG, "route nativeP5=$nativeP5 dolby_vision=${opts.dolbyVision} reshape=$reshape vo=$vo")
        val p = MpvPlayer.create(ctx, this, hookTimeoutMillis = 3_000) {
            setOption("vo", vo)
            setOption("gpu-context", "android")
            setOption("hwdec", "mediacodec-copy")
            setOption("vd-lavc-o", "dolby_vision=${if (opts.dolbyVision) 1 else 0}")
            setOption("target-colorspace-hint", "no")
            setOption("hr-seek", "no") // resume at the keyframe before startAt: on slow lines exact seek costs ~4 s of download+decode
            setOption("keep-open", "yes") // stay on the last frame at EOF so eof-reached is observable
        }
        h.postDelayed(::poll, POLL_MS)
        return p
    }

    private fun poll() {
        val p = mpv ?: return
        runCatching {
            p.getDouble("time-pos")?.let { if (!seeking) posMs = (it * 1000).toLong() }
            p.getDouble("duration")?.let { durMs = (it * 1000).toLong() }
            cacheSec = p.getDouble("demuxer-cache-duration") ?: 0.0
            waitingCache = p.getFlag("paused-for-cache") == true
            eof = p.getFlag("eof-reached") == true
            val w = p.getInt("video-params/w") ?: 0; val hh = p.getInt("video-params/h") ?: 0
            if (w > 0 && hh > 0) { width = w; height = hh }
            val now = System.currentTimeMillis()
            if (now - lastDiag >= 1_000) {
                lastDiag = now
                Log.i(TAG, "diag pos=${posMs / 1000.0} cache=${"%.1f".format(cacheSec)}s waitCache=$waitingCache " +
                    "drop=${p.getInt("frame-drop-count")} decDrop=${p.getInt("decoder-frame-drop-count")} " +
                    "speed=${p.getString("cache-speed")} ${width}x$height " +
                    "hwdec=${p.getString("hwdec-current")} idle=${p.getFlag("core-idle")} pause=${p.getFlag("pause")} seeking=${p.getFlag("seeking")} pwr=$playWhenReady")
            }
        }
        main.post {
            if (released) return@post
            if (!firstFrameSent && width > 0) {
                // SimpleBasePlayer turns a one-shot newlyRenderedFirstFrame into Listener.onRenderedFirstFrame.
                firstFrameSent = true; newFrame = true; invalidateState(); newFrame = false
            } else invalidateState()
        }
        h.postDelayed(::poll, POLL_MS)
    }


    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        this.playWhenReady = playWhenReady
        h.post { mpv?.setProperty("pause", !playWhenReady) }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val target = positionMs.coerceAtLeast(0L)
        posMs = target; seeking = true; eof = false
        h.post {
            mpv?.command("seek", "%.3f".format(target / 1000.0), "absolute")
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        speed = playbackParameters.speed
        h.post { mpv?.setProperty("speed", playbackParameters.speed.toDouble()) }
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> = Futures.immediateVoidFuture()

    override fun handleStop(): ListenableFuture<*> {
        loaded = false
        h.post { mpv?.command("stop") }
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        released = true
        detachTexture()
        h.removeCallbacksAndMessages(null)
        val p = mpv; mpv = null
        h.post { runCatching { p?.close() }; worker.quitSafely() }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        mediaItems.firstOrNull()?.localConfiguration?.uri?.toString()?.let { load(it, emptyMap(), startPositionMs.coerceAtLeast(0L)) }
        return Futures.immediateVoidFuture()
    }

    // ── video output ─────────────────────────────────────────────────────────────────────────────────────

    override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> {
        when (videoOutput) {
            is TextureView -> attachTexture(videoOutput)
            is SurfaceView -> setSurface(videoOutput.holder.surface)
            is SurfaceHolder -> setSurface(videoOutput.surface)
            is Surface -> setSurface(videoOutput)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> {
        if (videoOutput == null || videoOutput === textureView) detachTexture()
        setSurface(null)
        return Futures.immediateVoidFuture()
    }

    private val textureListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, hh: Int) = setSurface(Surface(st))
        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, hh: Int) {}
        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { setSurface(null); return true }
        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
    }

    private fun attachTexture(tv: TextureView) {
        if (tv === textureView) return
        detachTexture()
        textureView = tv
        tv.surfaceTextureListener = textureListener
        tv.surfaceTexture?.let { setSurface(Surface(it)) }
    }

    private fun detachTexture() {
        textureView?.let { if (it.surfaceTextureListener === textureListener) it.surfaceTextureListener = null }
        textureView = null
    }

    private fun setSurface(s: Surface?) {
        val old = surface
        surface = s
        val gen = ++generation
        h.post {
            val p = mpv ?: return@post
            runCatching { if (s != null) p.attachSurfaces(s, null, gen, 0L) else p.setProperty("vid", "no") }
                .onFailure { Log.w(TAG, "surface attach failed", it) }
            if (s != null) p.setProperty("vid", "auto")
            if (s != null) pendingLoad?.let { pendingLoad = null; it() }
            if (old != null && old !== s) old.release()
        }
    }

    // ── mpv callbacks (mpv thread) ──────────────────────────────────────────────────────────────────────

    override fun onPropertyChange(change: PropertyChange) {}
    override fun onEvent(event: MpvEvent) {
        when {
            event is MpvEvent.PlaybackRestart -> seeking = false
            event is MpvEvent.LogMessage -> { val l = event.toString(); if (l.contains("error", true)) Log.w(TAG, "mpv $l") }
        }
    }

    companion object {
        const val TAG = "IDJ-MPV"
        private const val POLL_MS = 250L
        fun hasNativeP5(): Boolean = runCatching { GpuVoPolicy.nativeDvDecoder(MediaCodecQuery.dvDecoderCandidates, 5) != null }.getOrDefault(false)

        /** Opt-in only until stalls are fixed and verified on device; native DV P5 auto-route disabled. */
        fun eligible(experimentalOptIn: Boolean): Boolean = android.os.Build.VERSION.SDK_INT >= 25 && experimentalOptIn
    }
}
