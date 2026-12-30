package ohi.andre.consolelauncher.commands.main.raw

import android.content.Intent
import android.net.Uri
import ohi.andre.consolelauncher.R
import ohi.andre.consolelauncher.access.Access
import ohi.andre.consolelauncher.cli.ActivityStarter
import ohi.andre.consolelauncher.commands.CommandAbstraction
import ohi.andre.consolelauncher.commands.CommandContext
import ohi.andre.consolelauncher.commands.CommandResult

class call : CommandAbstraction {

    override fun access(): Set<Access> = setOf(Access.CALL)

    override fun exec(pack: CommandContext): String? = CommandResult.toLegacyString(execResult(pack))

    override fun execResult(pack: CommandContext): CommandResult {
        val number = pack.getString()
        val uri = Uri.parse("tel:" + number.replace("#", Uri.encode("#")))

        val result = ActivityStarter.start(pack.context, Intent(Intent.ACTION_CALL, uri), "call")
        if (result is CommandResult.Error) return result
        return CommandResult.Output(pack.res.getString(R.string.calling) + " " + number)
    }

    override fun helpRes(): Int = R.string.help_call

    override fun argType(): IntArray = intArrayOf(CommandAbstraction.CONTACTNUMBER)

    override fun priority(): Int = 5

    override fun onNotArgEnough(pack: CommandContext, nArgs: Int): String? {
        return pack.context.getString(helpRes())
    }

    override fun onArgNotFound(pack: CommandContext, indexNotFound: Int): String? {
        return pack.res.getString(R.string.output_numbernotfound)
    }
}
