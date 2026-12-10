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
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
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
    @Volatile private var posAt = 0L // elapsedRealtime of the last time-pos sample

    /** Interpolates between time-pos polls so per-frame readers (danmaku) move smoothly. */
    private fun livePos(): Long {
        val base = posMs
        if (!playWhenReady || seeking || waitingCache || eof || width == 0 || posAt == 0L) return base
        val dt = (android.os.SystemClock.elapsedRealtime() - posAt).coerceIn(0L, 1_000L)
        val est = base + (dt * speed).toLong()
        return if (durMs > 0) est.coerceAtMost(durMs) else est
    }
    @Volatile private var durMs = C.TIME_UNSET
    @Volatile private var cacheSec = 0.0
    @Volatile private var waitingCache = false
    @Volatile private var seeking = false
    @Volatile private var eof = false
    @Volatile private var width = 0
    @Volatile private var height = 0
    @Volatile private var par = 1f // pixel aspect = (dw/dh)/(w/h), from mpv's display size
    @Volatile private var speed = 1f
    @Volatile private var tracks: Tracks = Tracks.EMPTY
    private var trackParams: TrackSelectionParameters = TrackSelectionParameters.DEFAULT_WITHOUT_CONTEXT
    private var lastTrackRead = 0L
    private var firstFrameSent = false
    private var newFrame = false
    @Volatile private var proxy: MpvHttpProxy? = null

    override fun getState(): State {
        val cmds = Player.Commands.Builder().addAll(
            COMMAND_PLAY_PAUSE, COMMAND_PREPARE, COMMAND_STOP, COMMAND_RELEASE, COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            COMMAND_SEEK_TO_DEFAULT_POSITION, COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD, COMMAND_SET_SPEED_AND_PITCH,
            COMMAND_SET_VIDEO_SURFACE, COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_TIMELINE,
            COMMAND_GET_TRACKS, COMMAND_SET_TRACK_SELECTION_PARAMETERS,
        ).build()
        val b = State.Builder().setAvailableCommands(cmds).setTrackSelectionParameters(trackParams)
            .setPlayWhenReady(playWhenReady, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackParameters(PlaybackParameters(speed))
        if (!loaded) return b.setPlaybackState(STATE_IDLE).build()
        val state = when {
            eof -> STATE_ENDED
            waitingCache || seeking || width == 0 -> STATE_BUFFERING
            else -> STATE_READY
        }
        val item = MediaItemData.Builder("mpv").setIsSeekable(true)
            .setDurationUs(if (durMs > 0) durMs * 1000 else C.TIME_UNSET).setTracks(tracks).build()
        return b.setPlaylist(listOf(item)).setPlaybackState(state)
            .setIsLoading(waitingCache)
            .setContentPositionMs { livePos() }
            .setContentBufferedPositionMs { posMs + (cacheSec * 1000).toLong() }
            .setVideoSize(if (width > 0) VideoSize(width, height, par) else VideoSize.UNKNOWN)
            .setNewlyRenderedFirstFrame(newFrame)
            .build()
    }

    /** loadfile waiting for the first surface; touched only on the mpv worker thread. */
    private var pendingLoad: (() -> Unit)? = null

    /** Replaces setMediaSource for the MPV route. */
    fun load(url: String, headers: Map<String, String>, startMs: Long, lan: Boolean = true, hls: Boolean = false, live: Boolean = false) {
        loaded = true; eof = false; width = 0; height = 0; posMs = startMs.coerceAtLeast(0L); firstFrameSent = false
        // Hide any stale buffer from the previous session until the first correctly-sized frame arrives.
        main.post { textureView?.alpha = 0f }
        h.post {
            proxy?.close(); proxy = null
            val px = if (MpvHttpProxy.eligible(url, hls, live)) runCatching { MpvHttpProxy(url, headers, lan) }
                .onFailure { Log.w(TAG, "proxy start failed, direct", it) }.getOrNull() else null
            proxy = px
            @Suppress("NAME_SHADOWING") val url = px?.url ?: url
            @Suppress("NAME_SHADOWING") val headers = if (px != null) emptyMap() else headers
            val p = mpv ?: create().also { mpv = it }
            surface?.let { presize(p); p.attachSurfaces(it, null, ++generation, 0L); p.setProperty("vid", "auto") }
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
            // Keep scaletempo2 permanently in the chain: mpv's auto-insert on speed != 1 reinitialises the AO
            // (AudioTrack rebuild), freezing video ~1 s on every hold-to-speed-up.
            setOption("audio-pitch-correction", "no")
            setOption("af", "scaletempo2")
            // Proxy streams default to ~1 s readahead; at 2-3x hold-to-speed-up that drains instantly and
            // stalls on release. Force a real cache and drop late frames at the decoder (mediacodec-copy is copy-bound).
            setOption("cache", "yes")
            setOption("cache-secs", "30")
            setOption("demuxer-readahead-secs", "20")
            setOption("demuxer-max-bytes", "64MiB")
            setOption("demuxer-max-back-bytes", "16MiB")
            setOption("framedrop", "decoder+vo")
            setOption("msg-level", "all=warn")
        }
        h.postDelayed(::poll, POLL_MS)
        return p
    }

    private fun poll() {
        val p = mpv ?: return
        runCatching {
            p.getDouble("time-pos")?.let { if (!seeking) { posMs = (it * 1000).toLong(); posAt = android.os.SystemClock.elapsedRealtime() } }
            p.getDouble("duration")?.let { durMs = (it * 1000).toLong() }
            cacheSec = p.getDouble("demuxer-cache-duration") ?: 0.0
            waitingCache = p.getFlag("paused-for-cache") == true
            eof = p.getFlag("eof-reached") == true
            val w = p.getInt("video-params/w") ?: 0; val hh = p.getInt("video-params/h") ?: 0
            if (w > 0 && hh > 0) {
                width = w; height = hh
                val dw = p.getInt("dwidth") ?: w; val dh = p.getInt("dheight") ?: hh
                par = if (dw > 0 && dh > 0) (dw.toFloat() / dh) / (w.toFloat() / hh) else 1f
            }
            val now = System.currentTimeMillis()
            if (now - lastTrackRead >= 1_000) { lastTrackRead = now; tracks = readTracks(p) }
        }
        main.post {
            if (released) return@post
            if (!firstFrameSent && width > 0 && aspectSettled()) {
                textureView?.alpha = 1f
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
        // Rebase interpolation on the old speed so the position doesn't jump at the switch.
        val now = livePos()
        posMs = now; posAt = android.os.SystemClock.elapsedRealtime()
        speed = playbackParameters.speed
        h.post {
            mpv?.setProperty("speed", playbackParameters.speed.toDouble())
            // Flush audio already filtered at the old speed; otherwise mpv drops ~1s of frames to resync.
            if (!eof) mpv?.command("seek", "0", "relative+exact")
        }
        return Futures.immediateVoidFuture()
    }

    /** mpv track-list → media3 Tracks; one group per mpv track, group id "mpv:<type>:<id>". */
    private fun readTracks(p: MpvPlayer): Tracks {
        val n = p.getInt("track-list/count") ?: 0
        if (n <= 0) return Tracks.EMPTY
        val groups = ArrayList<Tracks.Group>()
        for (i in 0 until n) {
            val pre = "track-list/$i/"
            val kind = p.getString(pre + "type") ?: continue
            val type = when (kind) { "audio" -> C.TRACK_TYPE_AUDIO; "sub" -> C.TRACK_TYPE_TEXT; "video" -> C.TRACK_TYPE_VIDEO; else -> continue }
            if (type == C.TRACK_TYPE_VIDEO && p.getFlag(pre + "albumart") == true) continue
            val id = p.getInt(pre + "id") ?: continue
            val f = Format.Builder().setId("$kind:$id")
                .setLabel(p.getString(pre + "title")?.takeIf { it.isNotBlank() })
                .setLanguage(p.getString(pre + "lang")?.takeIf { it.isNotBlank() })
                .setCodecs(p.getString(pre + "codec"))
                .apply { p.getInt(pre + "demux-channel-count")?.takeIf { it > 0 }?.let { setChannelCount(it) } }
                .build()
            val selected = p.getFlag(pre + "selected") == true
            groups.add(Tracks.Group(TrackGroup("mpv:$kind:$id", f), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(selected)))
        }
        return if (groups.isEmpty()) Tracks.EMPTY else Tracks(groups)
    }

    override fun handleSetTrackSelectionParameters(trackSelectionParameters: TrackSelectionParameters): ListenableFuture<*> {
        trackParams = trackSelectionParameters
        fun idFor(type: Int): String? = trackSelectionParameters.overrides.values
            .firstOrNull { it.type == type }?.mediaTrackGroup?.id?.substringAfterLast(':')
        val aid = idFor(C.TRACK_TYPE_AUDIO)
        val textOff = C.TRACK_TYPE_TEXT in trackSelectionParameters.disabledTrackTypes
        val sid = if (textOff) "no" else idFor(C.TRACK_TYPE_TEXT)
        h.post {
            val p = mpv ?: return@post
            aid?.let { p.setProperty("aid", it) }
            sid?.let { p.setProperty("sid", it) }
            tracks = readTracks(p)
            main.post { if (!released) invalidateState() }
        }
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
        val px = proxy; proxy = null
        h.post { runCatching { p?.close() }; runCatching { px?.close() }; worker.quitSafely() }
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

    /** Latest TextureView size; applied synchronously before every attachSurfaces so mpv never renders at a default size. */
    @Volatile private var surfW = 0
    @Volatile private var surfH = 0

    /** True once the TextureView has been laid out to the video's aspect, so the first frame is not stretched. */
    private fun aspectSettled(): Boolean {
        if (surfW <= 0 || surfH <= 0 || width <= 0 || height <= 0) return false
        val va = width * par.toDouble() / height
        val sa = surfW.toDouble() / surfH
        return kotlin.math.abs(va - sa) / va < 0.02 && freshFrames >= 2
    }
    /** Frames the TextureView received since its last size change; stale buffers are drawn stretched until mpv re-renders. */
    @Volatile private var freshFrames = 0

    /** mpv worker thread only. */
    private fun presize(p: MpvPlayer) {
        if (surfW > 0 && surfH > 0) runCatching { p.setProperty("android-surface-size", "${surfW}x$surfH") }
    }

    private fun surfaceSize(w: Int, hh: Int) {
        if (w <= 0 || hh <= 0) return
        if (w != surfW || hh != surfH) freshFrames = 0
        surfW = w; surfH = hh
        h.post { runCatching { mpv?.setProperty("android-surface-size", "${w}x$hh") } }
    }

    private val textureListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, hh: Int) { surfaceSize(w, hh); setSurface(Surface(st)) }
        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, hh: Int) = surfaceSize(w, hh)
        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { setSurface(null); return true }
        override fun onSurfaceTextureUpdated(st: SurfaceTexture) { freshFrames++ }
    }

    private fun attachTexture(tv: TextureView) {
        if (tv === textureView) return
        detachTexture()
        textureView = tv
        if (!firstFrameSent) tv.alpha = 0f
        tv.surfaceTextureListener = textureListener
        tv.surfaceTexture?.let { surfaceSize(tv.width, tv.height); setSurface(Surface(it)) }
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
            runCatching { if (s != null) { presize(p); p.attachSurfaces(s, null, gen, 0L) } else p.setProperty("vid", "no") }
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
            event is MpvEvent.LogMessage -> { val l = event.toString(); if (l.contains("error", true)) Log.i(TAG, "mpv $l") }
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
