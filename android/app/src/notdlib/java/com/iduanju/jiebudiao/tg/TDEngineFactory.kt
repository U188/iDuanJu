package com.iduanju.jiebudiao.tg

import com.iduanju.jiebudiao.core.tg.TDEngine

/** Stub factory used when built with `-Pidj.tdlib=false`. */
object TDEngineFactory {
    val available: Boolean = false
    fun make(): TDEngine? = null
}
