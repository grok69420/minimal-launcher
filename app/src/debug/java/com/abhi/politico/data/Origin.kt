package com.abhi.politico.data

import android.content.Context

/** Test build only: made-up stories, locked with a throwaway code and key. None of this is compiled into the released app. */
object Origin {
    /** Set by tests to try a broken, foreign or older file, or no connection. */
    @Volatile var file: String? = "sample.bin"
    const val KEY = SAMPLE_PUBLIC_KEY
    /** Lets the random-tap test start with news on screen. */
    fun codeFrom(intent: android.content.Intent): String? = if (intent.hasExtra("sample_code")) ReaderCode.clean(SAMPLE_CODE) else null
    fun fetch(context: Context, max: Int): ByteArray =
        file?.let { f -> context.assets.open(f).use { it.readBytes() } } ?: throw java.net.UnknownHostException("test: offline")
}
