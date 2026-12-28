package com.abhi.startuplaw

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Walks every screen like a person would, checks the important behaviour, and saves a
 * screenshot of each step (pulled by tests/emulator-test.sh for review).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class AppFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val shots by lazy {
        File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "shots").apply { mkdirs() }
    }

    /**
     * The test tool looks at the screen from its own thread. If the main thread is drawing at that very moment,
     * Compose stops the look with "Detected multithreaded access". The app itself only draws on the main thread,
     * so look again. Only looks are repeated, never taps, and any other failure still fails the test.
     */
    private fun <T> look(read: () -> T): T {
        repeat(3) {
            try { return read() } catch (e: Exception) {
                if (!e.message.orEmpty().contains("Detected multithreaded access")) throw e
                Thread.sleep(200)
            }
        }
        return read()
    }
    private fun idle() = look { rule.waitForIdle() }
    private fun until(ms: Long, ready: () -> Boolean) = look { rule.waitUntil(ms) { ready() } }

    private fun shot(name: String) {
        idle()
        Thread.sleep(250)
        idle()
        // What the screen shows, read from the system. Asking Compose for the picture (captureToImage) makes it
        // draw again on the main thread while this thread may still be applying changes, which now and then
        // stopped the test with "Detected multithreaded access".
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: error("No screenshot for $name")
        File(shots, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitTag(tag: String, ms: Long = 15_000) =
        until(ms) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun waitText(text: String, ms: Long = 15_000, substring: Boolean = false) =
        until(ms) { rule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty() }

    private fun scrollTo(m: SemanticsMatcher) {
        idle()
        look { rule.onNodeWithTag("list").performScrollToNode(m) }
    }

    // Taps via the accessibility click action, so a node partly under the floating bottom bar still works.
    private fun SemanticsNodeInteraction.tap() = performSemanticsAction(SemanticsActions.OnClick)

    private fun tapTag(tag: String) { scrollTo(hasTestTag(tag)); rule.onNodeWithTag(tag).tap(); idle() }
    private fun tapText(text: String) { scrollTo(hasText(text)); rule.onNodeWithText(text).tap(); idle() }
    private fun tab(route: String) { rule.onNodeWithTag("tab_$route").tap(); idle() }
    /** Home keeps its scroll position; jump back to the top so the search bar is on screen. */
    private fun top() { idle(); rule.onNodeWithTag("list").performScrollToIndex(0); idle() }
    private fun back() { rule.onNodeWithTag("back").tap(); idle() }

    @Test
    fun everyScreenWorks() {
        waitTag("open_search", 30_000)
        Thread.sleep(1500) // the first frame takes a moment to reach the screen
        shot("01-home")

        // Start here: the first lesson of Volume 0 from the Continue card
        tapTag("continue"); waitTag("plain"); shot("01b-first-lesson")
        tapTag("mark_learned"); waitText("Learned, tap to undo"); shot("01c-learned")
        assertTrue("no XP or levels anywhere", rule.onAllNodes(hasText(" XP", substring = true)).fetchSemanticsNodes().isEmpty())
        back(); waitTag("open_search"); shot("01d-home-after")

        // Library -> volume -> lesson -> mark learned -> next lesson
        tapTag("vol_foundations"); waitTag("lesson_f1"); shot("02-volume")
        tapTag("lesson_f1"); waitText("Recognition is the gateway to most startup-specific benefits, and its definition changed on 4 February 2026."); shot("03-lesson-top")
        // Tap an everyday word: explains it isn't a legal term
        scrollTo(hasTestTag("kp_0")); rule.onNodeWithTag("kp_0").performTouchInput { click(Offset(10f, 20f)) }
        waitTag("term_popup"); shot("03b-word-popup")
        rule.onNodeWithTag("term_close").tap(); idle()
        tapTag("mark_learned"); waitText("Learned, tap to undo")
        shot("04-lesson-learned")
        tapTag("next_lesson"); waitText("Choosing the entity: private company, LLP or OPC"); shot("05-next-lesson")
        // Tap a legal term ("LLPs") and get its plain meaning
        scrollTo(hasTestTag("kp_1")); rule.onNodeWithTag("kp_1").performTouchInput { click(Offset(10f, 20f)) }
        waitText("LLP (limited liability partnership)"); shot("05b-term-popup")
        rule.onNodeWithTag("term_scrim").tap(); idle()
        back(); waitTag("lesson_f1")
        back(); waitTag("open_search")

        // IP volume
        tapTag("vol_ip"); waitTag("lesson_ip2"); tapTag("lesson_ip2"); waitText("Patents for software, AI and medicines"); shot("05e-lesson-patents")
        back(); waitTag("lesson_ip2"); back(); waitTag("vol_ip")
        top(); waitTag("open_search")

        // Cases
        tab("cases"); waitTag("case_tiger-global-2026"); shot("06-cases")
        tapTag("case_tiger-global-2026"); waitText("Held"); shot("07-case")
        back(); waitTag("case_tiger-global-2026")
        tapTag("case_google-drs-2023"); waitText("Google LLC v DRS Logistics (P) Ltd"); shot("07b-case-keywords")
        back()

        // Playbook: story + trap
        tab("playbook"); waitTag("story_anthropic-ltbt"); shot("08-playbook")
        tapTag("story_byjus"); waitText("What happened"); shot("09-story")
        tapTag("mark_studied"); waitText("Studied, tap to undo")
        back(); waitTag("tab_playbook")
        scrollTo(hasText("Term-sheet traps ·", substring = true)); rule.onNodeWithText("Term-sheet traps ·", substring = true).tap(); idle()
        tapTag("trap_participating-pref"); waitText("Ask for instead"); shot("10-trap-open")
        // Practice: quiz + flashcards
        tab("practice"); waitTag("quiz_question"); shot("11-quiz")
        rule.onNodeWithTag("opt_0").tap(); idle()
        waitTag("quiz_next"); shot("12-quiz-answered")
        tapTag("quiz_next"); waitTag("quiz_question")
        scrollTo(hasText("Flashcards ·", substring = true)); rule.onNodeWithText("Flashcards ·", substring = true).tap(); idle()
        waitTag("flashcard"); shot("13-card-front")
        rule.onNodeWithTag("flashcard").tap(); idle(); Thread.sleep(600)
        waitText("Answer"); shot("14-card-back")
        tapTag("card_know")

        // Progress map shows the learned lesson
        tab("map"); waitTag("progress_card"); shot("15-map")
        scrollTo(hasTestTag("branch_foundations"))
        assertTrue(rule.onAllNodes(hasContentDescription("What counts as a ‘startup’: the DPIIT 2026 framework, done")).fetchSemanticsNodes().isNotEmpty())
        shot("16-map-branches")

        // Home tiles
        tab("home"); waitTag("open_search")
        tapText("Loopholes"); waitTag("gap_mauritius-route")
        tapTag("gap_mauritius-route"); waitText("How it was closed"); shot("17-loophole-open")
        back(); waitTag("open_search")
        tapText("Updates"); waitText("Updates"); shot("18-updates")
        back(); waitTag("open_search")

        // Search
        tapTag("open_search"); waitTag("search_field")
        rule.onNodeWithTag("search_field").performTextInput("dark patterns")
        waitText("matches", substring = true); shot("19-search")
        back(); waitTag("open_search")

        // Tutor
        tapTag("chip_glossary"); waitTag("glossary_field"); shot("20a-glossary")
        rule.onNodeWithTag("glossary_field").performTextInput("sweat")
        waitTag("term_sweat-equity"); rule.onNodeWithTag("term_sweat-equity").tap(); waitTag("term_popup"); shot("20b-glossary-term")
        rule.onNodeWithTag("term_close").tap(); idle()
        back(); waitTag("open_search")
        tapText("Tutor"); waitTag("tutor_field")
        rule.onNodeWithTag("tutor_field").performTextInput("Can investors stop me starting another company?")
        tapTag("tutor_find"); waitText("From the library", substring = true); shot("20-tutor")
        back(); waitTag("open_search")

        // Sync & app screen
        rule.onNodeWithTag("status_chip").tap(); idle()
        waitTag("sync_now"); shot("21-about")
        back(); waitTag("open_search")

        // Rotation keeps the app working
        rule.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        Thread.sleep(1500); waitTag("open_search"); shot("22-landscape")
        rule.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        Thread.sleep(1500); waitTag("open_search")

        // Progress survives the activity being recreated
        rule.activityRule.scenario.recreate()
        waitTag("open_search")
        tab("map"); waitTag("list")
        scrollTo(hasTestTag("branch_foundations"))
        assertTrue(rule.onAllNodes(hasContentDescription("What counts as a ‘startup’: the DPIIT 2026 framework, done")).fetchSemanticsNodes().isNotEmpty())
    }

    private val lib by lazy {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        com.abhi.startuplaw.data.Library.parse(ctx.assets.open("content.json").bufferedReader().readText())!!
    }

    private fun gone(text: String, ignoreCase: Boolean = true) =
        rule.onAllNodes(hasText(text, substring = true, ignoreCase = ignoreCase)).fetchSemanticsNodes().isEmpty()

    /** Opens EVERY case and EVERY loophole in the library: none may be blank, crash, or miss its sections. */
    @Test
    fun everyCaseAndLoopholeOpens() {
        waitTag("open_search", 30_000)
        tab("cases"); waitTag("list")
        val failed = mutableListOf<String>()
        lib.casesSorted.forEach { c ->
            runCatching {
                tapTag("case_${c.id}")
                waitText("Held", 8_000)
                waitText(c.name, 8_000)
                back(); waitTag("case_${c.id}", 8_000)
            }.onFailure { failed += "case ${c.id}: ${it.message?.take(80)}"; runCatching { tab("cases") } }
        }
        tab("home"); waitTag("open_search"); top()
        tapText("Loopholes"); waitTag("gap_${lib.gapsSorted.first().id}")
        // Loopholes expand in place: open each, check its sections, close it again.
        lib.gapsSorted.forEach { g ->
            runCatching {
                tapTag("gap_${g.id}")
                until(8_000) { !gone("How it was closed") }
                tapTag("gap_${g.id}")
                until(8_000) { gone("How it was closed") }
            }.onFailure { failed += "loophole ${g.id}: ${it.message?.take(80)}" }
        }
        shot("30-every-item-opened")
        assertTrue("items that did not open (${failed.size}): $failed", failed.isEmpty())
    }

    /** Undo, empty states, hostile input and rapid taps. */
    @Test
    fun edgeCasesHoldUp() {
        waitTag("open_search", 30_000)

        // Learned can be undone, and undo really clears it.
        tapTag("continue"); waitTag("plain")
        tapTag("mark_learned"); waitText("Learned, tap to undo")
        tapTag("mark_learned"); until(8_000) { gone("tap to undo") }
        back(); waitTag("open_search")

        // Search: nonsense gives a clear empty state; hostile input does not crash.
        tapTag("open_search"); waitTag("search_field")
        rule.onNodeWithTag("search_field").performTextInput("zzzzqqqxx")
        until(8_000) { !gone("No matches") }
        shot("31-search-empty")
        rule.onNodeWithTag("search_field").performTextInput(" ((( \\ .* 😀 ई-कॉमर्स " + "x".repeat(400))
        idle()
        back(); waitTag("open_search")

        // Tutor with an empty question does not crash or open anything.
        tapText("Tutor"); waitTag("tutor_field")
        runCatching { rule.onNodeWithTag("tutor_find").tap() } // may be disabled while empty: either way, no crash
        idle()
        back(); waitTag("open_search")

        // 40 rapid tab switches end on the right tab with the app still responsive.
        val routes = listOf("cases", "playbook", "practice", "map", "home")
        repeat(40) { rule.onNodeWithTag("tab_${routes[it % routes.size]}").tap() }
        idle()
        waitTag("open_search")
        tab("cases"); waitTag("case_tiger-global-2026")
        shot("32-after-rapid-tabs")

        // Quiz: answering every question in one sitting never crashes and never repeats a question.
        tab("practice"); waitTag("quiz_question")
        val seen = mutableSetOf<String>()
        repeat(minOf(lib.quiz.size, 60)) {
            if (rule.onAllNodesWithTag("quiz_question").fetchSemanticsNodes().isEmpty()) return@repeat
            val q = rule.onNodeWithTag("quiz_question").fetchSemanticsNode().config
                .getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.joinToString { it.text }
            if (q.isNotBlank()) assertTrue("question repeated in one round: $q", seen.add(q))
            if (rule.onAllNodesWithTag("opt_0").fetchSemanticsNodes().isEmpty()) return@repeat
            rule.onNodeWithTag("opt_0").tap(); idle()
            if (rule.onAllNodesWithTag("quiz_next").fetchSemanticsNodes().isEmpty()) return@repeat
            tapTag("quiz_next")
        }
        shot("33-quiz-run")
    }
}
