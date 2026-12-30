package ohi.andre.consolelauncher.managers

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Contacts
import it.andreuzzi.comparestring2.StringableObject
import ohi.andre.consolelauncher.access.Access
import ohi.andre.consolelauncher.tuils.Tuils
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Looks up the phone's contacts. Never asks for contacts access: without it there are simply no
 * contacts, and they're loaded on first use once it's granted.
 */
class ContactManager(private val context: Context) {

    /** Null until loaded. Replaced as a whole, so readers never see a half-loaded list. */
    @Volatile
    private var loaded: List<Contact>? = null

    init {
        refreshContacts()
    }

    /** Reloads contacts in the background. */
    fun refreshContacts() {
        if (Access.CONTACTS.isGranted(context)) thread { loadContacts() }
    }

    /** Reloads contacts on this thread. */
    @Synchronized
    fun loadContacts() {
        val columns = arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.IS_SUPER_PRIMARY)
        val rows = context.contentResolver
            .query(Phone.CONTENT_URI, columns, null, null, Phone.DISPLAY_NAME + " ASC")
            .mapRows { PhoneRow(getInt(0), getString(1), getString(2), getInt(3) > 0) }

        loaded = rows
            .filter { !it.name.isNullOrEmpty() && !it.number.isNullOrEmpty() }
            .groupBy { it.contactId }
            .values
            .map { ofContact ->
                // The same number is often saved twice with different spacing.
                val distinct = ofContact.distinctBy { it.normalized }
                val primary = ofContact.firstOrNull { it.isPrimary }?.normalized
                val default = distinct.indexOfFirst { it.normalized == primary }.coerceAtLeast(0)
                Contact(distinct.first().name!!, distinct.map { it.number!! }, default)
            }
            .sorted()
    }

    private class PhoneRow(val contactId: Int, val name: String?, val number: String?, val isPrimary: Boolean) {
        val normalized = number?.replace(Tuils.SPACE, Tuils.EMPTYSTRING)
    }

    fun getContacts(): List<Contact> {
        loaded?.let { return it }
        return synchronized(this) {
            if (loaded == null && Access.CONTACTS.isGranted(context)) loadContacts()
            loaded.orEmpty()
        }
    }

    fun listNamesAndNumbers(): MutableList<String> = getContacts().mapTo(mutableListOf()) { contact ->
        contact.name + contact.numbers.joinToString("") { Tuils.NEWLINE + "\t" + it }
    }

    fun findNumber(name: String): String? =
        getContacts().firstOrNull { it.name.equals(name, ignoreCase = true) }?.numbers?.first()

    /** Details of the contact with this exact number, or null if there isn't one. */
    fun about(phone: String): Details? {
        val id = context.contentResolver
            .query(Phone.CONTENT_URI, arrayOf(Phone.CONTACT_ID), Phone.NUMBER + " = ?", arrayOf(phone), null)
            .mapRows { getString(0) }.firstOrNull() ?: return null

        val columns = arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TIMES_CONTACTED)
        val rows = context.contentResolver
            .query(Phone.CONTENT_URI, columns, Phone.CONTACT_ID + " = ?", arrayOf(id), null)
            .mapRows { Triple(getString(0), getString(1), getInt(2)) }
        if (rows.isEmpty()) return null

        return Details(id, rows.first().first, rows.map { it.second }, rows.maxOf { it.third })
    }

    /** Deletes the contact with this exact number. False if there isn't one. */
    fun delete(phone: String): Boolean {
        val uri = fromPhone(phone) ?: return false
        return context.contentResolver.delete(uri, null, null) > 0
    }

    /** The contact with this exact number, for use in intents. */
    fun fromPhone(phone: String): Uri? {
        val name = context.contentResolver
            .query(Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME), Phone.NUMBER + " = ?", arrayOf(phone), null)
            .mapRows { getString(0) }.firstOrNull() ?: return null

        val columns = arrayOf(Contacts._ID, Contacts.LOOKUP_KEY)
        return context.contentResolver
            .query(Contacts.CONTENT_URI, columns, Contacts.DISPLAY_NAME + " = ?", arrayOf(name), null)
            .mapRows { Contacts.getLookupUri(getLong(0), getString(1)) }.firstOrNull()
    }

    /** Reads every row and closes the cursor. Columns are in the order they were asked for. */
    private fun <T> Cursor?.mapRows(read: Cursor.() -> T): List<T> =
        this?.use { cursor -> List(cursor.count) { cursor.moveToPosition(it); cursor.read() } }.orEmpty()

    class Details(
        @JvmField val id: String,
        @JvmField val name: String?,
        @JvmField val numbers: List<String?>,
        @JvmField val timesContacted: Int,
    )

    /** @param selectedNumber index in [numbers] of the one to use. */
    class Contact(val name: String, val numbers: List<String>, var selectedNumber: Int) :
        Comparable<Contact>, StringableObject {

        private val lowercaseName = name.lowercase(Locale.getDefault())

        override fun getLowercaseString(): String = lowercaseName

        override fun getString(): String = name

        // Only the first letter counts, which keeps the order Android returned within each letter.
        override fun compareTo(other: Contact): Int = name[0].uppercaseChar() - other.name[0].uppercaseChar()
    }
}
