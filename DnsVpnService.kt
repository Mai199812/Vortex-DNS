package com.vortexdns.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.vortexdns.app.MainActivity
import com.vortexdns.app.R

/**
 * Servicio VPN local para enrutar exclusivamente las consultas DNS (IPv4/IPv6)
 * hacia el proveedor seleccionado. Se puede usar solo o en modo híbrido junto
 * con ShizukuNext para máxima estabilidad en Moto G34 5G.
 */
class DnsVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpn()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val primaryV4 = intent.getStringExtra(EXTRA_IPV4_PRIMARY) ?: "1.1.1.1"
                val secondaryV4 = intent.getStringExtra(EXTRA_IPV4_SECONDARY) ?: "1.0.0.1"
                val primaryV6 = intent.getStringExtra(EXTRA_IPV6_PRIMARY) ?: ""
                val secondaryV6 = intent.getStringExtra(EXTRA_IPV6_SECONDARY) ?: ""
                val name = intent.getStringExtra(EXTRA_PROVIDER_NAME) ?: "Cloudflare 1.1.1.1"
                startForegroundCompat(name)
                establishTunnel(name, primaryV4, secondaryV4, primaryV6, secondaryV6)
            }
        }
        return START_STICKY
    }

    private fun establishTunnel(
        providerName: String,
        primaryV4: String,
        secondaryV4: String,
        primaryV6: String,
        secondaryV6: String
    ) {
        vpnInterface?.close()
        val builder = Builder()
            .setSession("VortexDNS · $providerName")
            .setMtu(1400)
            .addAddress("10.215.173.1", 30)
            .addDnsServer(primaryV4)
            .addRoute(primaryV4, 32)

        if (secondaryV4.isNotBlank() && secondaryV4 != primaryV4) {
            builder.addDnsServer(secondaryV4)
            builder.addRoute(secondaryV4, 32)
        }

        if (primaryV6.isNotBlank()) {
            runCatching {
                builder.addAddress("fd00:215:173::1", 126)
                builder.addDnsServer(primaryV6)
                builder.addRoute(primaryV6, 128)
                if (secondaryV6.isNotBlank() && secondaryV6 != primaryV6) {
                    builder.addDnsServer(secondaryV6)
                    builder.addRoute(secondaryV6, 128)
                }
            }
        }

        // Excluir la propia app para evitar bucles de resolución
        runCatching { builder.addDisallowedApplication(packageName) }

        vpnInterface = builder.establish()
        isRunning = vpnInterface != null
        activeProviderName = providerName
    }

    private fun startForegroundCompat(providerName: String) {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "VortexDNS VPN",
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DnsVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("VortexDNS activo")
            .setContentText("DNS: $providerName")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Desconectar", stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopVpn() {
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        isRunning = false
        activeProviderName = ""
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.vortexdns.app.ACTION_START"
        const val ACTION_STOP = "com.vortexdns.app.ACTION_STOP"
        const val EXTRA_IPV4_PRIMARY = "ipv4_primary"
        const val EXTRA_IPV4_SECONDARY = "ipv4_secondary"
        const val EXTRA_IPV6_PRIMARY = "ipv6_primary"
        const val EXTRA_IPV6_SECONDARY = "ipv6_secondary"
        const val EXTRA_PROVIDER_NAME = "provider_name"
        private const val CHANNEL_ID = "vortexdns_vpn_channel"
        private const val NOTIFICATION_ID = 7701

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var activeProviderName: String = ""
            private set
    }
}
