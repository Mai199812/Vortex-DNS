package com.vortexdns.app

import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.vortexdns.app.data.DnsCatalog
import com.vortexdns.app.data.DnsProvider
import com.vortexdns.app.vpn.DnsVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

class MainActivity : ComponentActivity() {

    private var pendingProvider: DnsProvider? = null

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            pendingProvider?.let(::startVpnService)
        } else {
            DnsEventLog.record("WARN", "Permiso VPN rechazado; no se cambió la conexión")
        }
        pendingProvider = null
    }

    private val exportLogsLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val output = contentResolver.openOutputStream(uri)
                            ?: throw IOException("Android no pudo abrir el archivo de destino")
                        output.bufferedWriter(Charsets.UTF_8).use { it.write(DnsEventLog.exportText()) }
                    }
                    DnsEventLog.record("INFO", "Registros exportados")
                } catch (error: IOException) {
                    DnsEventLog.record("ERROR", "No se pudieron exportar los registros: ${error.message}")
                } catch (error: SecurityException) {
                    DnsEventLog.record("ERROR", "Sin permiso para guardar el archivo: ${error.message}")
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DnsEventLog.record("INFO", "VortexDNS iniciado")
        setContent {
            VortexScreen(
                onConnect = ::requestAndStartVpn,
                onDisconnect = {
                    stopService(Intent(this, DnsVpnService::class.java).apply {
                        action = DnsVpnService.ACTION_STOP
                    })
                },
                onExportLogs = { exportLogsLauncher.launch("VortexDNS-logs.txt") }
            )
        }
    }

    private fun requestAndStartVpn(provider: DnsProvider) {
        val intent = VpnService.prepare(this)
        if (intent != null) {
            pendingProvider = provider
            vpnPermissionLauncher.launch(intent)
        } else {
            startVpnService(provider)
        }
    }

    private fun startVpnService(provider: DnsProvider) {
        val serviceIntent = Intent(this, DnsVpnService::class.java).apply {
            action = DnsVpnService.ACTION_START
            putExtra(DnsVpnService.EXTRA_IPV4_PRIMARY, provider.ipv4Primary)
            putExtra(DnsVpnService.EXTRA_IPV4_SECONDARY, provider.ipv4Secondary)
            putExtra(DnsVpnService.EXTRA_PROVIDER_NAME, provider.name)
        }
        startForegroundService(serviceIntent)
    }
}

@Composable
private fun VortexScreen(
    onConnect: (DnsProvider) -> Unit,
    onDisconnect: () -> Unit,
    onExportLogs: () -> Unit
) {
    var selected by remember { mutableStateOf(DnsCatalog.providers.first()) }
    var query by remember { mutableStateOf("") }
    var onlyUnfiltered by remember { mutableStateOf(true) }
    val connected by DnsEventLog.vpnRunning.collectAsState()
    val events by DnsEventLog.events.collectAsState()

    val filtered = remember(query, onlyUnfiltered) {
        val normalizedQuery = query.trim().lowercase()
        DnsCatalog.providers.filter { provider ->
            val matchesQuery = normalizedQuery.isEmpty() ||
                provider.name.lowercase().contains(normalizedQuery) ||
                provider.category.lowercase().contains(normalizedQuery) ||
                provider.ipv4Primary.contains(normalizedQuery) ||
                provider.dotHostname.lowercase().contains(normalizedQuery)
            val matchesFiltering = !onlyUnfiltered ||
                (!provider.blocksAds && !provider.blocksMalware && !provider.blocksAdult)
            matchesQuery && matchesFiltering
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F14))
            .padding(16.dp)
    ) {
        Text("VortexDNS", color = Color(0xFFF1F5F9), fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(
            "DNS UDP · ${DnsCatalog.providers.size} proveedores",
            color = Color(0xFF94A3B8),
            fontSize = 12.sp
        )
        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    if (connected) onDisconnect() else onConnect(selected)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (connected) Color(0xFF16A34A) else Color(0xFF0EA5E9)
                ),
                modifier = Modifier.weight(1f)
            ) {
                Text(if (connected) "Desconectar" else "Activar DNS")
            }
            OutlinedButton(onClick = onExportLogs) {
                Text("Exportar")
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = onlyUnfiltered,
                onClick = { onlyUnfiltered = !onlyUnfiltered },
                label = { Text("Sin filtros conocidos") }
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "${filtered.size} proveedores",
                color = Color(0xFF94A3B8),
                fontSize = 12.sp
            )
        }
        Text(
            "El comportamiento depende de las políticas declaradas por cada proveedor.",
            color = Color(0xFF64748B),
            fontSize = 11.sp
        )

        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Buscar DNS, IP o categoría…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(filtered, key = { it.id }) { provider ->
                val isSelected = provider.id == selected.id
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isSelected) Color(0xFF172536) else Color(0xFF121821),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { selected = provider }
                        .padding(14.dp)
                ) {
                    Text(provider.name, color = Color(0xFFF1F5F9), fontWeight = FontWeight.SemiBold)
                    Text(
                        "${provider.ipv4Primary} · ${provider.dotHostname.ifBlank { provider.category }}",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Consola de eventos", color = Color(0xFFF1F5F9), fontWeight = FontWeight.SemiBold)
            Text("${events.size} / 300", color = Color(0xFF64748B), fontSize = 11.sp)
        }
        LazyColumn(
            reverseLayout = true,
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .background(Color(0xFF121821), RoundedCornerShape(8.dp))
                .padding(8.dp)
        ) {
            items(events.asReversed()) { event ->
                Text(
                    "${event.timestamp.substringAfter('T')}  ${event.level}: ${event.message}",
                    color = if (event.level == "ERROR") Color(0xFFF87171) else Color(0xFFCBD5E1),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}
