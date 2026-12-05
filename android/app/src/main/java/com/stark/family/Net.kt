package com.stark.family

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** What Android says about the network (needs ACCESS_NETWORK_STATE, already in the manifest). */
object Net {
    /**
     * NONE = no usable network at all (airplane mode, no Wi-Fi, no mobile data): waiting can never help.
     * LIMITED = a network exists but Android could not confirm internet on it (Wi-Fi without internet, captive portal). It can be
     *           a false alarm, so it is only a reason to do one short check of the relay first, never to refuse.
     * OK = normal.
     */
    enum class State { NONE, LIMITED, OK }

    /** If Android cannot tell, this says OK, so the normal path (talk to the relay) is tried. */
    fun state(ctx: Context): State {
        return try {
            val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return State.OK
            val net = cm.activeNetwork ?: return State.NONE
            val caps = cm.getNetworkCapabilities(net) ?: return State.NONE
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) State.NONE
            else if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) State.LIMITED
            else State.OK
        } catch (e: Exception) {
            State.OK
        }
    }
}
