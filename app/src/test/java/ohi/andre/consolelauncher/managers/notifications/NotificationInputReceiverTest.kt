package ohi.andre.consolelauncher.managers.notifications

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Looper
import androidx.core.app.RemoteInput
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import ohi.andre.consolelauncher.MainManager
import ohi.andre.consolelauncher.tuils.PrivateIOReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NotificationInputReceiverTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    /** Sends [intent] to a registered receiver and returns the commands T-UI was told to run. */
    private fun commandsRunBy(intent: Intent): List<String?> {
        val ran = mutableListOf<String?>()
        val exec = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                ran += intent.getStringExtra(MainManager.CMD)
            }
        }
        LocalBroadcastManager.getInstance(app).registerReceiver(exec, IntentFilter(MainManager.ACTION_EXEC))
        NotificationInputReceiver.register(app)
        app.sendBroadcast(intent)
        shadowOf(Looper.getMainLooper()).idle()
        return ran
    }

    @Test
    fun tapCommandRuns() {
        assertEquals(listOf("status"), commandsRunBy(NotificationInputReceiver.commandIntent(app, "status")))
    }

    @Test
    fun replyRuns() {
        val intent = NotificationInputReceiver.commandIntent(app, null)
        val reply = Bundle().apply { putCharSequence(PrivateIOReceiver.TEXT, "ls") }
        RemoteInput.addResultsToIntent(arrayOf(RemoteInput.Builder(PrivateIOReceiver.TEXT).build()), intent, reply)
        assertEquals(listOf("ls"), commandsRunBy(intent))
    }

    @Test
    fun receiverIsNotExported() {
        NotificationInputReceiver.register(app)
        val registered = shadowOf(app).registeredReceivers.single { it.broadcastReceiver is NotificationInputReceiver }
        assertTrue(registered.flags and Context.RECEIVER_NOT_EXPORTED != 0)
    }

    @Test
    fun launcherOnlyRunsCommandsFromOurNotification() {
        assertEquals("status", NotificationInputReceiver.commandFrom(NotificationInputReceiver.homeIntent("status")))

        val forged = Intent(Intent.ACTION_MAIN).putExtra(PrivateIOReceiver.TEXT, "call 5551234")
        assertNull(NotificationInputReceiver.commandFrom(forged))
        assertNull(NotificationInputReceiver.commandFrom(NotificationInputReceiver.homeIntent(null)))
    }
}
