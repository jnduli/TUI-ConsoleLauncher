package ohi.andre.consolelauncher.commands

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.provider.Settings
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import io.mockk.mockk
import ohi.andre.consolelauncher.access.Access
import ohi.andre.consolelauncher.access.AccessGate
import ohi.andre.consolelauncher.access.FakeAccessRequester
import ohi.andre.consolelauncher.commands.main.raw.permissions
import ohi.andre.consolelauncher.tuils.PrivateIOReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PermissionsCommandTest {
    private val app = RuntimeEnvironment.getApplication()
    private val activity = Robolectric.buildActivity(Activity::class.java).get()
    private val requester = FakeAccessRequester(app)
    private val command = permissions(AccessGate(app, requester) { done -> done() })
    private val ctx = CommandContext(activity, CommandGroup(listOf(command)))
    private val parser = CommandParser(mockk(relaxed = true), null)

    /** Text to tap action, for everything sent to the terminal. */
    private val printed = mutableListOf<Pair<String, String?>>()

    @Before
    fun setUp() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val text = intent.getCharSequenceExtra(PrivateIOReceiver.TEXT).toString()
                printed += text to intent.getStringExtra(PrivateIOReceiver.ACTION)
            }
        }
        LocalBroadcastManager.getInstance(app).registerReceiver(receiver, IntentFilter(PrivateIOReceiver.ACTION_OUTPUT))
    }

    private fun run(line: String): CommandResult {
        val command = parser.parse(line, ctx)!!
        assertEquals(emptySet<Access>(), command.access())
        return command.execResult(ctx).also { shadowOf(Looper.getMainLooper()).idle() }
    }

    @Test
    fun listsEverythingAndOffersWhatIsMissing() {
        shadowOf(app).grantPermissions(*Access.CALL.permissions.toTypedArray())
        assertTrue(run("permissions") is CommandResult.Output)

        assertEquals(permissions.Entry.values().size, printed.size)
        assertTrue("calls: granted (call)" to null in printed)
        assertEquals("permissions -grant storage", printed.single { it.first.startsWith("storage: [grant]") }.second)
    }

    @Test
    fun grantAsksAndReports() {
        assertEquals(CommandResult.Empty, run("permissions -grant storage"))
        assertEquals(listOf(setOf(Access.STORAGE)), requester.requests)

        requester.grant(Access.STORAGE)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("storage: granted" to null), printed)
    }

    @Test
    fun aDenialPointsToSettings() {
        run("permissions -grant storage")
        requester.grant()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(printed.single().first.endsWith("permissions -settings"))
    }

    @Test
    fun unknownNamesListTheRealOnes() {
        val error = run("permissions -grant files") as CommandResult.Error
        assertTrue(error.text.contains("contacts, calls, location, storage, phone, notifications"))
    }

    @Test
    fun settingsOpensOurPage() {
        run("permissions -settings")
        val intent = shadowOf(activity).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
        assertEquals("package:${app.packageName}", intent.dataString)
    }
}
