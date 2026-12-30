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
    private val loaded = mutableListOf<Set<Access>>()
    private val gate = AccessGate(app, requester) { granted, done -> loaded += granted; done() }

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
        assertFalse(run(Access.CALL, Access.CONTACTS))
        requester.grant(Access.CALL, Access.CONTACTS)

        assertEquals(listOf(setOf(Access.CALL, Access.CONTACTS)), loaded)
        assertEquals(1, reruns)
        assertTrue(printed.isEmpty())
        assertTrue(run(Access.CALL, Access.CONTACTS))
    }

    @Test
    fun onlyMissingAccessIsRequested() {
        shadowOf(app).grantPermissions(*Access.CALL.permissions.toTypedArray())
        run(Access.CALL, Access.CONTACTS)
        assertEquals(listOf(setOf(Access.CONTACTS)), requester.requests)
    }

    @Test
    fun denyingOrDismissingPrintsWhatStillWorksAndDoesNotRerun() {
        run(Access.CALL, Access.CONTACTS)
        requester.grant(Access.CALL)

        assertEquals("call mom needs contacts to look up names. Numbers still work.", output().text)
        assertEquals(null, output().action)
        assertEquals(0, reruns)
    }

    @Test
    fun afterADenialTheReasonComesFirstAndTappingItAsks() {
        requester.explain = true
        run(Access.CONTACTS)
        assertTrue(requester.requests.isEmpty())
        assertEquals("call mom", output().action)

        run(Access.CONTACTS)
        assertEquals(1, requester.requests.size)
    }

    @Test
    fun aRerunNeverAsksAgain() {
        assertFalse(run(Access.CONTACTS, isRerun = true))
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
        run(Access.CONTACTS, line = "wacall mom")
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
}
