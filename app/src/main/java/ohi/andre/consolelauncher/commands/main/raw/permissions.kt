package ohi.andre.consolelauncher.commands.main.raw

import android.content.Context
import androidx.annotation.StringRes
import ohi.andre.consolelauncher.R
import ohi.andre.consolelauncher.access.Access
import ohi.andre.consolelauncher.access.AccessGate
import ohi.andre.consolelauncher.commands.CommandAbstraction
import ohi.andre.consolelauncher.commands.CommandContext
import ohi.andre.consolelauncher.commands.CommandResult
import ohi.andre.consolelauncher.commands.main.Param
import ohi.andre.consolelauncher.commands.main.specific.ParamCommand
import ohi.andre.consolelauncher.tuils.OutputTuils
import ohi.andre.consolelauncher.tuils.SystemUtils
import ohi.andre.consolelauncher.tuils.Tuils

/** Shows what T-UI can access and what uses it, and lets the user change it. */
class permissions(private val gate: AccessGate) : ParamCommand() {

    /** What the user can grant, by the name they type. */
    enum class Entry(val access: Access, @StringRes val usedBy: Int) {
        CONTACTS(Access.CONTACTS, R.string.permissions_contacts),
        CALLS(Access.CALL, R.string.permissions_calls),
        LOCATION(Access.LOCATION, R.string.permissions_location),
        STORAGE(Access.STORAGE, R.string.permissions_storage),
        PHONE(Access.PHONE_STATE, R.string.permissions_phone),
        NOTIFICATIONS(Access.NOTIFICATIONS, R.string.permissions_notifications);

        val label = name.lowercase()

        /** The line that asks for this. */
        val grantLine = "permissions -grant $label"
    }

    private abstract class PermissionsParam(private val name: String) : Param {
        override fun label(): String = Tuils.MINUS + name
        override fun args(): IntArray = IntArray(0)
        override fun exec(pack: CommandContext): String? = CommandResult.toLegacyString(execResult(pack))
        override fun onNotArgEnough(pack: CommandContext, n: Int): String? =
            pack.context.getString(R.string.help_permissions)
    }

    private val ls = object : PermissionsParam("ls") {
        override fun execResult(pack: CommandContext): CommandResult = list(pack.context)
    }

    private val grant = object : PermissionsParam("grant") {
        override fun args(): IntArray = intArrayOf(CommandAbstraction.NO_SPACE_STRING)

        override fun execResult(pack: CommandContext): CommandResult {
            val context = pack.context
            val name = pack.getString()
            val entry = Entry.values().firstOrNull { it.label.equals(name, ignoreCase = true) }
                ?: return CommandResult.Error(
                    context.getString(R.string.permissions_unknown, name, Entry.values().joinToString { it.label })
                )

            gate.request(
                needs = mapOf(entry.access to entry.label),
                line = entry.grantLine,
                deniedHint = R.string.access_see_settings,
                print = { if (it is CommandResult.Output) OutputTuils.sendOutput(context, it.text, action = it.action) },
                onGranted = {
                    OutputTuils.sendOutput(context, context.getString(R.string.permissions_granted, entry.label))
                },
            )
            return CommandResult.Empty
        }
    }

    private val settings = object : PermissionsParam("settings") {
        override fun execResult(pack: CommandContext): CommandResult {
            SystemUtils.openSettingsPage(pack.context, pack.context.packageName)
            return CommandResult.Empty
        }
    }

    private val all = arrayOf<Param>(ls, grant, settings)

    /** One output per entry, so each `[grant]` can be tapped. */
    private fun list(context: Context): CommandResult {
        for (entry in Entry.values()) {
            val usedBy = context.getString(entry.usedBy)
            if (entry.access.isGranted(context)) {
                OutputTuils.sendOutput(context, context.getString(R.string.permissions_row_granted, entry.label, usedBy))
            } else {
                val text = context.getString(R.string.permissions_row_missing, entry.label, usedBy)
                OutputTuils.sendOutput(context, text, action = entry.grantLine)
            }
        }
        return CommandResult.Output(context.getString(R.string.permissions_footer))
    }

    override fun onNoParam(pack: CommandContext): CommandResult = list(pack.context)
    override fun paramForString(pack: CommandContext, param: String): Param? = Param.find(all, param)
    override fun params(): Array<String> = Param.labels(all)
    override fun doThings(pack: CommandContext): String? = null
    override fun priority(): Int = 3
    override fun helpRes(): Int = R.string.help_permissions
}
