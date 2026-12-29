package com.vortexdns.app.shizuku

import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Controlador privilegiado compatible con Shizuku y ShizukuNext.
 * Aplica DNS Privado (DoT) global en Android 14/15 y ajustes de conectividad
 * sin requerir acceso root.
 */
object ShizukuDnsController {

    const val REQUEST_CODE = 1042

    fun isBinderAvailable(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean =
        isBinderAvailable() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED

    fun requestPermission() {
        if (isBinderAvailable() && !hasPermission()) {
            Shizuku.requestPermission(REQUEST_CODE)
        }
    }

    suspend fun runShell(command: String): Result<String> = withContext(Dispatchers.IO) {
        if (!hasPermission()) {
            return@withContext Result.failure(IllegalStateException("Permiso de ShizukuNext no concedido"))
        }
        runCatching {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }

            val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            val stdout = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            val stderr = BufferedReader(InputStreamReader(process.errorStream)).use { it.readText() }
            val exitCode = process.waitFor()
            if (exitCode != 0 && stderr.isNotBlank()) {
                throw IllegalStateException(stderr.trim())
            }
            stdout.trim()
        }
    }

    suspend fun applyPrivateDns(hostname: String): Result<String> {
        val clean = hostname.trim()
        require(clean.isNotEmpty() && !clean.contains(" ")) { "Hostname DoT inválido" }
        val cmd = """
            settings put global private_dns_mode hostname
            settings put global private_dns_specifier $clean
            settings get global private_dns_specifier
        """.trimIndent()
        return runShell(cmd)
    }

    suspend fun setAutomaticDns(): Result<String> =
        runShell("settings put global private_dns_mode opportunistic && settings get global private_dns_mode")

    suspend fun disablePrivateDns(): Result<String> =
        runShell("settings put global private_dns_mode off && settings get global private_dns_mode")

    suspend fun whitelistBatteryForMotoG34(packageName: String): Result<String> =
        runShell("dumpsys deviceidle whitelist +$packageName")

    suspend fun readCurrentPrivateDns(): Result<String> =
        runShell("settings get global private_dns_mode && settings get global private_dns_specifier")
}
