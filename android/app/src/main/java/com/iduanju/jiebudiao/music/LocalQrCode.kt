package com.iduanju.jiebudiao.music

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** On-device QR generation with automatic version selection, UTF-8 and a four-module quiet zone. */
internal object LocalQrCode {
    internal fun matrix(content: String, pixelSize: Int = 360): BitMatrix? {
        if (content.isBlank()) return null
        return try {
            QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, pixelSize.coerceIn(128, 2048), pixelSize.coerceIn(128, 2048),
                mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                    EncodeHintType.MARGIN to 4))
        } catch (_: WriterException) { null }
        catch (_: IllegalArgumentException) { null }
    }

    fun encode(content: String, pixelSize: Int = 360): ImageBitmap? = encodeBitmap(content, pixelSize)?.asImageBitmap()

    fun encodeBitmap(content: String, pixelSize: Int = 360): Bitmap? {
        val matrix = matrix(content, pixelSize) ?: return null
        val pixels = IntArray(matrix.width * matrix.height) { index ->
            if (matrix[index % matrix.width, index / matrix.width]) AndroidColor.BLACK else AndroidColor.WHITE
        }
        return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    }
}
