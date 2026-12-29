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
import com.vortexdns.app.DnsEventLog
import com.vortexdns.app.MainActivity
import com.vortexdns.app.R
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

class DnsVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private var packetReader: Thread? = null
    private var requestExecutor: ExecutorService? = null
    private val outputLock = Any()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpn()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val primaryV4 = intent.getStringExtra(EXTRA_IPV4_PRIMARY) ?: "1.1.1.1"
                val secondaryV4 = intent.getStringExtra(EXTRA_IPV4_SECONDARY) ?: ""
                val providerName = intent.getStringExtra(EXTRA_PROVIDER_NAME) ?: "Cloudflare 1.1.1.1"
                startForegroundCompat(providerName)
                try {
                    establishTunnel(providerName, primaryV4, secondaryV4)
                } catch (error: IOException) {
                    DnsEventLog.record("ERROR", "No se pudo iniciar la VPN: ${error.message ?: "error de E/S"}")
                    stopVpn()
                    stopSelf()
                } catch (error: IllegalArgumentException) {
                    DnsEventLog.record("ERROR", "Servidor DNS no válido: ${error.message ?: "dirección inválida"}")
                    stopVpn()
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun establishTunnel(providerName: String, primaryV4: String, secondaryV4: String) {
        stopTunnel()
        require(primaryV4.isNotBlank()) { "El proveedor no tiene una dirección IPv4" }

        val builder = Builder()
            .setSession("VortexDNS - $providerName")
            .setMtu(1500)
            .addAddress("10.215.173.1", 30)
            .addDnsServer(primaryV4)
            .addRoute(primaryV4, 32)
            .addDisallowedApplication(packageName)

        if (secondaryV4.isNotBlank() && secondaryV4 != primaryV4) {
            builder.addDnsServer(secondaryV4)
            builder.addRoute(secondaryV4, 32)
        }

        val establishedInterface = builder.establish()
            ?: throw IOException("Android no permitió establecer la interfaz VPN")

        vpnInterface = establishedInterface
        requestExecutor = ThreadPoolExecutor(
            4,
            4,
            0L,
            TimeUnit.MILLISECONDS,
            ArrayBlockingQueue(128),
            ThreadPoolExecutor.AbortPolicy()
        )
        DnsEventLog.setVpnRunning(true, providerName)
        DnsEventLog.record("INFO", "Reenvío DNS UDP habilitado hacia $primaryV4")
        if (secondaryV4.isNotBlank() && secondaryV4 != primaryV4) {
            DnsEventLog.record("INFO", "DNS secundario: $secondaryV4")
        }
        startPacketReader(establishedInterface)
    }

    private fun startPacketReader(tun: ParcelFileDescriptor) {
        packetReader = Thread({
            try {
                val input = FileInputStream(tun.fileDescriptor)
                val output = FileOutputStream(tun.fileDescriptor)
                val packetBuffer = ByteArray(32767)
                while (DnsEventLog.vpnRunning.value) {
                    val packetLength = input.read(packetBuffer)
                    if (packetLength < 0) break
                    val query = DnsIpv4PacketCodec.parseQuery(packetBuffer, packetLength) ?: continue
                    try {
                        requestExecutor?.execute { forwardDnsQuery(query, output) }
                    } catch (error: RejectedExecutionException) {
                        DnsEventLog.record("WARN", "Consulta DNS omitida: cola temporalmente llena")
                    }
                }
            } catch (error: IOException) {
                if (DnsEventLog.vpnRunning.value) {
                    DnsEventLog.record("ERROR", "Se interrumpió la lectura de la VPN: ${error.message ?: "error de E/S"}")
                    stopVpn()
                }
            }
        }, "VortexDNS-TUN").apply {
            isDaemon = true
            start()
        }
    }

    private fun forwardDnsQuery(query: DnsIpv4PacketCodec.Query, output: FileOutputStream) {
        val serverIp = query.destinationAddress.joinToString(".") { (it.toInt() and 0xFF).toString() }
        try {
            val serverAddress = InetAddress.getByAddress(query.destinationAddress)
            DatagramSocket().use { socket ->
                if (!protect(socket)) throw IOException("No se pudo excluir el socket DNS de la VPN")
                socket.soTimeout = DNS_TIMEOUT_MS
                socket.connect(serverAddress, DNS_PORT)
                socket.send(DatagramPacket(query.dnsPayload, query.dnsPayload.size))

                val responseBuffer = ByteArray(MAX_DNS_RESPONSE_SIZE)
                val response = DatagramPacket(responseBuffer, responseBuffer.size)
                socket.receive(response)
                val responsePayload = response.data.copyOf(response.length)
                val packets = DnsIpv4PacketCodec.responsePackets(query, responsePayload)
                synchronized(outputLock) {
                    if (!DnsEventLog.vpnRunning.value) return
                    packets.forEach { output.write(it) }
                }
                DnsEventLog.record(
                    "DNS",
                    "Respuesta de ${serverAddress.hostAddress}: ${responsePayload.size} bytes"
                )
            }
        } catch (error: SocketTimeoutException) {
            DnsEventLog.record("ERROR", "El servidor $serverIp no respondió en ${DNS_TIMEOUT_MS / 1000} s")
        } catch (error: IOException) {
            DnsEventLog.record("ERROR", "Fallo DNS en $serverIp: ${error.message ?: "error de red"}")
        } catch (error: IllegalArgumentException) {
            DnsEventLog.record("ERROR", "Respuesta DNS inválida: ${error.message ?: "paquete no válido"}")
        }
    }

    private fun startForegroundCompat(providerName: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "VortexDNS VPN",
                NotificationManager.IMPORTANCE_LOW
            )
        )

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

    private fun stopTunnel() {
        DnsEventLog.setVpnRunning(false)
        requestExecutor?.shutdownNow()
        requestExecutor = null
        packetReader = null
        try {
            vpnInterface?.close()
        } catch (error: IOException) {
            DnsEventLog.record("ERROR", "No se pudo cerrar la interfaz VPN: ${error.message ?: "error de E/S"}")
        }
        vpnInterface = null
    }

    private fun stopVpn() {
        stopTunnel()
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onRevoke() {
        stopVpn()
        stopSelf()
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
        const val EXTRA_PROVIDER_NAME = "provider_name"
        private const val CHANNEL_ID = "vortexdns_vpn_channel"
        private const val NOTIFICATION_ID = 7701
        private const val DNS_PORT = 53
        private const val DNS_TIMEOUT_MS = 5000
        private const val MAX_DNS_RESPONSE_SIZE = 65507
    }
}
