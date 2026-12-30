package ohi.andre.consolelauncher.managers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import ohi.andre.consolelauncher.BuildConfig
import ohi.andre.consolelauncher.R
import ohi.andre.consolelauncher.managers.xml.XMLPrefsManager.XMLPrefsRoot
import ohi.andre.consolelauncher.tuils.OutputTuils
import ohi.andre.consolelauncher.tuils.Tuils
import ohi.andre.consolelauncher.tuils.interfaces.Reloadable

/**
 * Created by francescoandreuzzi on 17/02/2018.
 */
class ThemeManager(
    private val context: Context,
    private val reloadable: Reloadable,
) {

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_REVERT -> revert()
                ACTION_STANDARD -> standard()
            }
        }
    }

    init {
        val filter = IntentFilter()
        filter.addAction(ACTION_REVERT)
        filter.addAction(ACTION_STANDARD)

        LocalBroadcastManager.getInstance(context.applicationContext).registerReceiver(receiver, filter)
    }

    fun dispose() {
        LocalBroadcastManager.getInstance(context.applicationContext).unregisterReceiver(receiver)
    }

    private fun revert() {
        // Restoring replaces the current colors, so without a backup it would only wipe them.
        val backedUp = listOf(XMLPrefsRoot.THEME, XMLPrefsRoot.SUGGESTIONS).filter { backupOf(it).all.isNotEmpty() }
        if (backedUp.isEmpty()) {
            OutputTuils.sendOutput(context, R.string.theme_old_not_found)
            return
        }

        backedUp.forEach(::restorePrefs)
        reloadable.reload()
    }

    private fun standard() {
        backupPrefs(XMLPrefsRoot.THEME)
        backupPrefs(XMLPrefsRoot.SUGGESTIONS)

        XMLPrefsRoot.THEME.getValues().clear()
        XMLPrefsRoot.SUGGESTIONS.getValues().clear()

        reloadable.addMessage(context.getString(R.string.theme_applied) + Tuils.SPACE + "standard", null)
        reloadable.reload()
    }

    private fun backupOf(root: XMLPrefsRoot) =
        context.getSharedPreferences(root.path + BACKUP_SUFFIX, Context.MODE_PRIVATE)

    private fun backupPrefs(root: XMLPrefsRoot) {
        val live = context.getSharedPreferences(root.path, Context.MODE_PRIVATE)
        val backup = backupOf(root)

        val editor = backup.edit()
        editor.clear()
        for ((key, value) in live.all) {
            if (value is String) editor.putString(key, value)
        }
        editor.apply()
    }

    private fun restorePrefs(root: XMLPrefsRoot) {
        val backup = backupOf(root)

        val list = root.getValues()
        list.clear()
        for ((key, value) in backup.all) {
            if (value is String) list.add(key, value)
        }
    }

    companion object {
        @JvmField
        var ACTION_REVERT: String = BuildConfig.APPLICATION_ID + ".theme_revert"
        @JvmField
        var ACTION_STANDARD: String = BuildConfig.APPLICATION_ID + ".theme_standard"

        private const val BACKUP_SUFFIX = ".old"
    }
}
