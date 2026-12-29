package com.lunz.chat.mesh

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import java.io.Closeable
import javax.net.SocketFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Observes cellular IP networks without assuming that a cellular connection is private.
 *
 * Private LTE/5G deployments commonly expose an ordinary Android cellular transport while
 * routing selected destinations through a private APN/DNN. Android's TRANSPORT_CELLULAR flag
 * alone cannot distinguish that deployment from a public carrier connection. Callers must
 * verify reachability of an explicitly configured, trusted LunzNet gateway before treating a
 * network as a usable private network.
 *
 * This class deliberately does not request or switch the device's default network. It only
 * observes networks and exposes the matching [Network]'s SocketFactory so a gateway client can
 * bind its own sockets to that network.
 */
class PrivateCellularNetworkMonitor(context: Context) : Closeable {

    companion object {
        private const val TAG = "PrivateCellularNetwork"
    }

    /**
     * A point-in-time description of a cellular network visible to this process.
     *
     * [hasInternetCapability] and [isValidated] are diagnostic properties, not requirements:
     * a private APN may intentionally provide access only to private address space.
     */
    data class CellularNetworkInfo(
        val network: Network,
        val hasInternetCapability: Boolean,
        val isValidated: Boolean,
        val isNotMetered: Boolean,
        val downstreamKbps: Int,
        val upstreamKbps: Int
    )

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val lock = Any()
    private val networks = LinkedHashMap<Network, CellularNetworkInfo>()
    private val mutableNetworks = MutableStateFlow<List<CellularNetworkInfo>>(emptyList())

    /** All currently observed cellular networks, including networks without public internet. */
    val cellularNetworks: StateFlow<List<CellularNetworkInfo>> = mutableNetworks.asStateFlow()

    private var isStarted = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            // Capabilities are delivered separately. Do not publish a network until its
            // transport has been confirmed by onCapabilitiesChanged.
            Log.d(TAG, "Cellular network became available")
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                removeNetwork(network)
                return
            }

            val info = CellularNetworkInfo(
                network = network,
                hasInternetCapability = capabilities.hasCapability(
                    NetworkCapabilities.NET_CAPABILITY_INTERNET
                ),
                isValidated = capabilities.hasCapability(
                    NetworkCapabilities.NET_CAPABILITY_VALIDATED
                ),
                isNotMetered = capabilities.hasCapability(
                    NetworkCapabilities.NET_CAPABILITY_NOT_METERED
                ),
                downstreamKbps = capabilities.linkDownstreamBandwidthKbps,
                upstreamKbps = capabilities.linkUpstreamBandwidthKbps
            )

            synchronized(lock) {
                // Ignore callbacks already queued when close() unregisters the listener.
                if (!isStarted) return
                networks[network] = info
                publishLocked()
            }
        }

        override fun onLost(network: Network) {
            removeNetwork(network)
        }

        override fun onUnavailable() {
            Log.i(TAG, "No matching cellular network is currently available")
        }
    }

    /**
     * Begins passive observation. Safe to call more than once.
     *
     * ACCESS_NETWORK_STATE is already required by the application manifest.
     */
    fun start() {
        synchronized(lock) {
            if (isStarted) return
            isStarted = true
        }

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .build()

        try {
            connectivityManager.registerNetworkCallback(request, callback)
        } catch (error: RuntimeException) {
            synchronized(lock) {
                isStarted = false
                networks.clear()
                publishLocked()
            }
            throw error
        }
    }

    /** Returns a socket factory bound to [network], or null if it is no longer observed. */
    fun socketFactoryFor(network: Network): SocketFactory? {
        val isObserved = synchronized(lock) { networks.containsKey(network) }
        return if (isObserved) network.socketFactory else null
    }

    /** Stops observation and clears the published network list. */
    override fun close() {
        val shouldUnregister = synchronized(lock) {
            if (!isStarted) {
                false
            } else {
                isStarted = false
                true
            }
        }

        if (shouldUnregister) {
            try {
                connectivityManager.unregisterNetworkCallback(callback)
            } catch (_: IllegalArgumentException) {
                // The callback may already have been unregistered by the platform.
            }
        }

        synchronized(lock) {
            networks.clear()
            publishLocked()
        }
    }

    private fun removeNetwork(network: Network) {
        synchronized(lock) {
            if (networks.remove(network) != null) {
                publishLocked()
            }
        }
    }

    private fun publishLocked() {
        mutableNetworks.value = networks.values.toList()
    }
}
