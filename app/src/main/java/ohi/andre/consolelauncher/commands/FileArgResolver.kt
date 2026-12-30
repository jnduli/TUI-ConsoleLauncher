package ohi.andre.consolelauncher.commands

import android.content.Context
import java.io.File
import ohi.andre.consolelauncher.access.Access
import ohi.andre.consolelauncher.managers.FileManager
import ohi.andre.consolelauncher.tuils.FileTuils
import ohi.andre.consolelauncher.tuils.StringTuils
import ohi.andre.consolelauncher.tuils.Tuils

/**
 * Resolves the [CommandAbstraction.FILE] arg type: quoted paths and plain paths. Paths on shared
 * storage need storage access, even to tell whether the file exists.
 */
object FileArgResolver {

    @Suppress("UNCHECKED_CAST")
    fun file(input: String, cd: File, context: Context): ArgInfo {
        val trimmed = input.trim()
        if ((trimmed.startsWith("\"") || trimmed.startsWith("'")) &&
            (trimmed.substring(1).contains("\"") || trimmed.substring(1).contains("'"))
        ) {
            val afterFirst = trimmed.substring(1)

            var endIndex = afterFirst.indexOf("\"")
            if (endIndex == -1) endIndex = afterFirst.indexOf("'")

            if (endIndex != -1) {
                val file = afterFirst.substring(0, endIndex)
                val residual = afterFirst.substring(endIndex + 1)

                val f = resolve(file, cd)
                if (needsStorage(f, context)) return ArgInfo(null, trimmed, false, 0, needs = Access.STORAGE)

                return ArgInfo(f, residual, true, 1)
            }
        }

        if (needsStorage(resolve(trimmed, cd), context)) {
            return ArgInfo(null, trimmed, false, 0, needs = Access.STORAGE)
        }

        val strings = ArgExtractors.textList(trimmed).arg as MutableList<String>

        var toVerify = Tuils.EMPTYSTRING
        var count = 0
        while (count < strings.size) {
            toVerify = toVerify + strings[count]

            val info = getFile(toVerify, cd)
            if (info.file != null && info.notFound == null) {
                var c = count
                while (c-- >= 0) strings.removeAt(0)

                val residual = StringTuils.toPlanString(strings, Tuils.SPACE)
                return ArgInfo(info.file, residual, true, 1)
            }

            toVerify = toVerify + Tuils.SPACE
            count++
        }

        return ArgInfo(null, trimmed, false, 0)
    }

    private fun resolve(path: String, cd: File): File = if (path.startsWith("/")) File(path) else File(cd, path)

    private fun needsStorage(file: File, context: Context): Boolean =
        !Access.STORAGE.isGranted(context) && FileTuils.isOnSharedStorage(context, file)

    private fun getFile(path: String, cd: File): FileManager.DirInfo = FileManager.cd(cd, path)
}
