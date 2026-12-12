package ohi.andre.consolelauncher

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import ohi.andre.consolelauncher.cli.ActivityStarter
import ohi.andre.consolelauncher.commands.CommandResult
import ohi.andre.consolelauncher.managers.launchable.WebLauncher
import ohi.andre.consolelauncher.managers.launchable.WebTabs

/**
 * Invisible host that gives each web launcher a task of its own, so its Custom Tab survives Home
 * and shows up in Recents. It sits at the bottom of that task with the browser's tab on top, and
 * comes back to the front when the tab goes away, either closed or minimized. After a close it
 * removes the task. A minimized tab (picture-in-picture) still belongs to the task and would be
 * closed with it, so then it stays in the background for the tab to return to.
 */
class WebTabActivity : Activity() {

    /** The page to open on the next [onResume]; null once opened. */
    private var pendingUrl: String? = null

    private val handler = Handler(Looper.getMainLooper())
    private var tabGoneAt = 0L
    private val removeIfClosed = Runnable {
        val minimized = WebTabs.lastMinimizedAt.let { it != null && it >= tabGoneAt - MINIMIZE_REPORT_MS }
        if (!minimized) finishAndRemoveTask()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // With saved state, the tab was already opened before Android recreated this activity.
        if (savedInstanceState == null) accept(intent)
    }

    private fun accept(intent: Intent) {
        pendingUrl = intent.getStringExtra(EXTRA_URL)
        @Suppress("DEPRECATION") // The replacement builder needs API 33.
        setTaskDescription(ActivityManager.TaskDescription(intent.getStringExtra(EXTRA_NAME)))
    }

    override fun onResume() {
        super.onResume()
        val url = pendingUrl
        if (url == null) {
            // Show the terminal right away; the browser may report a minimize slightly later.
            moveTaskToBack(true)
            tabGoneAt = SystemClock.elapsedRealtime()
            handler.removeCallbacks(removeIfClosed)
            handler.postDelayed(removeIfClosed, MINIMIZE_REPORT_MS)
            return
        }
        pendingUrl = null

        val name = intent.getStringExtra(EXTRA_NAME) ?: url
        val result = ActivityStarter.start(this, WebTabs.intentFor(url), name)
        if (result is CommandResult.Error) {
            Toast.makeText(this, result.text, Toast.LENGTH_LONG).show()
            finishAndRemoveTask()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(removeIfClosed)
        super.onDestroy()
    }

    companion object {
        /** How far apart the tab leaving the screen and the browser reporting a minimize can be.
         * Chrome took over 2 seconds on a slow device. */
        private const val MINIMIZE_REPORT_MS = 5000L
        private const val TAG = "WebTabActivity"
        private const val EXTRA_URL = "url"
        private const val EXTRA_NAME = "name"

        /** Opens [url] in [launcher]'s task, replacing the page that is open there, if any. */
        fun intentFor(context: Context, launcher: WebLauncher, url: String): Intent =
            Intent(context, WebTabActivity::class.java)
                .setData(taskId(launcher))
                .addFlags(
                    // CLEAR_TASK closes whatever the task still holds, including a tab whose host is gone.
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_CLEAR_TASK
                )
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_NAME, launcher.name)

        /** Opens [url] for [launcher] in a fresh task, closing the page it has open, if any. */
        fun open(context: Context, launcher: WebLauncher, url: String): CommandResult {
            // Reusing the task of a minimized tab doesn't work: closing the tab sends that task to
            // the back, hiding the new page.
            try {
                tasksOf(context, launcher).forEach { it.finishAndRemoveTask() }
            } catch (e: Exception) {
                Log.w(TAG, "could not close ${launcher.name}", e)
            }
            return ActivityStarter.start(context, intentFor(context, launcher, url), launcher.name)
        }

        /** Brings [launcher]'s open page to the front as the user left it. False if there is none. */
        fun resume(context: Context, launcher: WebLauncher): Boolean {
            // Older versions can't tell whether the task still has a tab in it.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false

            val host = ComponentName(context, WebTabActivity::class.java)
            return try {
                val task = tasksOf(context, launcher).firstOrNull {
                    // With the host on top there is no tab in the task: it is minimized, was dismissed
                    // while minimized, or the browser moved it to a task of its own. A tab without a
                    // host is fine: updating T-UI removes the host but leaves the browser's tab open.
                    val top = it.taskInfo.topActivity
                    top != null && top != host
                } ?: return false
                task.moveToFront()
                Log.i(TAG, "resumed ${launcher.name}")
                true
            } catch (e: Exception) {
                // The task can disappear between finding it and moving it; open a new one instead.
                Log.w(TAG, "could not resume ${launcher.name}", e)
                false
            }
        }

        private fun tasksOf(context: Context, launcher: WebLauncher): List<ActivityManager.AppTask> {
            val host = ComponentName(context, WebTabActivity::class.java)
            val id = taskId(launcher)
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            return manager.appTasks.filter {
                val intent = it.taskInfo.baseIntent
                intent.component == host && intent.data == id
            }
        }

        /**
         * Identifies [launcher]'s task: Android reuses a document task whose intent data matches.
         * Includes the configured url, so editing the launcher doesn't resume the old page.
         */
        private fun taskId(launcher: WebLauncher): Uri = Uri.fromParts("tui-web", launcher.name, launcher.url)
    }
}
