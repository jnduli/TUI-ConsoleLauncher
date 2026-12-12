package ohi.andre.consolelauncher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import ohi.andre.consolelauncher.managers.launchable.WebLauncher
import ohi.andre.consolelauncher.managers.launchable.WebTabs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class WebTabActivityTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private val search = WebLauncher("google", "https://google.com/search?q=%s")

    private fun intent(url: String) = WebTabActivity.intentFor(app, search, url)

    /** WebTabs outlives a test, but Robolectric restarts the clock for each one. */
    @Before
    fun forgetMinimizedTabs() {
        WebTabs.lastMinimizedAt = null
    }

    @Test
    fun tabOpensInTheHostsTaskAndClosingItFinishesTheHost() {
        val controller = Robolectric.buildActivity(WebTabActivity::class.java, intent("https://a.com")).setup()
        val host = controller.get()

        val tab = shadowOf(host).nextStartedActivity
        assertEquals("https://a.com", tab.dataString)
        assertEquals(0, tab.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        assertFalse(host.isFinishing)

        controller.pause().resume()
        waitForMinimizeReport()
        assertNull(shadowOf(host).nextStartedActivity)
        assertTrue(host.isFinishing)
    }

    @Test
    fun minimizingTheTabKeepsTheHost() {
        val controller = Robolectric.buildActivity(WebTabActivity::class.java, intent("https://a.com")).setup()

        controller.pause().resume()
        WebTabs.callback.onMinimized(Bundle())
        waitForMinimizeReport()
        assertFalse(controller.get().isFinishing)

        // Expanded again, then closed.
        WebTabs.callback.onUnminimized(Bundle())
        controller.pause().resume()
        waitForMinimizeReport()
        assertTrue(controller.get().isFinishing)
    }

    private fun waitForMinimizeReport() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6))

    @Test
    fun eachLauncherHasItsOwnTaskSharedByItsSearches() {
        assertEquals(intent("https://a.com").data, intent("https://b.com").data)

        val other = WebLauncher("other", search.url)
        assertNotEquals(intent("https://a.com").data, WebTabActivity.intentFor(app, other, "https://a.com").data)
    }
}
