package app.allfun.data.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** The one connection fact the download queue needs: may it spend the user's data? */
class NetworkState(private val context: Context) {

    /** True only when there is an internet connection that is explicitly metered. */
    fun isMetered(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
