package ohi.andre.consolelauncher.access

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import ohi.andre.consolelauncher.R
import ohi.andre.consolelauncher.commands.CommandResult
import java.util.concurrent.atomic.AtomicReference

/**
 * Decides whether a command may run, and asks for the access it's missing. This is the only place
 * that prompts.
 *
 * @param afterGrant loads whatever depends on access (such as contacts), then calls `done`.
 */
class AccessGate(
    private val context: Context,
    private val requester: AccessRequester,
    private val afterGrant: (done: () -> Unit) -> Unit,
) {
    /** The last line we printed a reason for. Running it again, or tapping `[grant]`, means "ask". */
    @Volatile
    private var explainedLine: String? = null

    /**
     * True if [line] can run now. Otherwise prints why through [print] or asks the user, and calls
     * [rerun] if they grant everything.
     *
     * @param isRerun set when this call comes from [rerun]. It never asks again, so a line can't loop.
     */
    fun allows(
        line: String,
        required: Set<Access>,
        isRerun: Boolean,
        print: (CommandResult) -> Unit,
        rerun: () -> Unit,
    ): Boolean {
        val missing = missing(required)
        if (missing.isEmpty()) return true

        val undeclared = missing.filter { it.kind == Access.Kind.INSTALL }
        when {
            undeclared.isNotEmpty() -> {
                val names = undeclared.flatMap { it.permissions }.joinToString()
                print(CommandResult.Error(context.getString(R.string.access_undeclared, line, names)))
            }
            isRerun -> print(CommandResult.Error(describe(missing.associateWith { line })))
            !requester.canPrompt || (explainedLine != line && missing.any(requester::shouldExplain)) -> {
                explainedLine = line
                val text = context.getString(R.string.access_grant, describe(missing.associateWith { line }))
                print(CommandResult.Output(text, action = line))
            }
            else -> ask(missing.associateWith { line }, print, rerun)
        }
        return false
    }

    /**
     * What to show in place of something that needs [access], such as a status row called [name].
     * Tapping it should call [request].
     */
    fun prompt(name: String, access: Access): String =
        context.getString(R.string.access_grant, describe(mapOf(access to name)))

    /**
     * Asks for access after the user tapped something that offers it, such as a [prompt].
     *
     * @param needs what each access is for. Several are asked for together.
     */
    fun request(needs: Map<Access, String>, print: (CommandResult) -> Unit) {
        val missing = needs.filterKeys { !it.isGranted(context) }
        if (missing.isNotEmpty()) ask(missing, print) {}
    }

    private fun ask(needs: Map<Access, String>, print: (CommandResult) -> Unit, rerun: () -> Unit) {
        explainedLine = null
        val asked = requester.request(needs.keys) {
            val denied = needs.filterKeys { !it.isGranted(context) }
            if (denied.isEmpty()) afterGrant(rerun)
            else print(CommandResult.Output(describe(denied)))
        }
        if (!asked) print(CommandResult.Output(context.getString(R.string.output_waitingpermission)))
    }

    private fun missing(access: Set<Access>): Set<Access> = access.filterNotTo(linkedSetOf()) { it.isGranted(context) }

    private fun describe(needs: Map<Access, String>): String = needs.entries.joinToString("\n") { (access, name) ->
        context.getString(R.string.access_needed, name, context.getString(access.reason))
    }
}

/** Asks the user for access. Only [AccessGate] should use this. An interface so tests can answer. */
interface AccessRequester {
    /** Whether a dialog can be shown now. False when T-UI isn't on screen. */
    val canPrompt: Boolean

    /** Whether Android wants us to give a reason before asking, because the user has said no before. */
    fun shouldExplain(access: Access): Boolean

    /**
     * Shows the system dialog, then calls [onAnswered] on the main thread, whatever the answer.
     * Returns false without asking if another request is still open.
     */
    fun request(access: Set<Access>, onAnswered: () -> Unit): Boolean
}

/** Must be created with [activity], since launchers have to be registered before it starts. */
class ActivityAccessRequester(private val activity: ComponentActivity) : AccessRequester {
    private val pending = AtomicReference<(() -> Unit)?>(null)

    // The result map isn't used: it's empty when the request is cancelled, so callers check again.
    private val launcher = activity.registerForActivityResult(RequestMultiplePermissions()) {
        pending.getAndSet(null)?.invoke()
    }

    override val canPrompt: Boolean
        get() = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    override fun shouldExplain(access: Access): Boolean =
        access.permissions.any { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }

    override fun request(access: Set<Access>, onAnswered: () -> Unit): Boolean {
        if (!pending.compareAndSet(null, onAnswered)) return false
        val permissions = access.flatMap { it.permissions }.distinct().toTypedArray()
        // Commands can get here from a background thread, e.g. through an alias.
        activity.runOnUiThread { launcher.launch(permissions) }
        return true
    }
}
