package com.abhi.startuplaw

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.abhi.startuplaw.ui.theme.Ice
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every text colour must reach 4.5:1 (WCAG AA) on the lightest surface it sits on: a frosted card. */
class ReadabilityTest {
    private fun contrast(a: Color, b: Color): Float {
        val hi = maxOf(a.luminance(), b.luminance()); val lo = minOf(a.luminance(), b.luminance())
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test
    fun textColoursAreReadableOnCards() {
        val card = Ice.GlassHi.compositeOver(Ice.Deep)
        val text = mapOf("Frost" to Ice.Frost, "Mist" to Ice.Mist, "Dim" to Ice.Dim, "Cyan" to Ice.Cyan, "Aurora" to Ice.Aurora,
            "Mint" to Ice.Mint, "Amber" to Ice.Amber, "Coral" to Ice.Coral)
        for ((name, c) in text) assertTrue("$name on a card is only ${contrast(c, card)}:1", contrast(c, card) >= 4.5f)
        for ((i, c) in Ice.volume.withIndex()) assertTrue("volume colour $i", contrast(c, card) >= 4.5f)
    }
}
