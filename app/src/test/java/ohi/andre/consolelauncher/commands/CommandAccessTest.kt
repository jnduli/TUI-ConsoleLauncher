package ohi.andre.consolelauncher.commands

import android.app.Activity
import android.app.Application
import android.os.Environment
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import ohi.andre.consolelauncher.R
import ohi.andre.consolelauncher.access.Access
import ohi.andre.consolelauncher.commands.main.raw.call
import ohi.andre.consolelauncher.commands.main.raw.cntcts
import ohi.andre.consolelauncher.commands.main.raw.open
import ohi.andre.consolelauncher.commands.main.raw.share
import ohi.andre.consolelauncher.commands.main.raw.tui
import ohi.andre.consolelauncher.commands.main.raw.wacall
import ohi.andre.consolelauncher.managers.ContactManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CommandAccessTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val contacts = mockk<ContactManager> { every { findNumber("mom") } returns "5551234" }
    private val ctx = CommandContext(app, CommandGroup(listOf(call(), wacall(), tui(), cntcts(contacts), open(), share())))
    private val parser = CommandParser(mockk(relaxed = true), contacts)

    private fun access(line: String) = parser.parse(line, ctx)!!.access()

    @Test
    fun aNumberDoesNotNeedContacts() {
        assertEquals(setOf(Access.CALL), access("call 5551234"))
        assertEquals(emptySet<Access>(), access("wacall 5551234"))
    }

    @Test
    fun aNameNeedsContactsAndIsNotLookedUpWithoutThem() {
        assertEquals(setOf(Access.CALL, Access.CONTACT_NAMES), access("call mom"))
        verify(exactly = 0) { contacts.findNumber(any()) }
    }

    @Test
    fun aNameResolvesOnceContactsAreGranted() {
        shadowOf(app).grantPermissions(*Access.CONTACTS.permissions.toTypedArray())
        assertEquals(setOf(Access.CALL), access("call mom"))
        assertEquals("5551234", parser.parse("call mom", ctx)!!.mArgs.single())
    }

    @Test
    fun invalidLinesShowTheirErrorInsteadOfAsking() {
        shadowOf(app).grantPermissions(*Access.CONTACTS.permissions.toTypedArray())
        every { contacts.findNumber("nobody") } returns null
        assertEquals(emptySet<Access>(), access("call"))
        assertEquals(emptySet<Access>(), access("call nobody"))
    }

    @Test
    fun paramsDeclareTheirOwnAccess() {
        assertEquals(setOf(Access.UNINSTALL), access("tui -rm"))
        assertEquals(emptySet<Access>(), access("tui -about"))
    }

    @Test
    fun cntctsAsksOnlyForWhatEachParamNeeds() {
        assertEquals(setOf(Access.CONTACTS), access("cntcts -ls"))
        assertEquals(setOf(Access.CONTACTS_EDIT), access("cntcts -rm mom"))
        assertEquals(setOf(Access.CONTACTS), access("cntcts -l 5551234"))
        assertEquals(emptySet<Access>(), access("cntcts -add"))
    }

    @Test
    fun wacallWithANumberDoesNotTouchContacts() {
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        val ctx = CommandContext(activity, CommandGroup(listOf(wacall())))
        val command = parser.parse("wacall 5551234", ctx)!!
        assertEquals(CommandResult.Output("Calling: 5551234"), command.execResult(ctx))
        assertEquals("https://wa.me/5551234", shadowOf(activity).nextStartedActivity.dataString)
    }

    private fun file(dir: File?, name: String) = File(dir, name).also {
        it.parentFile!!.mkdirs()
        it.writeText("hi")
    }

    @Test
    fun filesOnSharedStorageNeedStorage() {
        val photo = file(Environment.getExternalStorageDirectory(), "my photo.jpg")
        assertEquals(setOf(Access.STORAGE), access("open $photo"))
        assertEquals(setOf(Access.STORAGE), access("share \"$photo\""))
        assertEquals(setOf(Access.STORAGE), access("open /sdcard/photo.jpg"))

        ctx.currentDirectory = Environment.getExternalStorageDirectory()
        assertEquals(setOf(Access.STORAGE), access("open my photo.jpg"))

        shadowOf(app).grantPermissions(*Access.STORAGE.permissions.toTypedArray())
        assertEquals(emptySet<Access>(), access("open $photo"))
        assertEquals(photo, parser.parse("open my photo.jpg", ctx)!!.mArgs.single())
    }

    @Test
    fun ownFolderAndSystemFilesDoNotNeedStorage() {
        val own = file(app.getExternalFilesDir("t-ui"), "ui.xml")
        assertEquals(emptySet<Access>(), access("open $own"))
        assertEquals(own, parser.parse("open $own", ctx)!!.mArgs.single())
        assertEquals(emptySet<Access>(), access("open /etc/hosts"))
        val outside = File(Environment.getExternalStorageDirectory(), "photo.jpg").relativeTo(own.parentFile!!)
        // Starts in our folder, but ".." leaves it.
        assertEquals(setOf(Access.STORAGE), access("open ${own.parent}/$outside"))
    }

    @Test
    fun aCommandWithoutItsOptionShowsHelp() {
        val result = parser.parse("tui", ctx)!!.execResult(ctx)
        assertEquals(CommandResult.Output(app.getString(R.string.help_tui)), result)
    }
}
