package com.example.foodhunter.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

interface NetworkMonitor {
    val isOnline: Flow<Boolean>
}

@Singleton
class AndroidNetworkMonitor @Inject constructor(
    @ApplicationContext private val context: Context
) : NetworkMonitor {

    override val isOnline: Flow<Boolean> = callbackFlow {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        if (cm == null) {
            trySend(false)
            close()
            return@callbackFlow
        }

        val tracker = NetworkTracker(cm, ::trySend)
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            .build()

        cm.registerNetworkCallback(request, tracker)
        trySend(tracker.hasAnyValidatedNetwork())

        awaitClose { cm.unregisterNetworkCallback(tracker) }
    }.distinctUntilChanged()

    private class NetworkTracker(
        private val cm: ConnectivityManager,
        private val emit: (Boolean) -> Unit
    ) : ConnectivityManager.NetworkCallback() {
        private val available = mutableSetOf<Network>()

        override fun onAvailable(network: Network) {
            synchronized(available) { available += network }
            emit(true)
        }

        override fun onLost(network: Network) {
            val isStillOnline: Boolean
            synchronized(available) {
                available -= network
                isStillOnline = available.isNotEmpty()
            }
            emit(isStillOnline)
        }

        fun hasAnyValidatedNetwork(): Boolean {
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
    }
}
