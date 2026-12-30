package ohi.andre.consolelauncher.access

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.annotation.StringRes
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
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
            isRerun -> print(CommandResult.Error(denied(missing.associateWith { line })))
            !requester.canPrompt || (explainedLine != line && missing.any(::needsReasonFirst)) -> {
                explainedLine = line
                val text = context.getString(R.string.access_grant, describe(missing.associateWith { line }))
                print(CommandResult.Output(text, action = line))
            }
            else -> ask(missing.associateWith { line }, print, R.string.access_see_permissions, rerun)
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
     * @param line asks for the same thing, for when we can't ask right now.
     * @param deniedHint where to go from here if the user says no.
     */
    fun request(
        needs: Map<Access, String>,
        line: String? = null,
        @StringRes deniedHint: Int = R.string.access_see_permissions,
        onGranted: () -> Unit = {},
        print: (CommandResult) -> Unit,
    ) {
        val missing = needs.filterKeys { !it.isGranted(context) }
        when {
            missing.isEmpty() -> onGranted()
            !requester.canPrompt -> {
                print(CommandResult.Output(context.getString(R.string.access_grant, describe(missing)), action = line))
            }
            else -> ask(missing, print, deniedHint, onGranted)
        }
    }

    /** Special access always gets a reason first, since asking takes the user out of T-UI. */
    private fun needsReasonFirst(access: Access): Boolean =
        access.kind == Access.Kind.SPECIAL || requester.shouldExplain(access)

    private fun ask(
        needs: Map<Access, String>,
        print: (CommandResult) -> Unit,
        @StringRes deniedHint: Int,
        onGranted: () -> Unit,
    ) {
        explainedLine = null
        val asked = requester.request(needs.keys) {
            val missing = needs.filterKeys { !it.isGranted(context) }
            if (missing.isEmpty()) afterGrant(onGranted)
            else print(CommandResult.Output(denied(missing, deniedHint)))
        }
        if (!asked) print(CommandResult.Output(context.getString(R.string.output_waitingpermission)))
    }

    private fun missing(access: Set<Access>): Set<Access> = access.filterNotTo(linkedSetOf()) { it.isGranted(context) }

    private fun denied(needs: Map<Access, String>, @StringRes hint: Int = R.string.access_see_permissions): String =
        context.getString(R.string.access_denied, describe(needs), context.getString(hint))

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
     * Shows the system dialog, or the settings page for special access, then calls [onAnswered] on the main thread, whatever the answer.
     * Returns false without asking if another request is still open.
     */
    fun request(access: Set<Access>, onAnswered: () -> Unit): Boolean
}

/** Must be created with [activity], since launchers have to be registered before it starts. */
class ActivityAccessRequester(private val activity: ComponentActivity) : AccessRequester {
    private val pending = AtomicReference<(() -> Unit)?>(null)

    // The result map isn't used: it's empty when the request is cancelled, so callers check again.
    private val launcher = activity.registerForActivityResult(RequestMultiplePermissions()) {
        answer()
    }

    // The answer comes when T-UI is back on screen, not as an activity result: Android can deliver
    // that as soon as the settings page opens.
    private var inSettings = false

    init {
        activity.lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && inSettings) {
                inSettings = false
                answer()
            }
        })
    }

    override val canPrompt: Boolean
        get() = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    override fun shouldExplain(access: Access): Boolean =
        access.permissions.any { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }

    override fun request(access: Set<Access>, onAnswered: () -> Unit): Boolean {
        if (!pending.compareAndSet(null, onAnswered)) return false
        val settingsAction = access.firstNotNullOfOrNull { it.settingsAction }
        val permissions = access.flatMap { it.permissions }.distinct().toTypedArray()
        // Commands can get here from a background thread, e.g. through an alias.
        activity.runOnUiThread {
            // Nothing needs both kinds. If something did, the dialog's permissions stay missing and say so.
            if (settingsAction != null) openSettings(settingsAction) else launcher.launch(permissions)
        }
        return true
    }

    private fun openSettings(action: String) {
        try {
            activity.startActivity(Intent(action))
            inSettings = true
        } catch (e: ActivityNotFoundException) {
            // Some devices don't have the page. Answer now, or every later request would wait for this one.
            answer()
        }
    }

    private fun answer() {
        pending.getAndSet(null)?.invoke()
    }
}
