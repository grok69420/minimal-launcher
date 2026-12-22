package com.minimallauncher.service

/** Screen colours, the same as MODES in src/utils/modes.js and THEMES in src/utils/settings.js. */
data class Palette(val bg: String, val fg: String) {
    companion object {
        private const val INK = "#141414"
        private val modes = mapOf(
            "focus" to Palette("#FF5A1F", INK),
            "evening" to Palette("#2B4BFF", "#FFFFFF"),
            "sleep" to Palette("#1E1030", "#D9CFFF"),
            "free" to Palette("#F2EFE6", INK),
        )
        private val themes = mapOf(
            "orange" to Palette("#FF5A1F", INK),
            "blue" to Palette("#2B4BFF", "#FFFFFF"),
            "green" to Palette("#00C26E", INK),
            "pink" to Palette("#FF4FA3", INK),
            "black" to Palette("#000000", "#FFFFFF"),
            "paper" to Palette("#F2EFE6", INK),
        )

        /** A single-colour theme wins; otherwise the mode's own colour. */
        fun of(theme: String, mode: String): Palette =
            themes[theme] ?: modes[mode] ?: modes.getValue("focus")
    }
}
