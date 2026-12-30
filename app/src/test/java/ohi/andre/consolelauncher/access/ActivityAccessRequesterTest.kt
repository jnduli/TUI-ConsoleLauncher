package ohi.andre.consolelauncher.access

import androidx.activity.ComponentActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ActivityAccessRequesterTest {
    class TestActivity : ComponentActivity() {
        val requester = ActivityAccessRequester(this)
    }

    private val controller = Robolectric.buildActivity(TestActivity::class.java).setup()
    private val activity = controller.get()
    private var answers = 0

    @Test
    fun specialAccessOpensItsPageAndAnswersOnReturn() {
        assertTrue(activity.requester.request(setOf(Access.NOTIFICATIONS)) { answers++ })
        assertEquals(Access.NOTIFICATIONS.settingsAction, shadowOf(activity).nextStartedActivity.action)
        assertEquals(0, answers)
        assertFalse(activity.requester.request(setOf(Access.CALL)) { answers++ })

        controller.pause().stop().restart().start().resume()
        assertEquals(1, answers)

        controller.pause().resume()
        assertEquals(1, answers)
    }

    @Test
    fun aMissingSettingsPageAnswersStraightAway() {
        shadowOf(activity.application).checkActivities(true)
        activity.requester.request(setOf(Access.NOTIFICATIONS)) { answers++ }
        assertEquals(1, answers)
    }
}
