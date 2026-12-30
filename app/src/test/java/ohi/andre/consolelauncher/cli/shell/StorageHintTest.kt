package ohi.andre.consolelauncher.cli.shell

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import ohi.andre.consolelauncher.access.Access
import ohi.andre.consolelauncher.access.AccessGate
import ohi.andre.consolelauncher.access.FakeAccessRequester
import ohi.andre.consolelauncher.tuils.PrivateIOReceiver
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StorageHintTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val hint = StorageHint(app, AccessGate(app, FakeAccessRequester(app)) { it() })
    private val actions = mutableListOf<String?>()

    @Before
    fun setUp() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                actions += intent.getStringExtra(PrivateIOReceiver.ACTION)
            }
        }
        LocalBroadcastManager.getInstance(app).registerReceiver(receiver, IntentFilter(PrivateIOReceiver.ACTION_OUTPUT))
    }

    private fun hints(line: String, vararg errors: String, directory: String = "/sdcard"): Int {
        actions.clear()
        hint.onCommand(line, File(directory))
        errors.forEach(hint::onError)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(actions.map { "permissions -grant storage" }, actions)
        return actions.size
    }

    @Test
    fun sharedStorageErrorsOfferStorage() {
        assertEquals(1, hints("ls /sdcard", "ls: /sdcard: Permission denied"))
        assertEquals(1, hints("cd /sdcard/Music", "/system/bin/sh: cd: /sdcard/Music: Permission denied"))
        assertEquals(1, hints("echo a > /sdcard/a", "/system/bin/sh: can't create /sdcard/a: Permission denied"))
        assertEquals(1, hints("mkdir '/sdcard/my dir'", "mkdir: '/sdcard/my dir': Operation not permitted"))
    }

    @Test
    fun relativePathsUseTheCurrentDirectory() {
        assertEquals(1, hints("ls", "ls: .: Permission denied"))
        assertEquals(1, hints("cat notes.txt", "cat: notes.txt: Permission denied"))
        assertEquals(0, hints("cat notes.txt", "cat: notes.txt: Permission denied", directory = "/data"))
    }

    @Test
    fun otherErrorsDoNot() {
        assertEquals(0, hints("ls /data", "ls: /data: Permission denied"))
        assertEquals(0, hints("ls /sdcard/x", "ls: /sdcard/x: No such file or directory"))
        assertEquals(0, hints("ping example.com", "ping: socket: Permission denied"))
        assertEquals(0, hints("dmesg", "dmesg: klogctl: Permission denied"))
        assertEquals(0, hints("./run.sh", "/system/bin/sh: ./run.sh: can't execute: Permission denied"))
    }

    @Test
    fun placesStorageWouldNotOpenDoNot() {
        assertEquals(0, hints("ls /storage", "ls: /storage: Permission denied"))
        assertEquals(0, hints("ls /sdcard/Android/data", "ls: /sdcard/Android/data: Permission denied"))
    }

    @Test
    fun onlyOncePerCommand() {
        val error = "find: /sdcard/a: Permission denied"
        assertEquals(1, hints("find /sdcard", error, error, error))
        assertEquals(1, hints("find /sdcard", error))
    }

    @Test
    fun nothingBeforeTheFirstCommandOrOnceGranted() {
        hint.onError("/system/bin/sh: cd: /sdcard: Permission denied")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, actions.size)

        shadowOf(app).grantPermissions(*Access.STORAGE.permissions.toTypedArray())
        assertEquals(0, hints("ls /sdcard", "ls: /sdcard: Permission denied"))
    }
}
