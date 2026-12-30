package ohi.andre.consolelauncher.commands.main.raw

import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import ohi.andre.consolelauncher.R
import ohi.andre.consolelauncher.access.Access
import ohi.andre.consolelauncher.commands.CommandAbstraction
import ohi.andre.consolelauncher.commands.CommandContext
import ohi.andre.consolelauncher.commands.CommandResult
import ohi.andre.consolelauncher.managers.DeviceLocation

class location : CommandAbstraction {

    override fun access(): Set<Access> = setOf(Access.LOCATION)

    override fun exec(pack: CommandContext): String? = CommandResult.toLegacyString(execResult(pack))

    /** Waits for a fresh location, which is fine because commands run on their own thread. */
    override fun execResult(pack: CommandContext): CommandResult {
        val device = DeviceLocation(pack.context)
        val fresh = runBlocking { withTimeoutOrNull(MAX_WAIT_MS) { device.updates(0, 0f).firstOrNull() } }
        val found = fresh ?: device.lastKnown()
            ?: return CommandResult.Error(pack.context.getString(R.string.location_error))
        return CommandResult.Output("Lat: ${found.latitude}; Long: ${found.longitude}")
    }

    override fun argType(): IntArray = IntArray(0)

    override fun priority(): Int = 3

    override fun helpRes(): Int = R.string.help_location

    private companion object {
        const val MAX_WAIT_MS = 10_000L
    }
}
