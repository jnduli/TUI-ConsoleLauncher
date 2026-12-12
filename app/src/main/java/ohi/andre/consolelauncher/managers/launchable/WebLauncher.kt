package ohi.andre.consolelauncher.managers.launchable

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.parcelize.Parcelize
import kotlinx.serialization.Serializable
import nl.adaptivity.xmlutil.serialization.XmlSerialName
import ohi.andre.consolelauncher.WebTabActivity
import ohi.andre.consolelauncher.commands.CommandResult

@Parcelize
@Serializable
@XmlSerialName("web", "", "")
data class WebLauncher(val name: String, val url: String, override var launchTimes: Int = 0) : Launchable, android.os.Parcelable {

    // WebActivity no longer exists (pages open in a Custom Tab, see WebTabActivity); this name is
    // kept unchanged because AppsManager matches launchables by componentName.
    @kotlinx.serialization.Transient
    override var componentName: ComponentName? = ComponentName("ohi.andre.consolelauncher", "ohi.andre.consolelauncher.WebActivity")

    /** Returns to this launcher's page if it is still open, otherwise opens it. */
    override fun launch(context: Context): CommandResult {
        launchTimes++
        if (WebTabActivity.resume(context, this)) return CommandResult.Empty
        return WebTabActivity.open(context, this, url)
    }

    override fun toIntent(context: Context): Intent = WebTabActivity.intentFor(context, this, url)

    /** Always loads the new search, replacing this launcher's page if one is open. */
    fun launchWithQuery(context: Context, query: String): CommandResult {
        val resolvedUrl = url.replace("%s", Uri.encode(query))
        return WebTabActivity.open(context, this, resolvedUrl)
    }

    override fun names() : Set<String>{
        return setOf(name)
    }

    override fun name(): String {
        return name
    }

    override fun storageKey(): String = name
}
