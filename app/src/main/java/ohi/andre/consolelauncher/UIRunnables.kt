package ohi.andre.consolelauncher

import android.app.ActivityManager
import android.app.Application
import android.app.KeyguardManager
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.location.Location
import android.net.ConnectivityManager
import android.net.ConnectivityManager.NetworkCallback
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.SupplicantState
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.telephony.TelephonyManager
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import ohi.andre.consolelauncher.UIManager.Companion.NEXT_UNLOCK_CYCLE_RESTART
import ohi.andre.consolelauncher.UIManager.Companion.UNLOCK_KEY
import ohi.andre.consolelauncher.access.Access
import ohi.andre.consolelauncher.managers.DeviceLocation
import ohi.andre.consolelauncher.managers.WeatherRepository
import ohi.andre.consolelauncher.managers.WeatherResponse
import ohi.andre.consolelauncher.managers.formatWeather
import ohi.andre.consolelauncher.managers.weatherURL
import ohi.andre.consolelauncher.managers.xml.XMLPrefsManager
import ohi.andre.consolelauncher.managers.xml.options.Behavior
import ohi.andre.consolelauncher.managers.xml.options.Theme
import ohi.andre.consolelauncher.tuils.Tuils

import ohi.andre.consolelauncher.utils.ByteFormatter
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.text.toInt
import androidx.core.content.edit

const val TIME_RUNNABLE_DELAY_MS: Long = 1 * 1000 // 1 second
const val RAM_RUNNABLE_DELAY_MS: Long = 5 * 1000 // 5 seconds
const val STORAGE_RUNNABLE_DELAY_MS: Long =  60 * 1000 // 1 minute
const val NETWORK_RUNNABLE_DELAY_MS: Long = 10 * 1000 // 10 seconds
const val TAG = "UIRunnables"

/** Shown in place of a value we need access for. Tapping the row asks for it. */
private const val GRANT = "[grant]"

fun colorString(content: CharSequence, fg: Int): SpannableString {
    val spannableString = SpannableString(content)
    spannableString.setSpan(ForegroundColorSpan(fg), 0, content.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    return spannableString
}

abstract class PollViewModel(application: Application, val delayMillis: Long, val fg_color: Int): AndroidViewModel(application) {

    private val _currentText = MutableStateFlow(colorString(getText(), fg_color))

    val currentText: StateFlow<CharSequence> = _currentText.asStateFlow()

    init {
        poll()
    }

    private fun poll() {
        viewModelScope.launch {
            while (true) {
                _currentText.value = colorString(getText(), fg_color)
                delay(delayMillis)
            }
        }
    }

    abstract fun getText(): CharSequence

}

class TimeViewModel(application: Application) : PollViewModel(application, TIME_RUNNABLE_DELAY_MS, XMLPrefsManager.getColor(Theme.time_color)) {
    override fun getText(): CharSequence {
        val current = SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale.getDefault())
        return current.format(Date())
    }
}

class MemoryViewModel(application: Application) : PollViewModel(application, RAM_RUNNABLE_DELAY_MS, XMLPrefsManager.getColor(Theme.ram_color) ) {
    private val am = application.getSystemService((Context.ACTIVITY_SERVICE)) as ActivityManager
    override fun getText(): CharSequence {
        try {
            val memoryInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memoryInfo)
            return ByteFormatter.toHumanReadableSize(memoryInfo.availMem) + " / " + ByteFormatter.toHumanReadableSize(memoryInfo.totalMem)
        // TODO: this shouldn't happen
        } catch (e: NullPointerException) {
            return "null pointer exception"
        }
    }
}

class StorageViewModel(application: Application): PollViewModel(application,STORAGE_RUNNABLE_DELAY_MS, XMLPrefsManager.getColor(Theme.storage_color)) {

    override fun getText(): CharSequence {
        val internalStorageSize = getSpaceInBytes(Environment.getDataDirectory())
        // TODO(jnduli): handle externalStorageSize
        // val _externalStorageSize = getSpaceInBytes(Environment.getExternalStorageDirectory())
        return "Internal Strg: " + ByteFormatter.toHumanReadableSize(internalStorageSize.getOrElse(StorageType.Available) { 0 }) + " / " + ByteFormatter.toHumanReadableSize(internalStorageSize.getOrElse(StorageType.Total
        ) { 0 })
    }

