package ohi.andre.consolelauncher.cli.shell

import android.content.Context
import android.os.Build
import ohi.andre.consolelauncher.R
import ohi.andre.consolelauncher.access.Access
import ohi.andre.consolelauncher.access.AccessGate
import ohi.andre.consolelauncher.commands.main.raw.permissions
import ohi.andre.consolelauncher.tuils.FileTuils
import ohi.andre.consolelauncher.tuils.OutputTuils
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * We can't tell what a shell command will touch, so we can't ask for storage before running it.
 * Instead, this offers storage when a command fails for lack of it, at most once per command.
 *
 * It doesn't run the command again afterwards, since part of it may already have worked.
 */
class StorageHint(private val context: Context, private val gate: AccessGate) {
    private class Running(val line: String, val directory: File)

    /** Null until the user runs something, so T-UI's own `cd` at startup never triggers the hint. */
    private val running = AtomicReference<Running?>(null)

    fun onCommand(line: String, directory: File) = running.set(Running(line, directory))

    /** Call after printing [error], a line the shell wrote to stderr. */
    fun onError(error: String) {
        val command = running.get() ?: return
        if (Access.STORAGE.isGranted(context)) return
        val path = deniedPath(error, command) ?: return
        if (!FileTuils.isOnSharedStorage(context, path) || isAlwaysDenied(path)) return
        if (!running.compareAndSet(command, null)) return

        OutputTuils.sendOutput(
            context,
            gate.prompt(context.getString(R.string.access_shell_commands), Access.STORAGE),
            action = permissions.Entry.STORAGE.grantLine,
        )
    }

    /** The path in errors such as `ls: /sdcard: Permission denied`, or null if it doesn't name one. */
    private fun deniedPath(error: String, command: Running): File? {
        val subject = DENIED.find(error.trim())?.groupValues?.get(1) ?: return null
        val name = subject.substringAfterLast(": ")
            .replace(VERB, "")
            .trim { it in "'\"`‘’" }
        if (name.startsWith("/")) return File(name)

        // Could be anything, like the "socket" in "ping: socket: Permission denied", so only trust
        // the current directory and names the user typed as arguments.
        val typed = name.isNotEmpty() && name in command.line.substringAfter(' ', "")
        val here = name == "." || name.startsWith("./")
        return if (typed || here) File(command.directory, name) else null
    }

    /** Places that stay closed to us even with storage access. */
    private fun isAlwaysDenied(path: File): Boolean {
        val normal = path.normalize().path
        return normal in PARENTS || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && OTHER_APPS.containsMatchIn(normal))
    }

    private companion object {
        val DENIED = Regex("^(.*): (?:Permission denied|Operation not permitted)$")

        /** What some tools put before the path, e.g. `sh: can't create /sdcard/a: Permission denied`. */
        val VERB = Regex("^(?:can't|cannot) (?:create|open|access|stat|read) (?:directory )?|^bad ")

        val PARENTS = setOf("/storage", "/storage/emulated", "/storage/self")
        val OTHER_APPS = Regex("/Android/(?:data|obb)(?:/|$)")
    }
}
