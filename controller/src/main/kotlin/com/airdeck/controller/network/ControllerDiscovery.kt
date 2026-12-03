package com.airdeck.controller.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.airdeck.protocol.DiscoveryCodec
import com.airdeck.protocol.DiscoveryProbe
import com.airdeck.protocol.ProtocolConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException

data class DiscoveredTarget(
    val deviceId: String,
    val deviceName: String,
    val host: String,
    val port: Int,
    val screenWidthPx: Int = 0,
    val screenHeightPx: Int = 0,
    val source: String
)

class ControllerDiscoveryManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val controllerNameProvider: () -> String
) {
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val _discoveredTargets = MutableStateFlow<List<DiscoveredTarget>>(emptyList())
    val discoveredTargets: StateFlow<List<DiscoveredTarget>> = _discoveredTargets.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var udpJob: Job? = null

    fun startScan() {
        stopScan()
        _isScanning.value = true
        _discoveredTargets.value = emptyList()
        acquireMulticastLock()
        startNsdDiscovery()
        startUdpDiscovery()
    }

    fun stopScan() {
        _isScanning.value = false
        stopNsdDiscovery()
        udpJob?.cancel()
        udpJob = null
        releaseMulticastLock()
    }

    suspend fun verifyTcpReachability(host: String, port: Int, timeoutMs: Int = 1800): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host.trim(), port), timeoutMs)
                    true
                }
            }.getOrDefault(false)
        }

    private fun startNsdDiscovery() {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit

            override fun onServiceFound(service: NsdServiceInfo) {
                if (!service.serviceType.contains("_airdeck")) return
                resolveNsdService(service)
            }

            override fun onServiceLost(service: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = listener
        runCatching {
            nsdManager.discoverServices(ProtocolConstants.NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveNsdService(service: NsdServiceInfo) {
        runCatching {
            nsdManager.resolveService(
                service,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val host = info.host?.hostAddress ?: return
                        if (host.contains(':')) return // Prefer IPv4 for direct socket consistency
                        val cleanName = info.serviceName.removePrefix(ProtocolConstants.NSD_SERVICE_NAME_PREFIX)
                        upsertTarget(
                            DiscoveredTarget(
                                deviceId = "nsd-$host-${info.port}",
                                deviceName = cleanName.ifBlank { host },
                                host = host,
                                port = info.port,
                                source = "NSD/mDNS"
                            )
                        )
                    }
                }
            )
        }
    }

    private fun stopNsdDiscovery() {
        val listener = discoveryListener ?: return
        discoveryListener = null
        runCatching { nsdManager.stopServiceDiscovery(listener) }
    }

    private fun startUdpDiscovery() {
        udpJob = scope.launch(Dispatchers.IO) {
            runCatching {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    socket.soTimeout = 600
                    val probeBytes = DiscoveryCodec.encodeProbe(
                        DiscoveryProbe(controllerName = controllerNameProvider())
                    ).toByteArray(Charsets.UTF_8)

                    val broadcastTargets = collectBroadcastAddresses()
                    val buffer = ByteArray(2048)

                    repeat(6) { round ->
                        if (!isActive) return@use
                        broadcastTargets.forEach { addr ->
                            runCatching {
                                socket.send(
                                    DatagramPacket(
                                        probeBytes,
                                        probeBytes.size,
                                        addr,
                                        ProtocolConstants.DISCOVERY_UDP_PORT
                                    )
                                )
                            }
                        }

                        val deadline = System.currentTimeMillis() + 900L
                        while (isActive && System.currentTimeMillis() < deadline) {
                            try {
                                val packet = DatagramPacket(buffer, buffer.size)
                                socket.receive(packet)
                                val raw = String(packet.data, 0, packet.length, Charsets.UTF_8)
                                val ann = DiscoveryCodec.decodeAnnouncement(raw).getOrNull() ?: continue
                                if (ann.magic != DiscoveryProbe.DISCOVERY_MAGIC) continue
                                val host = packet.address?.hostAddress ?: continue
                                upsertTarget(
                                    DiscoveredTarget(
                                        deviceId = ann.deviceId,
                                        deviceName = ann.deviceName,
                                        host = host,
                                        port = ann.wsPort,
                                        screenWidthPx = ann.screenWidthPx,
                                        screenHeightPx = ann.screenHeightPx,
                                        source = "LAN/Hotspot UDP"
                                    )
                                )
                            } catch (_: SocketTimeoutException) {
                                break
                            }
                        }
                        if (round < 5) delay(400L)
                    }
                }
            }
            _isScanning.value = false
        }
    }

    private fun collectBroadcastAddresses(): List<InetAddress> {
        val addresses = linkedSetOf<InetAddress>()
        runCatching { addresses.add(InetAddress.getByName("255.255.255.255")) }
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            for (iface in ifaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (ifaceAddr in iface.interfaceAddresses) {
                    val addr = ifaceAddr.address
                    if (addr is Inet4Address) {
                        ifaceAddr.broadcast?.let { addresses.add(it) }
                    }
                }
            }
        }
        return addresses.toList()
    }

    private fun upsertTarget(target: DiscoveredTarget) {
        val current = _discoveredTargets.value.toMutableList()
        val idx = current.indexOfFirst { it.host == target.host && it.port == target.port }
        if (idx >= 0) {
            val existing = current[idx]
            // Prefer UDP announcement metadata when available because it carries screen size + deviceId
            val merged = if (target.screenWidthPx > 0) target else existing.copy(deviceName = target.deviceName)
            current[idx] = merged
        } else {
            current.add(target)
        }
        _discoveredTargets.value = current
    }

    private fun acquireMulticastLock() {
        runCatching {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("airdeck_nsd_lock")?.apply {
                    setReferenceCounted(false)
                }
            }
            multicastLock?.acquire()
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
    }
}

