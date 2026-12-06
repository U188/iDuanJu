package com.iduanju.jiebudiao.music

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class MusicLoginTest {
    private fun decode(text: String): String {
        val matrix = requireNotNull(LocalQrCode.matrix(text, 600))
        val pixels = IntArray(matrix.width * matrix.height) { if (matrix[it % matrix.width, it / matrix.width]) 0xff000000.toInt() else 0xffffffff.toInt() }
        return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(matrix.width, matrix.height, pixels)))).text
    }

    @Test fun longLoginUrlsRoundTripWithoutTruncatingTokens() {
        for (length in listOf(35, 128, 512, 1200)) {
            val url = "https://bff-pc.qishui.com/light/invoke/scan_login?token=${"a".repeat(length)}&os=Windows&computer_name=iDuanJu"
            assertTrue(url.toByteArray().size > 106)
            assertEquals(url, decode(url))
        }
        assertEquals("https://music.163.com/login?code=短链接测试", decode("https://music.163.com/login?code=短链接测试"))
    }

    @Test fun unsupportedPayloadDoesNotProduceAnInvalidCode() {
        assertNull(LocalQrCode.matrix(""))
        assertNull(LocalQrCode.matrix("x".repeat(5000)))
    }

    @Test fun qrSessionPreservesPollingTokenAndUsesDecodedScanToken() {
        val raw = JSONObject().put("data", JSONObject().put("token", "poll-token")
            .put("qrcode_index_url", "https://example.com/?token=a%2Bb%2Fc%3D").put("error_code", 0)).toString()
        val session = QishuiLoginResponse.session(200, raw, listOf("csrf=abc; Path=/; Secure"))
        assertEquals("poll-token", session.token)
        assertEquals("csrf=abc", session.initialCookie)
        assertTrue(session.qrText.contains("token=a%2Bb%2Fc%3D"))
        assertEquals(session.qrText, decode(session.qrText))
    }

    @Test fun errorsAreActionableAndNeverExposeTokensOrCookies() {
        for ((code, body) in listOf(503 to "secret", 200 to "not-json", 200 to "{}",
            200 to """{"data":{"error_code":123,"token":"secret"}}""", 200 to """{"data":{}}""")) {
            val failure = assertThrows(IOException::class.java) { QishuiLoginResponse.session(code, body, listOf("session=secret")) }
            assertFalse(failure.message.orEmpty().contains("secret"))
            assertTrue(failure.message.orEmpty().contains("汽水"))
        }
    }
}
