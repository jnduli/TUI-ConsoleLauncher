package ohi.andre.consolelauncher.managers

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import ohi.andre.consolelauncher.access.Access
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
class ContactManagerTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    class FakeContacts : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor {
            val columns = projection!!
            return MatrixCursor(columns).apply {
                rows.forEach { row -> addRow(columns.map { row[it] }) }
            }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
    }

    @Before
    fun setUp() {
        Robolectric.buildContentProvider(FakeContacts::class.java).create(ContactsContract.AUTHORITY)
        rows = listOf(
            row(1, "Ann", "111"),
            row(2, "Mom", "222 333"),
            row(2, "Mom", "222333"),
            row(2, "Mom", "444"),
            row(3, "Zoe", "555"),
        )
    }

    private fun row(id: Int, name: String?, number: String?, primary: Boolean = false) = mapOf(
        Phone.CONTACT_ID to id,
        Phone.DISPLAY_NAME to name,
        Phone.NUMBER to number,
        Phone.IS_SUPER_PRIMARY to if (primary) 1 else 0,
    )

    private fun manager() = ContactManager(app)

    private fun grant() = shadowOf(app).grantPermissions(*Access.CONTACTS.permissions.toTypedArray())

    @Test
    fun withoutAccessThereAreNoContactsAndNothingFails() {
        assertEquals(0, manager().getContacts().size)
        assertNull(manager().findNumber("mom"))
    }

    @Test
    fun numbersAreGroupedByContactWithoutRepeats() {
        grant()
        val contacts = manager().getContacts()
        assertEquals(listOf("Ann", "Mom", "Zoe"), contacts.map { it.name })
        assertEquals(listOf("222 333", "444"), contacts[1].numbers)
    }

    @Test
    fun namesAreFoundIgnoringCase() {
        grant()
        assertEquals("222 333", manager().findNumber("mom"))
        assertNull(manager().findNumber("nobody"))
    }

    @Test
    fun accessGrantedLaterIsPickedUp() {
        val manager = manager()
        assertNull(manager.findNumber("ann"))
        grant()
        assertEquals("111", manager.findNumber("ann"))
    }

    @Test
    fun listShowsEachNumberUnderItsName() {
        grant()
        assertEquals("Mom\n\t222 333\n\t444", manager().listNamesAndNumbers()[1])
    }

    @Test
    fun lastContactKeepsAllItsNumbersTogether() {
        grant()
        rows = listOf(row(1, "Ann", "111"), row(2, "Zoe", "222"), row(2, "Zoe", "333"))
        assertEquals(listOf(listOf("111"), listOf("222", "333")), manager().getContacts().map { it.numbers })
    }

    @Test
    fun rowsWithoutANameOrNumberAreSkipped() {
        grant()
        rows = listOf(row(1, null, "111"), row(2, "Bob", null), row(3, "Zoe", "333"))
        assertEquals(listOf("Zoe"), manager().getContacts().map { it.name })
    }

    @Test
    fun primaryNumberIsSelected() {
        grant()
        rows = listOf(row(1, "Ann", "111"), row(1, "Ann", "222", primary = true), row(2, "Zoe", "333"))
        assertEquals(1, manager().getContacts().first().selectedNumber)
    }

    companion object {
        private var rows: List<Map<String, Any?>> = emptyList()
    }
}
