package ohi.andre.consolelauncher.managers.launchable

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.browser.customtabs.CustomTabsServiceConnection
import androidx.browser.customtabs.CustomTabsSession

/**
 * Opens web launchers in a Custom Tab of the user's browser, so pages get the browser's own
 * features: zoom, dark mode, extensions, saved logins, site permissions, find in page, downloads.
 *
 * While the launcher is visible, [bind] keeps a connection to the browser's Custom Tabs service
 * and asks it to warm up (start its process and engine in the background), which takes most of
 * the delay out of opening the first tab. [unbind] releases it when the launcher is hidden.
 */
object WebTabs {
    private const val TAG = "WebTabs"

    // Written on the main thread (lifecycle and service callbacks) but read by intentFor, which
    // ActionDispatcher calls from a background thread.
    @Volatile
    private var connection: CustomTabsServiceConnection? = null
    @Volatile
    private var session: CustomTabsSession? = null

    /** Connects to the default browser's Custom Tabs service (or, if it has none, the first browser
     * that does) and warms it up. Does nothing if already bound or no browser supports Custom Tabs. */
    fun bind(context: Context) {
        if (connection != null) return
        val browser = CustomTabsClient.getPackageName(context, null) ?: return

        val newConnection = object : CustomTabsServiceConnection() {
            override fun onCustomTabsServiceConnected(name: ComponentName, client: CustomTabsClient) {
                client.warmup(0)
                session = client.newSession(null)
            }

            override fun onServiceDisconnected(name: ComponentName) {
                // The browser process died; the next launch still works, just without warmup.
                session = null
            }
        }
        try {
            if (CustomTabsClient.bindCustomTabsService(context.applicationContext, browser, newConnection)) {
                connection = newConnection
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "could not bind to $browser's Custom Tabs service", e)
        }
    }

    fun unbind(context: Context) {
        val current = connection ?: return
        connection = null
        session = null
        try {
            context.applicationContext.unbindService(current)
        } catch (e: IllegalArgumentException) {
            // Already unbound, e.g. after the browser was uninstalled.
        }
    }

    /**
     * An intent that opens [url] in a Custom Tab. It is an ordinary ACTION_VIEW intent with extras
     * on top, so a browser without Custom Tabs support simply opens the page as a normal tab.
     * With a warmed-up [session] it targets that browser directly; without one it goes to whatever
     * handles web links.
     */
    fun intentFor(context: Context, url: String): Intent {
        val builder = session?.let { CustomTabsIntent.Builder(it) } ?: CustomTabsIntent.Builder()
        val intent = builder
            .setShowTitle(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_ON)
            .build()
            .intent
            .setData(Uri.parse(url))
        // Started from the launcher activity, the tab opens on top of it in the launcher's own task,
        // so Back returns to the terminal; any other context needs a task of its own.
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return intent
    }
}
