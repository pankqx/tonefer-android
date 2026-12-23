package com.pankqx.tonefer.nearby

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import javax.net.SocketFactory

/**
 * Sends local traffic over the Wi‑Fi it belongs to. A friend's hotspot often has no internet, and
 * then Android quietly routes apps over mobile data, where the other phone can't be reached.
 */
class LanNet(context: Context) : NearbyCore.Net {
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    @Suppress("DEPRECATION")
    private fun networkFor(host: InetAddress?): Network? = try {
        if (host !is Inet4Address) null
        else cm.allNetworks.firstOrNull { n ->
            val caps = cm.getNetworkCapabilities(n)
            val local = caps != null && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            local && cm.getLinkProperties(n)?.linkAddresses.orEmpty().any { sameNet(it.address, host, it.prefixLength) }
        }
    } catch (_: Exception) { null }

    private fun sameNet(a: InetAddress, b: InetAddress, prefix: Int): Boolean {
        val x = a.address
        val y = b.address
        if (x.size != 4 || y.size != 4) return false
        for (bit in 0 until prefix) {
            val m = 128 shr (bit % 8)
            if ((x[bit / 8].toInt() and m) != (y[bit / 8].toInt() and m)) return false
        }
        return true
    }

    override fun socket(host: String): Socket = LanSocket()

    override fun bind(s: DatagramSocket, local: InetAddress) {
        s.bind(InetSocketAddress(local, 0))
        try { networkFor(local)?.bindSocket(s) } catch (_: Exception) { }
    }

    private inner class LanSocket : Socket() {
        override fun connect(endpoint: SocketAddress?, timeout: Int) {
            try { networkFor((endpoint as? InetSocketAddress)?.address)?.bindSocket(this) } catch (_: Exception) { }
            super.connect(endpoint, timeout)
        }
    }

    /** The same routing for the laptop connection. */
    val factory: SocketFactory = object : SocketFactory() {
        override fun createSocket(): Socket = LanSocket()
        override fun createSocket(host: String, port: Int): Socket = LanSocket().apply { connect(InetSocketAddress(host, port), 0) }
        override fun createSocket(host: String, port: Int, local: InetAddress, localPort: Int): Socket = createSocket(host, port)
        override fun createSocket(host: InetAddress, port: Int): Socket = LanSocket().apply { connect(InetSocketAddress(host, port), 0) }
        override fun createSocket(host: InetAddress, port: Int, local: InetAddress, localPort: Int): Socket = createSocket(host, port)
    }
}
