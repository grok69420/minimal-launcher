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
        val text = mapOf("Frost" to Ice.Frost, "Mist" to Ice.Mist, "Dim" to Ice.Dim, "Cyan" to Ice.Cyan,
            "Mint" to Ice.Mint, "Amber" to Ice.Amber, "Coral" to Ice.Coral)
        for ((name, c) in text) assertTrue("$name on a card is only ${contrast(c, card)}:1", contrast(c, card) >= 4.5f)
        for (c in listOf(Ice.Frost, Ice.Mist, Ice.Cyan)) assertTrue("text on the lead card is only ${contrast(c, Ice.LeadHi)}:1", contrast(c, Ice.LeadHi) >= 4.5f)
    }

    /** A volume, a story list or the quiz is cyan until every item in it is done, and only then mint. */
    @Test
    fun progressColourMeansDone() {
        assertTrue(Ice.progress(0, 5) == Ice.Cyan && Ice.progress(4, 5) == Ice.Cyan)
        assertTrue(Ice.progress(5, 5) == Ice.Mint)
        assertTrue("an empty volume is not finished", Ice.progress(0, 0) == Ice.Cyan)
    }
}
