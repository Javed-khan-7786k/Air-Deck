package com.airdeck.target.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.airdeck.protocol.DiscoveryAnnouncement
import com.airdeck.protocol.DiscoveryCodec
import com.airdeck.protocol.DiscoveryProbe
import com.airdeck.protocol.ProtocolConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkAddressHelper {
    fun getLocalIpv4Addresses(): List<String> {
        val result = mutableListOf<String>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        result.add(host)
                    }
                }
            }
        }
        return result.distinct().sortedByDescending {
            when {
                it.startsWith("192.168.") -> 3
                it.startsWith("10.") -> 2
                it.startsWith("172.") -> 1
                else -> 0
            }
        }
    }
}

class TargetDiscoveryBroadcaster(
    private val context: Context,
    private val scope: CoroutineScope,
    private val announcementProvider: () -> DiscoveryAnnouncement
) {
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var udpJob: Job? = null
    private var udpSocket: DatagramSocket? = null

    fun start(wsPort: Int, serviceName: String) {
        stop()
        registerNsd(wsPort, serviceName)
        startUdpResponder()
    }

    fun stop() {
        unregisterNsd()
        udpJob?.cancel()
        udpJob = null
        runCatching { udpSocket?.close() }
        udpSocket = null
    }

    private fun registerNsd(wsPort: Int, deviceName: String) {
        val cleanName = deviceName.replace(Regex("[^A-Za-z0-9 _-]"), "").take(20).ifBlank { "Target" }
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "${ProtocolConstants.NSD_SERVICE_NAME_PREFIX}$cleanName"
            serviceType = ProtocolConstants.NSD_SERVICE_TYPE
            port = wsPort
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(arg0: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching {
            nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun unregisterNsd() {
        val listener = registrationListener ?: return
        registrationListener = null
        runCatching { nsdManager.unregisterService(listener) }
    }

    /**
     * Responds to UDP discovery probes on DISCOVERY_UDP_PORT.
     * Crucial for Android mobile hotspots where mDNS/NSD multicast may be isolated.
     */
    private fun startUdpResponder() {
        udpJob = scope.launch(Dispatchers.IO) {
            runCatching {
                val socket = DatagramSocket(ProtocolConstants.DISCOVERY_UDP_PORT).apply {
                    broadcast = true
                    reuseAddress = true
                }
                udpSocket = socket
                val buffer = ByteArray(2048)
                while (isActive && !socket.isClosed) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    val msg = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val probe = DiscoveryCodec.decodeProbe(msg).getOrNull()
                    if (probe?.magic == DiscoveryProbe.DISCOVERY_MAGIC) {
                        val responseBytes = DiscoveryCodec
                            .encodeAnnouncement(announcementProvider())
                            .toByteArray(Charsets.UTF_8)
                        val reply = DatagramPacket(
                            responseBytes,
                            responseBytes.size,
                            packet.address,
                            packet.port
                        )
                        socket.send(reply)
                    }
                }
            }
        }
    }
}