    private enum class StorageType {
        Available,
        Total,
    }

    private fun getSpaceInBytes(dir: File): Map<StorageType, Long> {
        val statFs = StatFs(dir.getAbsolutePath())
        val blockSize = statFs.getBlockSize().toLong()
        return mapOf(StorageType.Available to statFs.getAvailableBlocks().toLong() * blockSize, StorageType.Total to statFs.getBlockCount().toLong() * blockSize)
    }
}

class NetworkViewModel(application: Application) : AndroidViewModel(application) {
    private val cm = application.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val connectionStatus: StateFlow<String> = callbackFlow {
        val callback = object: NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend("Online")
            }

            override fun onLost(network: Network) {
                trySend("Offline")
            }
        }
        val request = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).addTransportType(
            NetworkCapabilities.TRANSPORT_CELLULAR).addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()

        cm.registerNetworkCallback(request, callback)
        awaitClose { cm.unregisterNetworkCallback(callback)}
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(NETWORK_RUNNABLE_DELAY_MS), "Checking...")
}

class WifiViewModel(private val app: Application) : AndroidViewModel(app) {
    private val wifi_manager = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val _ssid = MutableStateFlow("n/a")
    val ssid = _ssid.asStateFlow()

    init {
        viewModelScope.launch {
            while(true) {
                refresh()
                delay(NETWORK_RUNNABLE_DELAY_MS)
            }
        }
    }

    fun refresh() {
        _ssid.value = name() ?: if (missingAccess() != null) GRANT else "n/a"
    }

    /** The access we'd need to show the name of the network we're on, if that's what is stopping us. */
    fun missingAccess(): Access? = Access.LOCATION.takeIf {
        val connected = wifi_manager.connectionInfo?.supplicantState == SupplicantState.COMPLETED
        connected && name() == null && !it.isGranted(app)
    }

    private fun name(): String? =
        wifi_manager.connectionInfo?.ssid?.removeSurrounding("\"")?.takeIf { it != WifiManager.UNKNOWN_SSID }
}

class BlueToothViewModel(application: Application) : AndroidViewModel(application) {
    private val mBluetoothAdapter: BluetoothAdapter = BluetoothAdapter.getDefaultAdapter()
    private val _status = MutableStateFlow("n/a")
    val status = _status.asStateFlow()

    init {
        viewModelScope.launch {
            while (true) {
                _status.value = colorString(bluetooth(), Color.RED).toString()
                delay(NETWORK_RUNNABLE_DELAY_MS)
            }
        }
    }

    fun bluetooth(): CharSequence {
        if (mBluetoothAdapter.isEnabled) {
            return "on"
        }
        return "off"
    }
}

class MobileViewModel(private val app: Application) : AndroidViewModel(app) {
    private val telephonyManager = app.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
    private val _status = MutableStateFlow("n/a")
    val status = _status.asStateFlow()

    init {
        viewModelScope.launch {
            while (true) {
                refresh()
                delay(NETWORK_RUNNABLE_DELAY_MS)
            }
        }
    }

    fun refresh() {
        _status.value = generation() ?: if (missingAccess() != null) GRANT else "n/a"
    }

    /** The access we'd need to show the network type, if that's what is stopping us. */
    fun missingAccess(): Access? = Access.PHONE_STATE.takeIf {
        telephonyManager.simState == TelephonyManager.SIM_STATE_READY && generation() == null && !it.isGranted(app)
    }

    private fun generation(): String? = try {
        when (telephonyManager.networkType) {
            TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_CDMA, TelephonyManager.NETWORK_TYPE_1xRTT, TelephonyManager.NETWORK_TYPE_IDEN -> "2g"
            TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_EVDO_0, TelephonyManager.NETWORK_TYPE_EVDO_A, TelephonyManager.NETWORK_TYPE_HSDPA, TelephonyManager.NETWORK_TYPE_HSUPA, TelephonyManager.NETWORK_TYPE_HSPA, TelephonyManager.NETWORK_TYPE_EVDO_B, TelephonyManager.NETWORK_TYPE_EHRPD, TelephonyManager.NETWORK_TYPE_HSPAP -> "3g"
            TelephonyManager.NETWORK_TYPE_LTE -> "4g"
            else -> null
        }
    } catch (e: SecurityException) {
        null // needs PHONE_STATE, which missingAccess() reports
    }
}

class BatteryViewModel(application: Application) : AndroidViewModel(application) {

