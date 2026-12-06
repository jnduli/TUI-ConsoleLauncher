package ohi.andre.consolelauncher.managers.launchable

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.parcelize.Parcelize
import kotlinx.serialization.Serializable
import nl.adaptivity.xmlutil.serialization.XmlSerialName
import ohi.andre.consolelauncher.cli.ActivityStarter
import ohi.andre.consolelauncher.commands.CommandResult

@Parcelize
@Serializable
@XmlSerialName("web", "", "")
data class WebLauncher(val name: String, val url: String, override var launchTimes: Int = 0) : Launchable, android.os.Parcelable {

    // No activity of ours renders web launchers any more (they open in a Custom Tab); this name is
    // kept unchanged because AppsManager matches launchables by componentName.
    @kotlinx.serialization.Transient
    override var componentName: ComponentName? = ComponentName("ohi.andre.consolelauncher", "ohi.andre.consolelauncher.WebActivity")

    override fun toIntent(context: Context): Intent = WebTabs.intentFor(context, url)

    fun launchWithQuery(context: Context, query: String): CommandResult {
        val resolvedUrl = url.replace("%s", Uri.encode(query))
        return ActivityStarter.start(context, WebTabs.intentFor(context, resolvedUrl), name)
    }

    override fun names() : Set<String>{
        return setOf(name)
    }

    override fun name(): String {
        return name
    }

    override fun storageKey(): String = name
}
