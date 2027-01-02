package com.abhi.politico

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abhi.politico.data.Origin
import com.abhi.politico.data.SAMPLE_CODE
import com.abhi.politico.data.Shade
import com.abhi.politico.data.TextSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Uses the app as a reader would, on made-up stories, and saves a picture of each screen. */
@RunWith(AndroidJUnit4::class)
class AppFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = rule.activity.application as PoliticoApp
    private val shots by lazy { File(app.filesDir, "shots").apply { mkdirs() } }

    /** Compose now and then refuses a look while the main thread draws. Only looks are repeated, never taps. */
    private fun <T> look(read: () -> T): T {
        repeat(3) { try { return read() } catch (e: Exception) { if ("multithreaded access" !in e.message.orEmpty()) throw e; Thread.sleep(200) } }
        return read()
    }
    private fun idle() = look { rule.waitForIdle() }
    private fun shot(name: String) {
        idle(); Thread.sleep(400); idle()
        val b = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: error("no picture of $name")
        File(shots, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun tagged(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
    private fun shown(text: String) = rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun waitTag(t: String) = look { rule.waitUntil(20_000) { tagged(t) } }
    private fun waitText(t: String) = look { rule.waitUntil(20_000) { shown(t) } }
    private fun find(tag: String) { idle(); if (!tagged(tag)) look { rule.onNodeWithTag("list").performScrollToNode(hasTestTag(tag)) } }
    private fun findText(t: String) { idle(); if (!shown(t)) look { rule.onNodeWithTag("list").performScrollToNode(hasText(t, substring = true)) } }
    private fun tap(tag: String) { find(tag); rule.onAllNodes(hasTestTag(tag))[0].performSemanticsAction(SemanticsActions.OnClick); idle() }
    private fun top() { idle(); rule.onNodeWithTag("list").performScrollToIndex(0); idle() }
    private fun refresh(file: String?) { Origin.file = file; app.refresh(true); Thread.sleep(500); look { rule.waitUntil(20_000) { !app.content.state.value.checking } }; idle() }
    private val state get() = app.content.state.value

    @Test fun readsTheWholeApp() {
        waitTag("code"); shot("01-code")
        rule.onNodeWithTag("code").performTextInput("ABC"); tap("send_code"); waitText("This has 3"); shot("02-code-short")
        val swapped = SAMPLE_CODE.dropLast(1) + (if (SAMPLE_CODE.last() == '7') '8' else '7')
        rule.onNodeWithTag("code").performTextReplacement(swapped); tap("send_code"); waitText("is wrong")
        Origin.file = "sample-othercode.bin"
        rule.onNodeWithTag("code").performTextReplacement(SAMPLE_CODE.lowercase()); tap("send_code"); waitText("does not open your news")
        Origin.file = "sample.bin"; tap("send_code"); waitTag("lead")
        assertEquals(5L, state.edition!!.rev)
        rule.runOnUiThread { app.settings.set(Shade.Day) }; shot("03-today-day")
        tap("topic_Defence"); assertTrue(shown("free testing")); shot("04-today-defence"); tap("topic_All")
        findText("Also published"); shot("05-today-end")
        top(); tap("lead"); waitTag("save"); find("note"); assertTrue(!tagged("later")); shot("06-article")
        tap("happened_0"); waitTag("panel"); assertTrue(shown("Sample passage one")); shot("07-source"); tap("close_panel")
        findText("What changed"); shot("08-article-change")
        find("effect_unclear"); shot("09-article-affects")
        find("open_source"); shot("10-article-end")
        top(); tap("save"); tap("back")
        tap("article_s3"); waitTag("later"); assertTrue(!tagged("note")); shot("34-newer-link"); tap("later"); waitTag("note"); tap("back"); waitTag("later"); tap("back"); top()
        tap("open_saved"); waitTag("article_s1"); shot("11-saved"); tap("back")
        tap("tab_tracker"); waitTag("kind_Bills"); shot("12-tracker")
        tap("show_private"); findText("Private Members"); top()
        tap("kind_Orders"); waitText("Sample order"); shot("13-orders"); tap("kind_Tenders"); waitText("None found")
        tap("kind_Bills"); tap("bill_b1"); waitTag("next_step"); shot("14-bill"); tap("back")
        tap("bill_b3"); waitText("do not add up"); assertTrue(shown("1 Jan 2023")); shot("15-bill-odd"); tap("back")
        top(); tap("bill_b5"); shot("16-bill-close-dates"); tap("back")
        tap("tab_learn"); tap("lesson_l1"); waitText("The short answer"); shot("17-lesson"); findText("senior politician"); shot("18-lesson-views"); tap("back")
        tap("tab_dictionary"); shot("19-dictionary"); tap("term_Royalty"); waitTag("panel"); shot("20-term"); tap("panel_lesson"); waitText("The short answer"); tap("back")
        tap("tab_today"); top(); tap("open_search"); waitTag("search_field")
        rule.onNodeWithTag("search_field").performTextInput("sample tax"); waitTag("hit_s1"); shot("21-search")
        rule.onNodeWithTag("search_field").performTextReplacement("zzz"); waitText("Nothing matches"); tap("back")
        tap("open_settings"); waitTag("check"); shot("22-settings")

        // Night, then the largest text on every main screen.
        tap("shade_Night"); shot("23-settings-night"); tap("back"); shot("24-today-night")
        tap("lead"); shot("25-article-night"); findText("What changed"); shot("26-change-night"); find("effect_gains"); shot("27-affects-night"); tap("back")
        rule.runOnUiThread { app.settings.set(TextSize.Largest); app.settings.set(Shade.Day) }
        top(); shot("28-today-largest"); tap("lead"); shot("29-article-largest"); find("effect_loses"); shot("30-affects-largest"); tap("back")
        tap("tab_tracker"); top(); shot("31-tracker-largest"); tap("tab_dictionary"); shot("32-dictionary-largest"); tap("tab_today")
        rule.runOnUiThread { app.settings.set(TextSize.Normal) }

        // Updates: a bad file never replaces a good one.
        for ((file, says) in listOf("sample-foreign.bin" to "not signed", "sample-older.bin" to "refused", "sample-othercode.bin" to "different code", null to "No internet")) {
            refresh(file); assertEquals(file, 5L, state.edition!!.rev); assertTrue("$file: ${state.problem}", says in state.problem.orEmpty())
        }
        refresh("sample-newer.bin"); assertEquals(6L, state.edition!!.rev); assertNull(state.problem)
        refresh("sample.bin"); assertEquals("went back to an older edition", 6L, state.edition!!.rev)

        // What lies on the phone is still locked.
        val stored = File(app.filesDir, "content.bin").readText(); assertTrue(stored.startsWith("{\"v\":1")); assertTrue("Royalty" !in stored)
        rule.activityRule.scenario.recreate(); waitTag("lead")

        top(); tap("open_settings"); tap("forget"); find("forget_no"); shot("33-forget"); tap("forget_yes"); waitTag("code")
        assertTrue("news left behind", !File(app.filesDir, "content.bin").exists())
        Origin.file = "sample.bin"
    }
}
