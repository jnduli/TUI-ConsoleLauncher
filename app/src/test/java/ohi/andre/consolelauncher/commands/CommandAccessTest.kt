package ohi.andre.consolelauncher.commands

import android.app.Application
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import ohi.andre.consolelauncher.access.Access
import ohi.andre.consolelauncher.commands.main.raw.call
import ohi.andre.consolelauncher.commands.main.raw.tui
import ohi.andre.consolelauncher.commands.main.raw.wacall
import ohi.andre.consolelauncher.managers.ContactManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CommandAccessTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val ctx = CommandContext(app, CommandGroup(listOf(call(), wacall(), tui())))
    private val contacts = mockk<ContactManager> { every { findNumber("mom") } returns "5551234" }
    private val parser = CommandParser(mockk(relaxed = true), contacts)

    private fun access(line: String) = parser.parse(line, ctx)!!.access()

    @Test
    fun aNumberDoesNotNeedContacts() {
        assertEquals(setOf(Access.CALL), access("call 5551234"))
        assertEquals(emptySet<Access>(), access("wacall 5551234"))
    }

    @Test
    fun aNameNeedsContactsAndIsNotLookedUpWithoutThem() {
        assertEquals(setOf(Access.CALL, Access.CONTACTS), access("call mom"))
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
}
