package ohi.andre.consolelauncher.access

import android.app.Application
import ohi.andre.consolelauncher.commands.CommandResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AccessGateTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val requester = FakeAccessRequester(app)
    private var loads = 0
    private val gate = AccessGate(app, requester) { done -> loads++; done() }

    private val printed = mutableListOf<CommandResult>()
    private var reruns = 0

    private fun run(vararg required: Access, line: String = "call mom", isRerun: Boolean = false): Boolean =
        gate.allows(line, required.toSet(), isRerun, { printed += it }) { reruns++ }

    private fun output() = printed.single() as CommandResult.Output

    @Test
    fun nothingRequiredRunsStraightAway() {
        assertTrue(run())
        assertTrue(requester.requests.isEmpty())
    }

    @Test
    fun grantingLoadsDataThenRerunsOnce() {
        assertFalse(run(Access.CALL, Access.CONTACT_NAMES))
        requester.grant(Access.CALL, Access.CONTACT_NAMES)

        assertEquals(1, loads)
        assertEquals(1, reruns)
        assertTrue(printed.isEmpty())
        assertTrue(run(Access.CALL, Access.CONTACT_NAMES))
    }

    @Test
    fun onlyMissingAccessIsRequested() {
        shadowOf(app).grantPermissions(*Access.CALL.permissions.toTypedArray())
        run(Access.CALL, Access.CONTACT_NAMES)
        assertEquals(listOf(setOf(Access.CONTACT_NAMES)), requester.requests)
    }

    @Test
    fun denyingOrDismissingPrintsWhatStillWorksAndDoesNotRerun() {
        run(Access.CALL, Access.CONTACT_NAMES)
        requester.grant(Access.CALL)

        assertEquals("call mom needs contacts to look up names. Numbers still work.\nSee: permissions", output().text)
        assertEquals(null, output().action)
        assertEquals(0, reruns)
    }

    @Test
    fun afterADenialTheReasonComesFirstAndTappingItAsks() {
        requester.explain = true
        run(Access.CONTACT_NAMES)
        assertTrue(requester.requests.isEmpty())
        assertEquals("call mom", output().action)

        run(Access.CONTACT_NAMES)
        assertEquals(1, requester.requests.size)
    }

    @Test
    fun aRerunNeverAsksAgain() {
        assertFalse(run(Access.CONTACT_NAMES, isRerun = true))
        assertTrue(requester.requests.isEmpty())
        assertTrue(printed.single() is CommandResult.Error)
    }

    @Test
    fun offScreenPrintsGrantLineInsteadOfAsking() {
        requester.canPrompt = false
        run(Access.CALL)
        run(Access.CALL)
        assertTrue(requester.requests.isEmpty())
        assertEquals(2, printed.size)
    }

    @Test
    fun secondRequestWhileOneIsOpenIsNotStacked() {
        run(Access.CALL)
        run(Access.CONTACT_NAMES, line = "wacall mom")
        assertEquals(1, requester.requests.size)
        assertEquals(1, printed.size)
    }

    @Test
    fun missingInstallAccessIsReportedAsOurBug() {
        shadowOf(app).denyPermissions(*Access.UNINSTALL.permissions.toTypedArray())
        assertFalse(run(Access.UNINSTALL, line = "uninstall maps"))
        assertTrue(requester.requests.isEmpty())
        assertTrue((printed.single() as CommandResult.Error).text.contains("REQUEST_DELETE_PACKAGES"))
    }

    @Test
    fun tappingAStatusRowAsksEvenAfterADenial() {
        requester.explain = true
        assertEquals("weather needs your location. Approximate is enough.\n[grant]", gate.prompt("weather", Access.LOCATION))

        gate.request(mapOf(Access.LOCATION to "weather")) { printed += it }
        assertEquals(listOf(setOf(Access.LOCATION)), requester.requests)
        requester.grant()
        assertEquals("weather needs your location. Approximate is enough.\nSee: permissions", output().text)
    }

    @Test
    fun aRowMissingTwoThingsAsksTogetherAndReportsEachDenialByName() {
        gate.request(mapOf(Access.LOCATION to "Wi-Fi name", Access.PHONE_STATE to "mobile network type")) { printed += it }
        assertEquals(listOf(setOf(Access.LOCATION, Access.PHONE_STATE)), requester.requests)

        requester.grant(Access.LOCATION)
        assertTrue(output().text.startsWith("mobile network type needs phone access."))
    }

    @Test
    fun specialAccessGivesTheReasonBeforeLeavingForSettings() {
        run(Access.NOTIFICATIONS, line = "reply -to maps hi")
        assertTrue(requester.requests.isEmpty())
        assertEquals("reply -to maps hi", output().action)

        run(Access.NOTIFICATIONS, line = "reply -to maps hi")
        assertEquals(listOf(setOf(Access.NOTIFICATIONS)), requester.requests)
    }

    @Test
    fun offScreenRequestsOfferTheLineInsteadOfAsking() {
        requester.canPrompt = false
        gate.request(mapOf(Access.STORAGE to "storage"), line = "permissions -grant storage") { printed += it }
        assertTrue(requester.requests.isEmpty())
        assertEquals("permissions -grant storage", output().action)
    }
}
