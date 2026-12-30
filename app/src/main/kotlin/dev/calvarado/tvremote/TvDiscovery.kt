package dev.calvarado.tvremote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import java.net.Inet4Address
import kotlin.coroutines.resume
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flatMapMerge
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.suspendCancellableCoroutine

data class FoundTv(val name: String, val host: String)

/** Finds the TVs that announce the Android TV remote service on the local network. */
class TvDiscovery(context: Context) {
    private val nsd = context.getSystemService(NsdManager::class.java)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun search(): Flow<FoundTv> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        // At once, so that a TV that does not answer does not hold back the others.
        services().flatMapMerge { service -> flow { resolve(service)?.let { emit(it) } } }
    } else {
        // Before Android 14 the system resolves only one at a time.
        services().mapNotNull { resolve(it) }
    }

    private fun services(): Flow<NsdServiceInfo> = callbackFlow {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(service: NsdServiceInfo) {
                trySend(service)
            }

            override fun onServiceLost(service: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) {
                close()
            }

            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
        }
        nsd.discoverServices("_androidtvremote2._tcp", NsdManager.PROTOCOL_DNS_SD, listener)
        awaitClose { runCatching { nsd.stopServiceDiscovery(listener) } }
    }

    @Suppress("DEPRECATION") // The replacement needs Android 14.
    private suspend fun resolve(service: NsdServiceInfo): FoundTv? = suspendCancellableCoroutine { continuation ->
        val listener = object : NsdManager.ResolveListener {
            override fun onServiceResolved(resolved: NsdServiceInfo) {
                val host = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    resolved.hostAddresses.run { firstOrNull { it is Inet4Address } ?: firstOrNull() }
                } else {
                    resolved.host
                }
                continuation.resume(host?.hostAddress?.let { FoundTv(resolved.serviceName, it) })
            }

            override fun onResolveFailed(service: NsdServiceInfo, error: Int) = continuation.resume(null)
        }
        nsd.resolveService(service, listener)
        continuation.invokeOnCancellation {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // It throws when the answer has just arrived.
                runCatching { nsd.stopServiceResolution(listener) }
            }
        }
    }
}
