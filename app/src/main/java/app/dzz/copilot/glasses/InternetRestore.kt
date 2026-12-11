package app.dzz.copilot.glasses

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * After an import the phone leaves the glasses' Wi‑Fi (which has no internet). Some Samsung
 * builds stay stuck on it, or on Wi‑Fi without validation, until the user toggles Wi‑Fi.
 * This checks that a validated internet network comes back and nudges Android if it doesn't.
 * (Apps cannot toggle Wi‑Fi on Android 10+, so the last resort is telling the user.)
 */
class InternetRestore(context: Context) {
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)

    /** True when the phone is back on a validated internet connection. */
    suspend fun ensureInternet(glassesNetwork: Network?): Boolean {
        val cm = connectivity ?: return true
        if (waitValidated(cm, glassesNetwork, FIRST_WAIT_MS)) return true
        // Ask Android to re-evaluate the current network and to bring up an internet one.
        cm.activeNetwork?.let { runCatching { cm.reportNetworkConnectivity(it, false) } }
        val callback = object : ConnectivityManager.NetworkCallback() {}
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { cm.requestNetwork(request, callback) }
        return try {
            waitValidated(cm, glassesNetwork, SECOND_WAIT_MS)
        } finally {
            runCatching { cm.unregisterNetworkCallback(callback) }
        }
    }

    private suspend fun waitValidated(cm: ConnectivityManager, glasses: Network?, timeoutMs: Long): Boolean =
        withTimeoutOrNull(timeoutMs) {
            while (!hasInternet(cm, glasses)) delay(POLL_MS)
            true
        } ?: false

    private fun hasInternet(cm: ConnectivityManager, glasses: Network?): Boolean {
        val active = cm.activeNetwork ?: return false
        if (active == glasses) return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private companion object {
        const val FIRST_WAIT_MS = 10_000L
        const val SECOND_WAIT_MS = 15_000L
        const val POLL_MS = 500L
    }
}
