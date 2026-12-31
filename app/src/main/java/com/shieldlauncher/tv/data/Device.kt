package com.shieldlauncher.tv.data

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.tv.TvContract
import android.media.tv.TvInputManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.StatFs
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.net.toUri
import com.shieldlauncher.tv.model.AppEntry
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

const val PLEZY = "com.edde746.plezy"
const val PLEX = "com.plexapp.android"
const val YOUTUBE = "com.google.android.youtube.tv"

enum class Link { Offline, Wifi, Ethernet }

data class TvInput(val label: String, val uri: Uri)

/** Everything the launcher asks of the system around it. */
class Device(private val context: Context) {
    private val pm = context.packageManager
    private val homeAlias = ComponentName(context.packageName, "com.shieldlauncher.tv.HomeAlias")

    fun open(app: AppEntry, animation: Bundle? = null): Boolean = start(
        Intent(Intent.ACTION_MAIN)
            .addCategory(if (app.isTv) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(app.key, app.activity))
            .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
        "Could not open ${app.label}",
        animation,
    )

    fun appInfo(app: AppEntry) = start(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(app)),
        "App info is not available",
    )

    /** Shows Android's own confirmation; nothing is removed without it. */
    fun uninstall(app: AppEntry) = start(Intent(Intent.ACTION_DELETE, packageUri(app)), "This app can't be uninstalled")

    fun settings() = start(Intent(Settings.ACTION_SETTINGS), "Settings are not available")
    fun network() = start(Intent(Settings.ACTION_WIFI_SETTINGS), "Network settings are not available")
    fun storage() = start(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS), "Storage settings are not available")

    fun searchStore(query: String) = start(
        Intent(Intent.ACTION_VIEW, "market://search?c=apps&q=${Uri.encode(query)}".toUri()),
        "Play Store is not available",
    )

    /** Android TV's own search would be better, but it only answers apps that Google trusts. */
    fun searchYouTube(text: String) = start(
        Intent(Intent.ACTION_VIEW, "https://www.youtube.com/results?search_query=${Uri.encode(text)}".toUri()).setPackage(YOUTUBE),
        "YouTube is not available",
    )

    /** Plezy plays it right away. The Plex app is only asked when Plezy isn't there. */
    fun plex(item: PlexItem): Boolean {
        val plezy = "plezy://play?server=${Uri.encode(item.server)}&id=${Uri.encode(item.id)}"
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, plezy.toUri()).setPackage(PLEZY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        } catch (_: ActivityNotFoundException) {
        }
        val plex = "plex://server://${item.server}/com.plexapp.plugins.library/library/metadata/${item.id}"
        return start(Intent(Intent.ACTION_VIEW, plex.toUri()).setPackage(PLEX), "Neither Plezy nor Plex could open it")
    }

    fun trailer(id: String) = start(
        Intent(Intent.ACTION_VIEW, "https://www.youtube.com/watch?v=$id".toUri()).setPackage(YOUTUBE),
        "YouTube is not available",
    )

    /** Hardware inputs such as HDMI. Empty on devices that only output video. */
    fun inputs(): List<TvInput> {
        val manager = context.getSystemService(TvInputManager::class.java) ?: return emptyList()
        return manager.tvInputList.filter { it.isPassthroughInput }.map {
            TvInput(it.loadLabel(context).toString(), TvContract.buildChannelUriForPassthroughInput(it.id))
        }
    }

    fun open(input: TvInput) = start(Intent(Intent.ACTION_VIEW, input.uri), "Could not open ${input.label}")

    fun freeSpace(): String {
        val stat = StatFs(context.filesDir.path)
        return "%.1f GB free".format(stat.availableBytes / 1_000_000_000.0)
    }

    /** True while no other launcher could answer the Home button. Android's emergency one has a negative priority. */
    fun isOnlyHome(): Boolean =
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .none { it.activityInfo.packageName != context.packageName && it.priority >= 0 }

    /** Whether Android may offer this launcher when Home is pressed. */
    var offeredAsHome: Boolean
        get() = pm.getComponentEnabledSetting(homeAlias) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        set(value) = pm.setComponentEnabledSetting(
            homeAlias,
            if (value) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            PackageManager.DONT_KILL_APP,
        )

    val link: Flow<Link> = callbackFlow {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                trySend(if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) Link.Ethernet else Link.Wifi)
            }

            override fun onLost(network: Network) {
                trySend(Link.Offline)
            }
        }
        if (manager.activeNetwork == null) trySend(Link.Offline)
        manager.registerDefaultNetworkCallback(callback)
        awaitClose { manager.unregisterNetworkCallback(callback) }
    }.conflate()

    private fun packageUri(app: AppEntry) = Uri.fromParts("package", app.key, null)

    private fun start(intent: Intent, failure: String, animation: Bundle? = null): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), animation)
        true
    } catch (e: ActivityNotFoundException) {
        fail(failure, e)
    } catch (e: SecurityException) {
        fail(failure, e)
    }

    private fun fail(message: String, cause: Exception): Boolean {
        Log.w("Device", message, cause)
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        return false
    }
}
