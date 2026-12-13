package app.allfun.data.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * What the connection is like, in the one detail stream selection needs: how much
 * bandwidth is plausibly available and whether it costs the user data.
 *
 * This is deliberately a coarse classification rather than a measurement. Measuring
 * throughput means spending data and time before playback starts, and the torrent engine
 * would only report on the one swarm already chosen. Wi-Fi vs mobile plus the link speed
 * Android already knows is free and instant, and it is enough to choose between a
 * 720p release and a 4K remux. When the guess is wrong the player's stream picker is one
 * tap away, and [Unknown] makes the ranking fall back to the old behaviour.
 */
enum class ConnectionClass {
    /** Wi-Fi, Ethernet and similar unmetered links that report a fast link speed. */
    FAST,

    /** Wi-Fi that reports a slow or unknown link speed. Playable, but buffering is costly. */
    MODERATE,

    /** Metered mobile data, or Wi-Fi Android reports below a megabit. */
    SLOW,

    /** No answer yet, or a network with no capabilities. Ranking uses the default. */
    UNKNOWN
}

/** The one connection fact the download queue needs: may it spend the user's data? */
class NetworkState(private val context: Context) {

    /** True only when there is an internet connection that is explicitly metered. */
    fun isMetered(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    /**
     * Whether there is a connection that can actually reach the internet.
     *
     * [isMetered] deliberately answers false when there is no network at all, because the
     * stream ranker then falls back to [ConnectionClass.UNKNOWN]. The download queue needs
     * the opposite answer: no network is not "unmetered", it is "do not start yet".
     *
     * `INTERNET` alone is not enough. A hotel or airport Wi-Fi advertises it while it is
     * still showing its sign-in page, so every request is redirected to that page and a
     * download "fails" with an HTML body instead of waiting. Android marks a network
     * `VALIDATED` once its captive-portal probe succeeds, which is the difference between
     * "there is a network" and "the internet answers".
     */
    fun isOnline(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return canReachInternet(
            hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        )
    }

    /**
     * The current link, for choosing a release size.
     *
     * A metered connection is [ConnectionClass.SLOW] regardless of speed: the user is
     * paying per byte, so a phone tethering on 5G should still get the smaller release.
     * An unmetered link is classified by the download bandwidth Android reports, which is
     * the link rate rather than real throughput, so the thresholds are generous and only
     * separate "clearly slow" from "clearly fast".
     */
    fun connectionClass(): ConnectionClass {
        val manager = context.getSystemService(ConnectivityManager::class.java)
            ?: return ConnectionClass.UNKNOWN
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
            ?: return ConnectionClass.UNKNOWN
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return ConnectionClass.UNKNOWN
        }
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
            return ConnectionClass.SLOW
        }
        return connectionClassFor(metered = false, linkKbps = capabilities.linkDownstreamBandwidthKbps)
    }
}

/**
 * The classification rule, separated from the platform calls so it can be unit-tested.
 *
 * A metered link is slow for our purpose regardless of its speed: the user pays per byte,
 * so a phone tethering on 5G should still be offered the smaller release. Among unmetered
 * links, 0 means "Android could not measure it" (some Wi-Fi drivers and VPNs), which is
 * treated as moderate rather than slow - guessing slow would wrongly cap quality on a
 * perfectly good link.
 */
internal fun connectionClassFor(metered: Boolean, linkKbps: Int): ConnectionClass = when {
    metered -> ConnectionClass.SLOW
    linkKbps <= 0 -> ConnectionClass.MODERATE
    linkKbps < SLOW_LINK_KBPS -> ConnectionClass.SLOW
    linkKbps < FAST_LINK_KBPS -> ConnectionClass.MODERATE
    else -> ConnectionClass.FAST
}

/**
 * The "may a transfer start?" rule, separated from the platform calls so it can be
 * unit-tested.
 *
 * A network is usable when it claims internet access and Android has proved it answers.
 * An unvalidated network is one still behind a sign-in page or one whose probe has not
 * run yet: its requests go somewhere that is not the server, so a download starting on it
 * spends its retry budget and fails. Waiting costs nothing, because a network change wakes
 * the queue.
 */
internal fun canReachInternet(hasInternet: Boolean, isValidated: Boolean): Boolean =
    hasInternet && isValidated

/**
 * Whether a transfer may spend data on the current link.
 *
 * This is the whole "Wi-Fi only" rule, kept separate from the platform calls so the
 * matrix can be tested: any connection is allowed unless the user asked for Wi-Fi only,
 * and then only a link Android reports as unmetered qualifies. Mobile data is metered,
 * so it parks instead of downloading; a Wi-Fi link the user marked metered behaves the
 * same way, because that is what the mark means.
 */
internal fun mayDownload(wifiOnly: Boolean, metered: Boolean): Boolean =
    !wifiOnly || !metered

/** Below ~1.5 Mbit/s almost nothing streams comfortably. */
private const val SLOW_LINK_KBPS = 1_500

/** ~10 Mbit/s and up is a normal home Wi-Fi link. */
private const val FAST_LINK_KBPS = 10_000
