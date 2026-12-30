package ohi.andre.consolelauncher.access

import android.app.Application
import android.content.Context
import org.robolectric.Shadows.shadowOf

/** Records requests, and answers them when the test says so. */
class FakeAccessRequester(private val app: Context) : AccessRequester {
    override var canPrompt = true
    var explain = false
    val requests = mutableListOf<Set<Access>>()
    private var pending: (() -> Unit)? = null

    override fun shouldExplain(access: Access) = explain

    override fun request(access: Set<Access>, onAnswered: () -> Unit): Boolean {
        if (pending != null) return false
        requests += access
        pending = onAnswered
        return true
    }

    /** Grants [access] and closes the dialog. With no arguments, it's a denial or a dismissal. */
    fun grant(vararg access: Access) {
        access.forEach { shadowOf(app as Application).grantPermissions(*it.permissions.toTypedArray()) }
        pending.also { pending = null }!!.invoke()
    }
}
