package ohi.andre.consolelauncher.managers

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Looper
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import io.mockk.mockk
import io.mockk.verify
import ohi.andre.consolelauncher.R
import ohi.andre.consolelauncher.managers.xml.XMLPrefsManager
import ohi.andre.consolelauncher.managers.xml.XMLPrefsManager.XMLPrefsRoot
import ohi.andre.consolelauncher.managers.xml.options.Theme
import ohi.andre.consolelauncher.tuils.PrivateIOReceiver
import ohi.andre.consolelauncher.tuils.interfaces.Reloadable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ThemeManagerTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val reloadable = mockk<Reloadable>(relaxed = true)
    private val broadcasts = LocalBroadcastManager.getInstance(app)
    private val printed = mutableListOf<String>()
    private lateinit var themes: ThemeManager

    private val custom = "#123456"
    private fun color() = XMLPrefsManager.getColor(Theme.input_color)

    @Before
    fun setUp() {
        // Binds the settings to this test's app; loadCommons() only does that once per process.
        XMLPrefsRoot.values().forEach { it.bindSharedPrefsAndSeedDefaults(app) }
        themes = ThemeManager(app, reloadable)
        XMLPrefsRoot.THEME.getValues().add(Theme.input_color.label(), custom)
        assertEquals(Color.parseColor(custom), color())

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                printed += intent.getCharSequenceExtra(PrivateIOReceiver.TEXT).toString()
            }
        }
        broadcasts.registerReceiver(receiver, IntentFilter(PrivateIOReceiver.ACTION_OUTPUT))
    }

    @After
    fun tearDown() = themes.dispose()

    private fun send(action: String) {
        broadcasts.sendBroadcast(Intent(action))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun withoutABackupOldKeepsTheCurrentColors() {
        send(ThemeManager.ACTION_REVERT)
        assertEquals(Color.parseColor(custom), color())
        assertEquals(listOf(app.getString(R.string.theme_old_not_found)), printed)
        verify(exactly = 0) { reloadable.reload() }
    }

    @Test
    fun oldBringsBackTheColorsStandardReplaced() {
        send(ThemeManager.ACTION_STANDARD)
        assertNotEquals(Color.parseColor(custom), color())

        send(ThemeManager.ACTION_REVERT)
        assertEquals(Color.parseColor(custom), color())
        assertEquals(emptyList<String>(), printed)
    }
}
