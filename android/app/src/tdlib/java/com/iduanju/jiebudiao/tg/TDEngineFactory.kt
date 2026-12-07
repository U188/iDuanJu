package com.iduanju.jiebudiao.tg

import com.iduanju.jiebudiao.core.tg.TDEngine

/** Real TDLib JNI factory when built with `io.github.tdlib-android:core`. */
object TDEngineFactory {
    val available: Boolean = true
    fun make(): TDEngine = TDLibJniEngine()
}
