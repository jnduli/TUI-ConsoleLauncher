package ohi.andre.consolelauncher.commands

import ohi.andre.consolelauncher.access.Access

/** One parsed argument: what was found, how much of the input it consumed, and what's left. */
class ArgInfo @JvmOverloads constructor(
    @JvmField var arg: Any?,
    @JvmField var residualString: String?,
    @JvmField var found: Boolean,
    @JvmField var n: Int,
    /** Set when the argument can't be looked up without this access. */
    @JvmField val needs: Access? = null
)
