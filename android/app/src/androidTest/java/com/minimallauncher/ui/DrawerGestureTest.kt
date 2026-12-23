package com.minimallauncher.ui

import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.rules.TestName
import com.minimallauncher.service.Touch
import com.minimallauncher.service.skipGuide
import com.minimallauncher.service.touchApp
import com.minimallauncher.service.saveDeviceScreenshot
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real-device check of the app list gestures: swipe up on home opens the
 * list; swipe down closes it from the top of the screen or when the list is
 * at its top; a swipe down on a scrolled list scrolls it instead.
 *
 * The list is "open" when the accessibility tree has its search box: while
 * closed it stays mounted under home but is hidden from accessibility.
 */
@RunWith(AndroidJUnit4::class)
class DrawerGestureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val ui: UiAutomation = instrumentation.uiAutomation
    private val pkg = instrumentation.targetContext.packageName
    private val metrics = instrumentation.targetContext.resources.displayMetrics
    private val w = metrics.widthPixels
    private val h = metrics.heightPixels

    private fun shell(cmd: String): String {
        val pfd: ParcelFileDescriptor = ui.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    private var lastDump = ""

    // Reads the screen through the test's own UiAutomation: the
    // uiautomator command can't connect while the test holds it.
    private fun screenXml(): String {
        val out = StringBuilder()
        fun walk(node: AccessibilityNodeInfo?) {
            if (node == null) return
            // The closed list is slid off screen: skip what can't be seen.
            if (!node.isVisibleToUser) return
            node.text?.let { out.append("text=\"").append(it).append("\" ") }
            node.contentDescription?.let { out.append("content-desc=\"").append(it).append("\" ") }
            if (node.isScrollable) out.append("scrollable=\"true\" ")
            for (i in 0 until node.childCount) walk(node.getChild(i))
        }
        walk(ui.rootInActiveWindow)
        lastDump = out.toString()
        return lastDump
    }

    /** What was on screen, for failure messages. */
    private fun seen(): String =
        lastDump.take(1200) + " | top: " + shell("dumpsys activity activities").lineSequence()
            .firstOrNull { "ResumedActivity" in it }?.trim()

    private fun check(message: String, ok: Boolean) {
        if (!ok) {
            saveDeviceScreenshot(ui, instrumentation.targetContext, "drawer", testName.methodName)
            fail("$message. Seen: ${seen()}")
        }
    }

    @get:Rule
    val testName = TestName()

    private fun listOpen(xml: String = screenXml()) = xml.contains("Search apps", ignoreCase = true)

    private fun waitFor(timeoutMs: Long, check: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (check()) return true
            SystemClock.sleep(300)
        }
        return check()
    }

    private fun swipe(x: Int, y1: Double, y2: Double, ms: Int = 300) {
        shell("input swipe $x ${(h * y1).toInt()} $x ${(h * y2).toInt()} $ms")
        // Let the spring settle.
        SystemClock.sleep(900)
    }

    private fun openList() {
        swipe(w / 2, 0.8, 0.2)
        check("Swipe up on home did not open the app list", waitFor(5_000) { listOpen() })
    }

    @Before
    fun startOnHome() {
        skipGuide(instrumentation.targetContext)
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        // No force-stop: the tests run inside the app's own process.
        shell("am start -W -n $pkg/.MainActivity")
        if (waitFor(3_000) { listOpen() }) shell("input keyevent KEYCODE_BACK")
        check(
            "Home screen did not show",
            waitFor(20_000) { screenXml().let { it.contains("All apps", ignoreCase = true) && !listOpen(it) } },
        )
    }

    @Test
    fun swipeDownFromTopOfScreenCloses() {
        openList()
        swipe(w / 2, 0.08, 0.75)
        check("Swipe down from the top did not close the list", waitFor(4_000) { !listOpen() })
    }

    @Test
    fun swipeDownOnListAtTopCloses() {
        openList()
        swipe(w / 2, 0.45, 0.95)
        check("Swipe down on the list at its top did not close it", waitFor(4_000) { !listOpen() })
    }

    /** A busy phone can hand over a whole swipe as one movement, just before the finger lifts. */
    private fun swipeInOneStep(y1: Double, y2: Double) {
        val x = w / 2f
        touchApp(
            instrumentation,
            Touch(MotionEvent.ACTION_DOWN, x, (h * y1).toFloat(), 0),
            Touch(MotionEvent.ACTION_MOVE, x, (h * y2).toFloat(), 200),
            Touch(MotionEvent.ACTION_UP, x, (h * y2).toFloat(), 300),
        )
        SystemClock.sleep(900)
    }

    @Test
    fun swipesInOneStepOpenAndClose() {
        swipeInOneStep(0.8, 0.2)
        check("A swipe up in one step did not open the list", waitFor(4_000) { listOpen() })
        swipeInOneStep(0.08, 0.75)
        check("A swipe down in one step did not close the list", waitFor(4_000) { !listOpen() })
    }

    @Test
    fun swipeRightOpensThePhone() {
        val y = h / 2
        shell("input swipe ${w * 3 / 10} $y ${w * 9 / 10} $y 300")
        check("Swipe right on home did not open the phone app", waitFor(8_000) { ui.rootInActiveWindow?.packageName?.let { it != pkg } == true })
    }

    @Test
    fun smallSwipeDownSpringsBack() {
        openList()
        swipe(w / 2, 0.45, 0.52, 600)
        SystemClock.sleep(600)
        check("A small slow swipe closed the list", listOpen())
    }

    @Test
    fun swipeDownOnScrolledListScrollsInstead() {
        openList()
        val scrollable = Regex("""scrollable="true"""").containsMatchIn(screenXml())
        assumeTrue("Too few apps on this device to scroll the list", scrollable)
        // Scroll well down, then swipe down from the middle: the list
        // scrolls back but stays open.
        swipe(w / 2, 0.9, 0.3, 400)
        swipe(w / 2, 0.9, 0.3, 400)
        swipe(w / 2, 0.45, 0.6, 500)
        check("Swipe down on a scrolled list closed it", listOpen())
        // From the top of the screen it still closes.
        swipe(w / 2, 0.08, 0.75)
        check("Swipe down from the top did not close a scrolled list", waitFor(4_000) { !listOpen() })
    }

    @Test
    fun backClosesListAndSwipeUpOpensAgain() {
        openList()
        shell("input keyevent KEYCODE_BACK")
        check("Back did not close the list", waitFor(4_000) { !listOpen() })
        openList()
    }

    @Test
    fun noCrashWhileSwiping() {
        shell("logcat -c")
        repeat(3) {
            openList()
            // 150 ms flicks did not always register on the Android 14 emulator.
            swipe(w / 2, 0.08, 0.75, 250)
            check("Quick swipe down did not close the list", waitFor(4_000) { !listOpen() })
        }
        val log = shell("logcat -d -b crash")
        check("Crash while swiping:\n$log", pkg !in log)
    }
}
