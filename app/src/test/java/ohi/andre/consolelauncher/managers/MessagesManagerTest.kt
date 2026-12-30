package ohi.andre.consolelauncher.managers

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import ohi.andre.consolelauncher.R
import ohi.andre.consolelauncher.managers.xml.XMLPrefsManager
import ohi.andre.consolelauncher.tuils.PrivateIOReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MessagesManagerTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val tips = app.resources.getStringArray(R.array.tutorial).toList()
    private val printed = mutableListOf<String>()

    @Before
    fun setUp() {
        XMLPrefsManager.loadCommons(app)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                printed += intent.getCharSequenceExtra(PrivateIOReceiver.TEXT).toString()
            }
        }
        LocalBroadcastManager.getInstance(app).registerReceiver(receiver, IntentFilter(PrivateIOReceiver.ACTION_OUTPUT))
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

    private fun MessagesManager.runCommands(count: Int) = repeat(count) {
        afterCmd()
        idle()
    }

    @Test
    fun showsEveryTipOnceInOrder() {
        MessagesManager(app).runCommands(tips.size + 3)
        assertEquals(tips, printed)
        assertFalse(MessagesManager.isShowingFirstTimeTutorial(app))
    }

    @Test
    fun carriesOnAfterARestart() {
        MessagesManager(app).apply { runCommands(2) }.onDestroy()
        assertTrue(MessagesManager.isShowingFirstTimeTutorial(app))
        MessagesManager(app).runCommands(tips.size)
        assertEquals(tips, printed)
    }

    @Test
    fun carriesOnAfterBeingKilled() {
        MessagesManager(app).runCommands(2)
        MessagesManager(app).runCommands(tips.size)
        assertEquals(tips, printed)
    }

    @Test
    fun restartingRightAfterTheLastTipEndsTheTutorial() {
        MessagesManager(app).apply { runCommands(tips.size - 1) }.onDestroy()
        assertFalse(MessagesManager.isShowingFirstTimeTutorial(app))
        assertEquals(tips, printed)
    }

    @Test
    fun aSavedPositionPastTheEndEndsTheTutorial() {
        app.getSharedPreferences("tutorial", 0).edit().putInt("lastTutorialCount", tips.size + 1).commit()
        MessagesManager(app)
        idle()
        assertEquals(emptyList<String>(), printed)
        assertFalse(MessagesManager.isShowingFirstTimeTutorial(app))
    }
}
