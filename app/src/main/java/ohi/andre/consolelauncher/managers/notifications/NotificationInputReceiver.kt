package ohi.andre.consolelauncher.managers.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import ohi.andre.consolelauncher.BuildConfig
import ohi.andre.consolelauncher.MainManager
import ohi.andre.consolelauncher.tuils.PrivateIOReceiver
import java.util.UUID

/**
 * Runs commands sent from T-UI's own notification: a typed reply, or the command set for tapping it.
 *
 * Commands run with T-UI's permissions, so other apps must not be able to send them. The receiver
 * isn't exported, and commands that arrive through the launcher activity, which has to be, carry a
 * secret (see [homeIntent]).
 */
class NotificationInputReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val cmd = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(PrivateIOReceiver.TEXT)?.toString()
            ?: intent.getStringExtra(PrivateIOReceiver.TEXT)
            ?: return

        LocalBroadcastManager.getInstance(context.applicationContext).sendBroadcast(
            Intent(MainManager.ACTION_EXEC)
                .putExtra(MainManager.CMD, cmd)
                .putExtra(MainManager.CMD_COUNT, MainManager.commandCount)
        )
    }

    companion object {
        private const val ACTION = BuildConfig.APPLICATION_ID + ".action_notification_cmd"
        private const val EXTRA_SECRET = BuildConfig.APPLICATION_ID + ".secret"

        /** New for each process, which is also as long as the notification lives. */
        private val secret = UUID.randomUUID().toString()

        fun register(context: Context) = NotificationInputReceiver().also {
            ContextCompat.registerReceiver(context, it, IntentFilter(ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        }

        /** Runs [cmd] without opening T-UI. A null [cmd] is for replies, which bring their own text. */
        @JvmStatic
        fun commandIntent(context: Context, cmd: String?): Intent =
            Intent(ACTION).setPackage(context.packageName).putExtra(PrivateIOReceiver.TEXT, cmd)

        /** Opens the home screen, and runs [cmd] there if T-UI is the launcher. */
        @JvmStatic
        fun homeIntent(cmd: String?): Intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .apply {
                if (!cmd.isNullOrEmpty()) putExtra(PrivateIOReceiver.TEXT, cmd).putExtra(EXTRA_SECRET, secret)
            }

        /** The command in an intent made by [homeIntent], or null if another app made it. */
        fun commandFrom(intent: Intent): String? =
            if (intent.getStringExtra(EXTRA_SECRET) == secret) intent.getStringExtra(PrivateIOReceiver.TEXT) else null
    }
}
