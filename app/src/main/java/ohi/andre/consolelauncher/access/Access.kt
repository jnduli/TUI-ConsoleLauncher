package ohi.andre.consolelauncher.access

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ohi.andre.consolelauncher.R

/**
 * Every kind of access T-UI can need, named by what it means to the user.
 *
 * Features declare entries from here; only [AccessGate] asks for them. Rules that differ between
 * Android versions belong in this file and nowhere else.
 *
 * @param since the first SDK that has the permission. Older versions don't need it.
 * @param anyIsEnough whether one of [permissions] is enough. They're still all requested.
 * @param settingsAction opens the settings page where the user turns on [Kind.SPECIAL] access.
 * @param reason completes "`<command>` needs ...", saying what it's for and what works without it.
 */
enum class Access(
    val kind: Kind,
    val permissions: List<String>,
    @StringRes val reason: Int,
    private val since: Int = Build.VERSION_CODES.BASE,
    private val anyIsEnough: Boolean = false,
    val settingsAction: String? = null,
) {
    CONTACTS(Kind.RUNTIME, listOf(Manifest.permission.READ_CONTACTS), R.string.access_contacts),
    CONTACTS_EDIT(
        Kind.RUNTIME,
        listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS),
        R.string.access_contacts_edit,
    ),

    /** For arguments that take a name or a number, so the reason can say that numbers still work. */
    CONTACT_NAMES(Kind.RUNTIME, listOf(Manifest.permission.READ_CONTACTS), R.string.access_contact_names),
    CALL(Kind.RUNTIME, listOf(Manifest.permission.CALL_PHONE), R.string.access_call),
    LOCATION(
        Kind.RUNTIME,
        // Both, because phones without a network location provider only have GPS, which needs precise.
        listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
        R.string.access_location,
        anyIsEnough = true,
    ),
    STORAGE(
        Kind.RUNTIME,
        listOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
        R.string.access_storage,
    ),
    PHONE_STATE(Kind.RUNTIME, listOf(Manifest.permission.READ_PHONE_STATE), R.string.access_phone_state),
    NOTIFICATIONS(
        Kind.SPECIAL,
        permissions = emptyList(),
        R.string.access_notifications,
        settingsAction = "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS",
    ),
    UNINSTALL(
        Kind.INSTALL,
        listOf(Manifest.permission.REQUEST_DELETE_PACKAGES),
        R.string.access_uninstall,
        since = Build.VERSION_CODES.O,
    );

    enum class Kind {
        /** Requested from the user with a system dialog. */
        RUNTIME,

        /** Turned on by the user in a settings page of its own. */
        SPECIAL,

        /** Granted at install if it's in the manifest, so if it's missing that's our bug. */
        INSTALL,
    }

    /** Checks only, never prompts. Call it on every use: access can be revoked at any time. */
    fun isGranted(context: Context): Boolean = when {
        this == NOTIFICATIONS -> context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
        Build.VERSION.SDK_INT < since -> true
        anyIsEnough -> permissions.any { has(context, it) }
        else -> permissions.all { has(context, it) }
    }

    companion object {
        /** [LOCATION] can be granted as approximate only, which rules out GPS. */
        fun isPreciseLocationGranted(context: Context): Boolean =
            has(context, Manifest.permission.ACCESS_FINE_LOCATION)

        private fun has(context: Context, permission: String): Boolean =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
