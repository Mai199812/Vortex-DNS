package com.vortexdns.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

data class DnsLogEvent(
    val timestamp: String,
    val level: String,
    val message: String
)

object DnsEventLog {
    private const val MAX_EVENTS = 300
    private val lock = Any()
    private val mutableEvents = MutableStateFlow<List<DnsLogEvent>>(emptyList())
    private val mutableVpnRunning = MutableStateFlow(false)

    val events = mutableEvents.asStateFlow()
    val vpnRunning = mutableVpnRunning.asStateFlow()

    fun record(level: String, message: String) {
        val event = DnsLogEvent(
            timestamp = OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
            level = level,
            message = message
        )
        synchronized(lock) {
            mutableEvents.value = (mutableEvents.value + event).takeLast(MAX_EVENTS)
        }
    }

    fun setVpnRunning(running: Boolean, providerName: String = "") {
        val changed = mutableVpnRunning.value != running
        mutableVpnRunning.value = running
        if (changed) {
            record(
                level = "VPN",
                message = if (running) "Túnel DNS activo: $providerName" else "Túnel DNS detenido"
            )
        }
    }

    fun exportText(): String = synchronized(lock) {
        mutableEvents.value.joinToString(separator = "\n") {
            "${it.timestamp}\t${it.level}\t${it.message}"
        }
    }
}
