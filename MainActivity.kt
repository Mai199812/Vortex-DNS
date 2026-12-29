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
import com.vortexdns.app.shizuku.ShizukuDnsController
import com.vortexdns.app.vpn.DnsVpnService
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var pendingProvider: DnsProvider? = null

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            pendingProvider?.let { startVpnService(it) }
        }
        pendingProvider = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VortexScreen(
                onConnectHybrid = { provider ->
                    lifecycleScope.launch {
                        if (ShizukuDnsController.hasPermission() && provider.dotHostname.isNotBlank()) {
                            ShizukuDnsController.applyPrivateDns(provider.dotHostname)
                        }
                        requestAndStartVpn(provider)
                    }
                },
                onDisconnect = {
                    stopService(Intent(this, DnsVpnService::class.java).apply {
                        action = DnsVpnService.ACTION_STOP
                    })
                    lifecycleScope.launch {
                        if (ShizukuDnsController.hasPermission()) {
                            ShizukuDnsController.setAutomaticDns()
                        }
                    }
                },
                onRequestShizuku = {
                    ShizukuDnsController.requestPermission()
                }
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
            putExtra(DnsVpnService.EXTRA_IPV6_PRIMARY, provider.ipv6Primary)
            putExtra(DnsVpnService.EXTRA_IPV6_SECONDARY, provider.ipv6Secondary)
            putExtra(DnsVpnService.EXTRA_PROVIDER_NAME, provider.name)
        }
        startForegroundService(serviceIntent)
    }
}

@Composable
private fun VortexScreen(
    onConnectHybrid: (DnsProvider) -> Unit,
    onDisconnect: () -> Unit,
    onRequestShizuku: () -> Unit
) {
    var selected by remember { mutableStateOf(DnsCatalog.providers.first()) }
    var query by remember { mutableStateOf("") }
    var connected by remember { mutableStateOf(DnsVpnService.isRunning) }

    val filtered = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) DnsCatalog.providers
        else DnsCatalog.providers.filter {
            it.name.lowercase().contains(q) ||
                it.category.lowercase().contains(q) ||
                it.ipv4Primary.contains(q) ||
                it.dotHostname.lowercase().contains(q)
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
            "Moto G34 5G · arm64-v8a · ${DnsCatalog.providers.size} proveedores DNS",
            color = Color(0xFF94A3B8),
            fontSize = 12.sp
        )
        Spacer(Modifier.height(16.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    if (connected) {
                        onDisconnect()
                        connected = false
                    } else {
                        onConnectHybrid(selected)
                        connected = true
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (connected) Color(0xFF16A34A) else Color(0xFF0EA5E9)
                ),
                modifier = Modifier.weight(1f)
            ) {
                Text(if (connected) "Desconectar" else "Activar DNS + VPN")
            }

            OutlinedButton(onClick = onRequestShizuku) {
                Text("ShizukuNext", color = Color(0xFF38BDF8))
            }
        }

        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Buscar DNS, IP o categoría…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    }
}