    private fun getColor(level: Int): Int {
        if (level > XMLPrefsManager.getInt(Behavior.battery_medium)) {
            return XMLPrefsManager.getColor(Theme.battery_color_high)
        }
        if (level > XMLPrefsManager.getInt(Behavior.battery_low)) {
            return XMLPrefsManager.getColor(Theme.battery_color_medium)
        }
        return XMLPrefsManager.getColor(Theme.battery_color_low)
    }

    val batteryStatus: StateFlow<CharSequence> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                intent?.let {
                    val level = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                    val batteryPct = (level * 100 / scale.toFloat()).toInt()

                    val status = it.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                            status == BatteryManager.BATTERY_STATUS_FULL

                    val chargingLabel = if (isCharging) " (Charging)" else ""
                    trySend(colorString("$batteryPct%$chargingLabel", getColor(level)))
                }
            }
        }

        // Register the receiver
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        application.registerReceiver(receiver, filter)

        // Cleanup when the flow is cancelled
        awaitClose {
            application.unregisterReceiver(receiver)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = "Reading..."
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class WeatherViewModel(application: Application): AndroidViewModel(application) {
    private val key = XMLPrefsManager.get(Behavior.weather_key)
    private val fgColor = XMLPrefsManager.getColor(Theme.weather_color)
    private val repository = WeatherRepository()
    private val deviceLocation = DeviceLocation(application)

    private val _hasLocation = MutableStateFlow(Access.LOCATION.isGranted(application))
    val hasLocation: StateFlow<Boolean> = _hasLocation.asStateFlow()

    /** Android doesn't announce permission changes, so call this whenever T-UI resumes. */
    fun refreshAccess() {
        _hasLocation.value = Access.LOCATION.isGranted(getApplication())
    }

    /** The weather where the phone is. Stays on "Loading..." without location access. */
    val weather: StateFlow<CharSequence> = hasLocation
        .flatMapLatest { granted -> if (granted) locations() else emptyFlow() }
        .mapLatest { fetch(it) }
        .filterNotNull()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = colorString("Loading...", fgColor)
        )

    private fun locations(): Flow<Location> {
        val minTimeMs = XMLPrefsManager.getInt(Behavior.location_update_mintime) * 60_000L
        val minDistanceM = XMLPrefsManager.getInt(Behavior.location_update_mindistance).toFloat()
        // Start from the last known location to skip the wait.
        return deviceLocation.updates(minTimeMs, minDistanceM).onStart { deviceLocation.lastKnown()?.let { emit(it) } }
    }

    private suspend fun fetch(location: Location): CharSequence? {
        val units = XMLPrefsManager.get(Behavior.weather_temperature_measure)
        val url = weatherURL(key, location.latitude, location.longitude, units)
        val data = suspendCancellableCoroutine<WeatherResponse?> { result ->
            repository.fetchWeather(url) { result.resume(it) }
        } ?: return null
        return colorString(formatWeather(XMLPrefsManager.get(Behavior.weather_format), data, units), fgColor)
    }
}

class UnlockTimeViewModel(application: Application) : AndroidViewModel(application) {
    /**
     * How I register and unregister the BroadcastReceiver isn't too great. I'll improve this later on
     * There was the clearOnLock flag, but I haven't implemented it yet here
     * There are too many variables in this class meaning there's a good option for clean up
     * */

    var preferences = application.getSharedPreferences(UIManager.PREFS_NAME, 0)
    var unlockTimes = preferences.getInt(UNLOCK_KEY, 0)
    var notAvailableText = XMLPrefsManager.get(Behavior.not_available_text)

    private var lastUnlocks = ArrayDeque<Long>()
    private var lastUnlockTime: Long = -1
    var nextUnlockCycleRestart = preferences.getLong(NEXT_UNLOCK_CYCLE_RESTART, 0)
    private val A_DAY = (1000 * 60 * 60 * 24).toLong()
    private val cycleDuration = A_DAY.toInt()
    private val fg_color = XMLPrefsManager.getColor(Theme.unlock_counter_color)
    private var unlockHour = 0
    private var unlockMinute = 0
    val minTimeUnlocksArray = 3
    private val UNLOCK_RUNNABLE_DELAY: Long = 1 * 60 * 60 * 1000 // 1 hour

    private var lockReceiver: BroadcastReceiver? = null
    private var context = application.applicationContext


