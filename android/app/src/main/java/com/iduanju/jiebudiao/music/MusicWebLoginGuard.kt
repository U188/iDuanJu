package com.iduanju.jiebudiao.music

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Message
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.iduanju.jiebudiao.IdjApp
import com.iduanju.jiebudiao.ui.LocalNavigate
import com.iduanju.jiebudiao.ui.components.LocalLayoutMetrics
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch


/** Web-login URL guard and cookie helpers split out of MusicLoginScreens.kt; no behaviour change. */
internal object MusicWebLoginGuard {
    const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val allowedSchemes = setOf("http", "https", "about", "data", "blob", "javascript")

    private val blockedHosts = setOf(
        "a.app.qq.com",
        "apps.apple.com",
        "itunes.apple.com",
        "android.myapp.com",
        "sj.qq.com",
        "durl.kugou.com",
        "dl.kugou.com",
        "down.kugou.com",
        "download.kugou.com",
        "t.kugou.com",
        "m.kugou.com",
        "lf-luna.douyin.com",
        "d.douyin.com",
        "v.douyin.com",
        "zlink.fqnovel.com",
    )

    private val blockedPathFragments = listOf(
        "/m/applink",
        "/applink",
        "/openapp",
        "/appdownload",
        "/download/app",
        "/download_app",
        "/luna/download",
        "/qishui/download",
        "/store/app",
        "/m/down",
        "/r/redirect",
        "/client/download",
        "openinapp",
    )

    fun desktopLoginUrl(kind: MusicSourceKind): String = when (kind) {
        MusicSourceKind.NETEASE -> "https://music.163.com/#/login"
        MusicSourceKind.QQ -> "https://y.qq.com/"
        MusicSourceKind.KUGOU -> "https://www.kugou.com/"
        MusicSourceKind.QISHUI -> "https://music.douyin.com/"
        else -> "https://music.163.com/#/login"
    }

    fun cookieDomains(kind: MusicSourceKind): List<String> = when (kind) {
        MusicSourceKind.NETEASE -> listOf("https://music.163.com/", "https://interface.music.163.com/")
        MusicSourceKind.QQ -> listOf("https://y.qq.com/", "https://u.y.qq.com/", "https://qq.com/")
        MusicSourceKind.KUGOU -> listOf("https://www.kugou.com/", "https://kugou.com/", "https://login-user.kugou.com/")
        MusicSourceKind.QISHUI -> listOf("https://music.douyin.com/", "https://api.qishui.com/", "https://www.douyin.com/")
        else -> listOf("https://music.163.com/")
    }

    fun shouldBlock(rawUrl: String?): Boolean {
        val u = rawUrl?.trim().orEmpty()
        if (u.isEmpty()) return false
        val uri = runCatching { Uri.parse(u) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme.isNotEmpty() && scheme !in allowedSchemes) return true
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase().orEmpty()
        if (host in blockedHosts) return true
        val lower = u.lowercase()
        return blockedPathFragments.any { lower.contains(it) }
    }

    fun mergeCookies(rawCookieStrings: List<String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (raw in rawCookieStrings) {
            if (raw.isBlank()) continue
            for (part in raw.split(';')) {
                val t = part.trim()
                val idx = t.indexOf('=')
                if (idx > 0) {
                    val k = t.substring(0, idx).trim()
                    val v = t.substring(idx + 1).trim()
                    if (k.isNotEmpty() && v.isNotEmpty()) out[k] = v
                }
            }
        }
        return out
    }

    fun matchesLoggedInCookies(cookies: Map<String, String>, kind: MusicSourceKind): Boolean {
        fun has(k: String) = !cookies[k].isNullOrBlank()
        return when (kind) {
            MusicSourceKind.NETEASE -> has("MUSIC_U")
            MusicSourceKind.QQ -> has("qm_keyst") || has("qqmusic_key") || has("musickey") || (has("uin") && has("skey"))
            MusicSourceKind.KUGOU -> has("t") || has("token") || has("KugooID")
            MusicSourceKind.QISHUI -> has("sessionid") || has("sessionid_ss") || has("sid_tt")
            else -> false
        }
    }

    val antiH5Script: String = """
        (function() {
          try {
            Object.defineProperty(navigator, 'platform', { get: function() { return 'Win32'; }, configurable: true });
            Object.defineProperty(navigator, 'maxTouchPoints', { get: function() { return 0; }, configurable: true });
            Object.defineProperty(navigator, 'userAgentData', {
              get: function() { return { mobile: false, platform: 'Windows', brands: [{ brand: 'Chromium', version: '131' }] }; },
              configurable: true
            });
          } catch (e) {}
          var isBlockedUrl = function(u) {
            if (!u || typeof u !== 'string') return false;
            var s = u.trim().toLowerCase();
            if (!s || s.startsWith('/') || s.startsWith('#') || s.startsWith('.')) return false;
            if (/^[a-z][a-z0-9+.-]*:/.test(s)) {
              if (!(s.startsWith('http:') || s.startsWith('https:') || s.startsWith('about:') || s.startsWith('data:') || s.startsWith('blob:') || s.startsWith('javascript:'))) return true;
            }
            return s.indexOf('/m/applink') >= 0 || s.indexOf('a.app.qq.com') >= 0 || s.indexOf('/openapp') >= 0;
          };
          try {
            var origOpen = window.open;
            window.open = function(url) {
              if (isBlockedUrl(url)) return null;
              if (origOpen) return origOpen.apply(window, arguments);
              return null;
            };
          } catch (e) {}
          try {
            var desc = Object.getOwnPropertyDescriptor(HTMLIFrameElement.prototype, 'src');
            if (desc && desc.set) {
              Object.defineProperty(HTMLIFrameElement.prototype, 'src', {
                get: desc.get,
                set: function(v) { if (!isBlockedUrl(v)) desc.set.call(this, v); },
                configurable: true
              });
            }
            var origSetAttr = Element.prototype.setAttribute;
            Element.prototype.setAttribute = function(k, v) {
              if (this.tagName === 'IFRAME' && String(k).toLowerCase() === 'src' && isBlockedUrl(v)) return;
              return origSetAttr.call(this, k, v);
            };
          } catch (e) {}
        })();
    """.trimIndent()
}
