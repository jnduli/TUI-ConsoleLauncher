package ohi.andre.consolelauncher.access

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File

/** Keeps permissions in one place. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AccessRulesTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    @Test
    fun everyPermissionInTheCatalogueIsInTheManifest() {
        val declared = app.packageManager
            .getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.toSet()
        assertEquals(emptyList<String>(), Access.values().flatMap { it.permissions } - declared)
    }

    @Test
    fun permissionsNewerThanTheDeviceAreNotNeeded() {
        shadowOf(app).denyPermissions(*Access.UNINSTALL.permissions.toTypedArray())
        val sdk = Build.VERSION.SDK_INT
        try {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", Build.VERSION_CODES.N)
            assertTrue(Access.UNINSTALL.isGranted(app))
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", sdk)
        }
    }

    @Test
    fun approximateLocationIsEnough() {
        assertFalse(Access.LOCATION.isGranted(app))
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        assertTrue(Access.LOCATION.isGranted(app))
        assertFalse(Access.isPreciseLocationGranted(app))
    }

    /** Remove files from this list as they move to [Access]; never add to it. */
    private val notMigratedYet = setOf(
        "LauncherActivity.kt", "flash.java", "timer.java",
    )

    @Test
    fun onlyTheAccessPackageChecksOrRequestsPermissions() {
        val offenders = File("src/main/java").walk()
            .filter { it.extension in setOf("kt", "java") && it.parentFile.name != "access" }
            .filter { file -> file.readText().let { "requestPermissions(" in it || "checkSelfPermission(" in it } }
            .map { it.name }.toSet()
        assertEquals(notMigratedYet, offenders)
    }
}
