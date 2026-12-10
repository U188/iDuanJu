package com.iduanju.jiebudiao.ui.player

import android.content.Context
import android.os.Handler
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener

/** Standard MediaCodec video renderer that fills missing ColorInfo on Dolby Vision formats. */
@UnstableApi
class DvColorInfoVideoRenderer(
    context: Context,
    adapterFactory: MediaCodecAdapter.Factory,
    selector: MediaCodecSelector,
    joiningMs: Long,
    fallback: Boolean,
    handler: Handler?,
    listener: VideoRendererEventListener?,
) : MediaCodecVideoRenderer(context, adapterFactory, selector, joiningMs, fallback, handler, listener, 50) {

    override fun getName(): String = "DvColorInfoVideoRenderer"

    override fun onInputFormatChanged(formatHolder: FormatHolder): DecoderReuseEvaluation? {
        formatHolder.format?.let { if (DecoderCaps.dvPipeline) formatHolder.format = DecoderCaps.withDvColorInfo(it) }
        return super.onInputFormatChanged(formatHolder)
    }
}
