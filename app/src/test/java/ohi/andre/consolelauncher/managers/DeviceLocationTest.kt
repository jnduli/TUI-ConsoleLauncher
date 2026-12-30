package ohi.andre.consolelauncher.managers

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import ohi.andre.consolelauncher.commands.CommandContext
import ohi.andre.consolelauncher.commands.CommandGroup
import ohi.andre.consolelauncher.commands.CommandResult
import ohi.andre.consolelauncher.commands.main.raw.location
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DeviceLocationTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val manager = shadowOf(app.getSystemService(Context.LOCATION_SERVICE) as LocationManager)
    private val device = DeviceLocation(app)

    @Before
    fun setUp() {
        manager.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        manager.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        manager.setLastKnownLocation(LocationManager.NETWORK_PROVIDER, at(1.0, time = 100))
        manager.setLastKnownLocation(LocationManager.GPS_PROVIDER, at(2.0, time = 200))
    }

    private fun at(latitude: Double, time: Long) = Location("test").also {
        it.latitude = latitude
        it.longitude = 5.0
        it.time = time
    }

    @Test
    fun withoutAccessThereIsNoLocationAndNoCrash() {
        assertNull(device.lastKnown())
        assertEquals(emptyList<Location>(), runBlocking { device.updates(0, 0f).toList() })
    }

    @Test
    fun approximateAccessDoesNotUseGps() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        assertEquals(1.0, device.lastKnown()!!.latitude, 0.0)
    }

    @Test
    fun preciseAccessUsesTheNewestLocation() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
        assertEquals(2.0, device.lastKnown()!!.latitude, 0.0)
    }

    private fun runCommand() = location().execResult(CommandContext(app, CommandGroup(emptyList())))

    @Test
    fun commandPrintsAFreshLocation() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        // Commands run in the background while updates arrive on the main thread.
        val result = CompletableFuture.supplyAsync { runCommand() }
        repeat(200) {
            if (result.isDone) return@repeat
            manager.simulateLocation(LocationManager.NETWORK_PROVIDER, at(7.0, time = 300))
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(CommandResult.Output("Lat: 7.0; Long: 5.0"), result.get(1, TimeUnit.SECONDS))
    }

    @Test
    fun commandSaysSoWhenThereIsNoLocation() {
        assertTrue(runCommand() is CommandResult.Error)
    }
}