    private val _currentText = MutableStateFlow(colorString(text(), fg_color))
    val currentText: StateFlow<CharSequence> = _currentText.asStateFlow()

    init {
        registerLockReceiver()
        val start = XMLPrefsManager.get(Behavior.unlock_counter_cycle_start)
        val (hStr, mStr) = start.split(".")
        unlockHour = hStr.toInt()
        unlockMinute = mStr.toInt()
        nextUnlockCycleRestart = preferences.getLong(NEXT_UNLOCK_CYCLE_RESTART, 0)
        repeat(minTimeUnlocksArray) {
            lastUnlocks.add(-1)
        }
        poll()
    }


    private fun onUnlock() {
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastUnlockTime < 1000 ) return
        unlockTimes++
        lastUnlocks.addFirst(currentTime)
        preferences.edit { putInt(UNLOCK_KEY, unlockTimes) }
        while (lastUnlocks.size > minTimeUnlocksArray) {
            lastUnlocks.removeLast()
        }
        _currentText.value = colorString(text(), fg_color)
    }

    private fun resetUnlocks() {
        val delay = nextUnlockCycleRestart - System.currentTimeMillis()
        if (delay > 0) return
        unlockTimes = 0
        lastUnlocks = ArrayDeque<Long>()
        for (c in lastUnlocks.indices) {
            lastUnlocks[c] = -1
        }
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.DAY_OF_YEAR, 1)
        calendar.set(Calendar.HOUR_OF_DAY, unlockHour)
        calendar.set(Calendar.MINUTE, unlockMinute)
        calendar.set(Calendar.SECOND, 0)
        nextUnlockCycleRestart = calendar.timeInMillis
        preferences.edit()
            .putLong(NEXT_UNLOCK_CYCLE_RESTART, nextUnlockCycleRestart)
            .putInt(UNLOCK_KEY, 0)
            .apply()
        _currentText.value = colorString(text(), fg_color)
    }


    private fun text(): CharSequence {
        // Current value for unlockFormat
        // return "Unlocked %c times (%a10/)%n%t(Unlock n. %i --> %w)3";
        // TODO: use the formatter methods here, for now I'll hard code the strings i.e. unlockFormat
        val unlockString = "Unlocked $unlockTimes times"
        val denominator = 10
        val lastCycleStart = nextUnlockCycleRestart - cycleDuration
        val elapsed = (System.currentTimeMillis() - lastCycleStart).toInt()
        val numerator = denominator * elapsed / cycleDuration
        val ratioString = "($numerator/$denominator)"
        val dateFormat = SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale.getDefault())

        val countersStrings = mutableListOf<String>()
        lastUnlocks.forEachIndexed { index, millis ->
            var timeString = notAvailableText
            if (millis > 0) {
                val date = Date(millis)
                timeString = dateFormat.format(date)
            }
            countersStrings.add("Unlock n. $index --> $timeString")
        }
        val counterString = countersStrings.joinToString(separator = Tuils.NEWLINE)
        return "$unlockString $ratioString${Tuils.NEWLINE}$counterString"
    }

    private fun poll() {
        viewModelScope.launch {
            while (true) {
                resetUnlocks()
                delay(UNLOCK_RUNNABLE_DELAY)
            }
        }
    }

    private fun registerLockReceiver() {
        if (lockReceiver != null) return

        val theFilter = IntentFilter()
        theFilter.addAction(Intent.ACTION_SCREEN_ON)
        theFilter.addAction(Intent.ACTION_SCREEN_OFF)
        theFilter.addAction(Intent.ACTION_USER_PRESENT)

        lockReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val strAction = intent.action

                val myKM = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                if (strAction == Intent.ACTION_USER_PRESENT || strAction == Intent.ACTION_SCREEN_OFF || strAction == Intent.ACTION_SCREEN_ON) if (myKM.inKeyguardRestrictedInputMode()) onLock()
                else onUnlock()
            }
        }
        context.registerReceiver(lockReceiver, theFilter)
    }

    override fun onCleared() {
        super.onCleared()
        unregisterLockReceiver()
    }

    private fun unregisterLockReceiver() {
        lockReceiver?.let { context.unregisterReceiver(it) }
    }

    private fun onLock() {
        Log.i(TAG, "onLock action")
        // if (clearOnLock) {
        //     mTerminalAdapter?.clear()
        // }
    }
}