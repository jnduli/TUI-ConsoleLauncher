package ohi.andre.consolelauncher.managers

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import ohi.andre.consolelauncher.access.Access
import ohi.andre.consolelauncher.tuils.LogTuils

/** The phone's location. Without location access there simply isn't one; this never asks for it. */
@SuppressLint("MissingPermission") // providers() only returns the ones we have access to
class DeviceLocation(private val context: Context) {
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    /** Enabled providers we may use. GPS needs precise location; the network one doesn't. */
    private fun providers(): List<String> {
        val allowed = when {
            Access.isPreciseLocationGranted(context) -> listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            Access.LOCATION.isGranted(context) -> listOf(LocationManager.NETWORK_PROVIDER)
            else -> emptyList()
        }
        return allowed.filter { it in manager.allProviders && manager.isProviderEnabled(it) }
    }

    /** The most recent location any app got, which may be old. */
    fun lastKnown(): Location? = providers().mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }

    /** New locations as they come in. Ends straight away if there's no provider we can use. */
    fun updates(minTimeMs: Long, minDistanceM: Float): Flow<Location> = callbackFlow {
        // Not a lambda: before Android 11 the other methods have no default and calling them crashes.
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                trySend(location)
            }

            @Deprecated("Never called since Android 10")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }

        try {
            val providers = providers()
            providers.forEach {
                manager.requestLocationUpdates(it, minTimeMs, minDistanceM, listener, Looper.getMainLooper())
            }
            if (providers.isEmpty()) close()
        } catch (e: SecurityException) {
            // Access was revoked since providers() checked. Not an error for whoever is listening.
            LogTuils.log(e)
            close()
        }
        awaitClose { manager.removeUpdates(listener) }
    }
}
