package com.abhi.politico.data

import android.content.Context
import com.abhi.politico.BuildConfig

/** Where the daily file comes from in the app abhi installs. */
object Origin {
    const val KEY = BuildConfig.CONTENT_KEY
    fun codeFrom(intent: android.content.Intent): String? = null
    fun fetch(context: Context, max: Int): ByteArray = Net.get(BuildConfig.CONTENT_URL, max)
}
