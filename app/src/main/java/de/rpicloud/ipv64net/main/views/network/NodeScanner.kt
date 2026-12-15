package de.rpicloud.ipv64net.main.views.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address

/** Eine im lokalen Netz gefundene Node (hat /health ohne Key beantwortet). */
data class FoundNode(
    /** Basis-URL der API, z. B. "http://192.168.1.10:8080/api" (das speichert NodeLocalSheet). */
    val apiUrl: String,
    /** Web-Oberfläche der Node, z. B. "http://192.168.1.10:8080". */
    val webUrl: String,
    val host: String,
    val version: String?
)

/**
 * Hosts des Netzes von [address] (IPv4 als vorzeichenlose 32 Bit in einem Long) aufsteigend, ohne Netz- und
 * Broadcast-Adresse und ohne das Gerät selbst. /31 und /32 haben keine Hosts → leer.
 */
internal fun nodeScanHosts(address: Long, prefix: Int): List<String> {
    // shortcut: Netze breiter als /24 werden nur im /24 des Geräts gescannt (254 Anfragen, ~8 s); für Nodes in anderen /24 gestuft scannen.
    val bits = prefix.coerceIn(0, 32).coerceAtLeast(24)
    val mask = (0xFFFF_FFFFL shl (32 - bits)) and 0xFFFF_FFFFL
    val network = address and mask
    val broadcast = network or (mask.inv() and 0xFFFF_FFFFL)
    if (broadcast - network < 2) return emptyList()
    return (network + 1 until broadcast).filter { it != address }.map { h ->
        listOf(24, 16, 8, 0).joinToString(".") { ((h shr it) and 0xFF).toString() }
    }
}

/** Sucht Node64-Instanzen im lokalen IPv4-Netz des Geräts. */
object NodeScanner {
    /** Pro Anfrage; überschreibt die 5 s Connect-/15 s Read-Timeouts des lokalen Clients. */
    private const val PROBE_TIMEOUT_MS = 1_500L

    /** 254 Hosts / 48 ≈ 6 Wellen × 1,5 s ≈ 8 s im ungünstigsten Fall. */
    private const val MAX_IN_FLIGHT = 48

    /** Findet Nodes, sortiert nach Adresse. Leer ohne privates WLAN/Ethernet-IPv4-Netz. Abbrechen über die Coroutine. */
    suspend fun scan(ctx: Context): List<FoundNode> = withContext(Dispatchers.IO) {
        val (address, prefix) = localIPv4(ctx) ?: return@withContext emptyList()
        val permits = Semaphore(MAX_IN_FLIGHT)
        coroutineScope {
            nodeScanHosts(address, prefix).map { host -> async { permits.withPermit { probe(host) } } }.awaitAll().filterNotNull()
        }
    }

    private suspend fun probe(host: String): FoundNode? {
        val apiUrl = normalizeLocalNodeUrl("http://$host:8080/api") ?: return null
        val health = try {
            // null-Key: kein Authorization-Header, /health ist öffentlich
            localNodeClient(apiUrl, null, PROBE_TIMEOUT_MS).node.health()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        // Ein leeres JSON-Objekt eines anderen Servers auf :8080 ist keine Node
        if (health.status == null && health.version == null) return null
        return FoundNode(apiUrl, "http://$host:8080", host, health.version?.takeIf { it.isNotBlank() })
    }

    /** (IPv4 als vorzeichenlose 32 Bit, Präfixlänge) des aktiven WLAN-/Ethernet-Netzes; VPN, Mobilfunk und öffentliche Adressen werden übersprungen. */
    private fun localIPv4(ctx: Context): Pair<Long, Int>? {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return null
        fun lan(n: android.net.Network) = cm.getNetworkCapabilities(n)?.let { c ->
            !c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
        } == true
        // Bei aktivem VPN ist activeNetwork das VPN: dann das WLAN/Ethernet darunter suchen (wie iOS en0 nimmt)
        @Suppress("DEPRECATION")
        val net = cm.activeNetwork?.takeIf(::lan) ?: cm.allNetworks.firstOrNull(::lan) ?: return null
        val link = cm.getLinkProperties(net)?.linkAddresses ?: return null
        // isSiteLocalAddress: nur 10/8, 172.16/12, 192.168/16 (kein Loopback, kein Link-Local)
        val v4 = link.firstOrNull { (it.address as? Inet4Address)?.isSiteLocalAddress == true } ?: return null
        val address = v4.address.address.fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xFF) }
        return address to v4.prefixLength
    }
}
