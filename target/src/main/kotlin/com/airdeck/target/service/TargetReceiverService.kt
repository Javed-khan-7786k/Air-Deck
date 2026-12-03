package com.airdeck.target.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.airdeck.protocol.DiscoveryAnnouncement
import com.airdeck.protocol.ProtocolConstants
import com.airdeck.target.MainActivity
import com.airdeck.target.R
import com.airdeck.target.TargetApplication
import com.airdeck.target.data.TargetSettings
import com.airdeck.target.input.RemoteInputAccessibilityService
import com.airdeck.target.input.RemoteInputMethodService
import com.airdeck.target.input.StandardAndroidInputBackend
import com.airdeck.target.network.ActiveSessionInfo
import com.airdeck.target.network.NetworkAddressHelper
import com.airdeck.target.network.OverlaySessionSink
import com.airdeck.target.network.PairedControllerStore
import com.airdeck.target.network.TargetDiscoveryBroadcaster
import com.airdeck.target.network.TargetWebSocketServer
import com.airdeck.target.overlay.PointerOverlayManager
import com.airdeck.target.overlay.ScreenDimensions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class TargetServiceStatus(
    val isRunning: Boolean = false,
    val listeningPort: Int = ProtocolConstants.DEFAULT_WS_PORT,
    val localIpAddresses: List<String> = emptyList(),
    val activeSession: ActiveSessionInfo? = null,
    val lastError: String? = null
)

class TargetReceiverService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var overlayManager: PointerOverlayManager
    private lateinit var inputBackend: StandardAndroidInputBackend
    private var webSocketServer: TargetWebSocketServer? = null
    private var discoveryBroadcaster: TargetDiscoveryBroadcaster? = null
    private var currentSettings = TargetSettings()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        val app = application as TargetApplication
        overlayManager = PointerOverlayManager(this)
        inputBackend = StandardAndroidInputBackend(this, overlayManager)

        serviceScope.launch {
            currentSettings = app.preferencesRepository.ensureInitialized()
            inputBackend.updateSettings(currentSettings)
            startServerAndDiscovery(currentSettings)

            app.preferencesRepository.settingsFlow.collect { updated ->
                val portChanged = updated.wsPort != currentSettings.wsPort
                val nameChanged = updated.deviceName != currentSettings.deviceName
                currentSettings = updated
                inputBackend.updateSettings(updated)
                if (portChanged) {
                    startServerAndDiscovery(updated)
                } else if (nameChanged) {
                    discoveryBroadcaster?.start(updated.wsPort, updated.deviceName)
                }
            }
        }

        serviceScope.launch {
            combine(
                RemoteInputAccessibilityService.instance,
                RemoteInputMethodService.inputActive
            ) { _, _ -> Unit }.collect {
                webSocketServer?.broadcastCapabilitiesAndMetrics()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_DISCONNECT_CLIENT -> {
                webSocketServer?.disconnectActiveController()
            }
            ACTION_REFRESH_IPS -> {
                _status.value = _status.value.copy(
                    localIpAddresses = NetworkAddressHelper.getLocalIpv4Addresses()
                )
            }
        }
        startAsForeground(buildNotification(_status.value.activeSession))
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        webSocketServer?.broadcastCapabilitiesAndMetrics()
    }

    override fun onDestroy() {
        discoveryBroadcaster?.stop()
        webSocketServer?.shutdown()
        overlayManager.detach()
        _status.value = TargetServiceStatus(isRunning = false)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startServerAndDiscovery(settings: TargetSettings) {
        discoveryBroadcaster?.stop()
        webSocketServer?.shutdown()

        val app = application as TargetApplication
        val controllerStore = object : PairedControllerStore {
            override suspend fun savePairedController(record: com.airdeck.target.data.PairedControllerRecord) {
                app.preferencesRepository.savePairedController(record)
            }
        }
        val overlaySink = object : OverlaySessionSink {
            override fun currentScreenDimensions(): ScreenDimensions = overlayManager.currentScreenDimensions()
            override fun setClientConnected(connected: Boolean) = overlayManager.setClientConnected(connected)
        }
        val server = TargetWebSocketServer(
            port = settings.wsPort,
            scope = serviceScope,
            controllerStore = controllerStore,
            inputBackend = inputBackend,
            overlaySink = overlaySink,
            settingsProvider = { currentSettings }
        )
        webSocketServer = server
        server.start()

        val broadcaster = TargetDiscoveryBroadcaster(this, serviceScope) {
            val dims = overlayManager.currentScreenDimensions()
            DiscoveryAnnouncement(
                deviceId = currentSettings.deviceId,
                deviceName = currentSettings.deviceName,
                wsPort = currentSettings.wsPort,
                screenWidthPx = dims.widthPx,
                screenHeightPx = dims.heightPx,
                requiresPin = true
            )
        }
        discoveryBroadcaster = broadcaster
        broadcaster.start(settings.wsPort, settings.deviceName)

        serviceScope.launch {
            combine(
                server.serverRunning,
                server.activeSession,
                server.lastError
            ) { running, session, error ->
                TargetServiceStatus(
                    isRunning = running,
                    listeningPort = settings.wsPort,
                    localIpAddresses = NetworkAddressHelper.getLocalIpv4Addresses(),
                    activeSession = session,
                    lastError = error
                )
            }.collect { newStatus ->
                _status.value = newStatus
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID, buildNotification(newStatus.activeSession))
            }
        }
    }

    private fun startAsForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(session: ActiveSessionInfo?): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TargetReceiverService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val text = if (session != null) {
            "Connected: ${session.controllerName} (${session.remoteAddress})"
        } else {
            val ips = NetworkAddressHelper.getLocalIpv4Addresses().firstOrNull() ?: "Waiting for Wi-Fi/Hotspot"
            "Listening on $ips:${currentSettings.wsPort}"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_target)
            .setContentTitle("AirDeck Target Receiver")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "airdeck_target_channel"
        private const val NOTIFICATION_ID = 4701
        const val ACTION_STOP = "com.airdeck.target.STOP"
        const val ACTION_DISCONNECT_CLIENT = "com.airdeck.target.DISCONNECT_CLIENT"
        const val ACTION_REFRESH_IPS = "com.airdeck.target.REFRESH_IPS"

        private val _status = MutableStateFlow(TargetServiceStatus())
        val status: StateFlow<TargetServiceStatus> = _status.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, TargetReceiverService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, TargetReceiverService::class.java))
        }

        fun disconnectClient(context: Context) {
            context.startService(
                Intent(context, TargetReceiverService::class.java).apply {
                    action = ACTION_DISCONNECT_CLIENT
                }
            )
        }

        fun refreshIps(context: Context) {
            context.startService(
                Intent(context, TargetReceiverService::class.java).apply {
                    action = ACTION_REFRESH_IPS
                }
            )
        }
    }
}

