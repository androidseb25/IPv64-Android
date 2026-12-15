package de.rpicloud.ipv64net.main.views.network

import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import android.content.Context
import android.os.SystemClock
import de.rpicloud.ipv64net.helper.FeatureAvailability
import de.rpicloud.ipv64net.main.views.common.RequestState
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.CacheRegistry
import de.rpicloud.ipv64net.helper.ClearableCache
import de.rpicloud.ipv64net.helper.TimedCache
import de.rpicloud.ipv64net.models.isIpv4
import de.rpicloud.ipv64net.models.isIpv6
import de.sr.ipv64.model.AccessListEntry
import de.sr.ipv64.model.CdnAccessListMode
import de.sr.ipv64.model.CdnBackendScheme
import de.sr.ipv64.model.CdnCertificate
import de.sr.ipv64.model.CdnDomain
import de.sr.ipv64.model.CdnDomainDetail
import de.sr.ipv64.model.CdnFrontend
import de.sr.ipv64.model.CdnMapping
import de.sr.ipv64.model.CdnPendingTask
import de.sr.ipv64.model.CdnPortmapperState
import de.sr.ipv64.model.CdnProxyState
import de.sr.ipv64.model.CdnRecordMode
import de.sr.ipv64.model.CdnTraffic
import de.sr.ipv64.model.CdnTransport
import de.sr.ipv64.model.Record
import de.sr.ipv64.model.RecordState
import java.util.Locale

// =============================================================================================
// Caches
// =============================================================================================

// Liste der CDN-Domains (30 s); Änderungen schreiben das zurückgelieferte Objekt zurück
val CdnCache = TimedCache<List<CdnDomain>>(30_000)

// Objekt in der gecachten Liste ersetzen bzw. anhängen; ohne gecachte Liste nichts tun
fun TimedCache<List<CdnDomain>>.upsertCdn(item: CdnDomain) {
    val current = peek() ?: return
    put(if (current.any { it.id == item.id }) current.map { if (it.id == item.id) item else it } else current + item)
}

fun TimedCache<List<CdnDomain>>.removeCdn(token: String) {
    val current = peek() ?: return
    put(current.filterNot { it.id == token })
}

/**
 * Vollständige CDN-Details (inkl. Mappings) pro Token. Dient als gemeinsame Quelle für Detail- und Einstellungs-Screen:
 * Der Zustand ist beobachtbar, der Detail-Screen aktualisiert sich daher nach dem Speichern der Einstellungen selbst.
 * Wird beim Wechsel des API-Keys geleert (CacheRegistry).
 */
object CdnDetailStore : ClearableCache {
    private val items = mutableStateMapOf<String, CdnDomainDetail>()
    private val times = HashMap<String, Long>()

    init {
        CacheRegistry.register(this)
    }

    fun get(token: String): CdnDomainDetail? = items[token]

    fun put(detail: CdnDomainDetail) {
        val token = detail.id ?: return
        items[token] = detail
        synchronized(times) { times[token] = SystemClock.elapsedRealtime() }
    }

    fun remove(token: String) {
        items.remove(token)
        synchronized(times) { times.remove(token) }
    }

    // true, wenn der Eintrag vor weniger als [maxAgeMs] gespeichert wurde (dann kein erneutes Laden nötig)
    fun isFresh(token: String, maxAgeMs: Long): Boolean {
        if (items[token] == null) return false
        val time = synchronized(times) { times[token] } ?: return false
        return SystemClock.elapsedRealtime() - time <= maxAgeMs
    }

    override fun clear() {
        items.clear()
        synchronized(times) { times.clear() }
    }
}

// =============================================================================================
// Umwandlung Liste <-> Details
// =============================================================================================

fun CdnDomainDetail.toCdnDomain(): CdnDomain = CdnDomain(
    id = id, domain = domain, domainId = domainId, active = active, pending = pending,
    dnsRecordsEnabled = dnsRecordsEnabled, server = server, proxy = proxy, portmapper = portmapper,
    trafficMb = trafficMb, createdAt = createdAt
)

// Antworten der 202-Aktionen enthalten keine Mappings: die bekannten Mappings bleiben erhalten
fun CdnDomain.toDetail(mappings: List<CdnMapping>): CdnDomainDetail = CdnDomainDetail(
    id = id, domain = domain, domainId = domainId, active = active, pending = pending,
    dnsRecordsEnabled = dnsRecordsEnabled, server = server, proxy = proxy, portmapper = portmapper,
    trafficMb = trafficMb, createdAt = createdAt, mappings = mappings
)

// Es gibt noch Arbeit des CDN-Bots (Aufgaben offen oder etwas wird gerade abgeschaltet) -> Polling nötig
fun CdnDomain.isBusy(): Boolean =
    pending.isNotEmpty() || proxy?.state == CdnProxyState.DISABLING || portmapper?.state == CdnPortmapperState.DISABLING

fun CdnDomainDetail.isBusy(): Boolean = toCdnDomain().isBusy()

@Composable
fun CdnDomain.displayName(): String = domain?.takeIf { it.isNotBlank() } ?: stringResource(R.string.net_cdn_domain_fallback, id.orEmpty().takeLast(4))

// =============================================================================================
// Beschriftungen und Farben
// =============================================================================================

@Composable
fun CdnPendingTask.label(): String = stringResource(when (this) {
    CdnPendingTask.SERVER_ASSIGNMENT -> R.string.net_cdn_task_server
    CdnPendingTask.DNS -> R.string.net_cdn_task_dns
    CdnPendingTask.CONFIG_DEPLOY -> R.string.net_cdn_task_config
    CdnPendingTask.CERTIFICATE -> R.string.net_cdn_task_cert
    CdnPendingTask.SERVER_MOVE -> R.string.net_cdn_task_move
    CdnPendingTask.DELETION -> R.string.net_cdn_task_delete
})

@Composable
fun CdnProxyState?.proxyLabel(): String = stringResource(when (this) {
    CdnProxyState.ON -> R.string.net_cdn_proxy_state_on
    CdnProxyState.OFF -> R.string.net_cdn_proxy_state_off
    CdnProxyState.DISABLING -> R.string.net_cdn_proxy_state_disabling
    null -> R.string.net_cdn_proxy_state_unknown
})

@Composable
fun CdnProxyState?.proxyColor(): Color = colorResource(
    when (this) {
        CdnProxyState.ON -> R.color.ipv64_green
        CdnProxyState.DISABLING -> R.color.ipv64_orange
        else -> R.color.ipv64_gray
    }
)

@Composable
fun CdnPortmapperState?.portmapperLabel(): String = stringResource(when (this) {
    CdnPortmapperState.ON -> R.string.net_on
    CdnPortmapperState.OFF -> R.string.net_off
    CdnPortmapperState.DISABLING -> R.string.net_cdn_pm_disabling
    CdnPortmapperState.SUSPENDED_TRAFFIC_LIMIT -> R.string.net_cdn_pm_suspended
    null -> R.string.net_unknown
})

@Composable
fun CdnPortmapperState?.portmapperColor(): Color = colorResource(
    when (this) {
        CdnPortmapperState.ON -> R.color.ipv64_green
        CdnPortmapperState.DISABLING -> R.color.ipv64_orange
        CdnPortmapperState.SUSPENDED_TRAFFIC_LIMIT -> R.color.ipv64_red
        else -> R.color.ipv64_gray
    }
)

@StringRes
fun CdnFrontend?.frontendRes(): Int = when (this) {
    CdnFrontend.HTTP -> R.string.net_cdn_frontend_http
    CdnFrontend.HTTPS_REDIRECT -> R.string.net_cdn_frontend_redirect
    CdnFrontend.HTTP_AND_HTTPS -> R.string.net_cdn_frontend_both
    null -> R.string.net_unknown
}

@Composable
fun CdnFrontend?.frontendLabel(): String = stringResource(frontendRes())

fun CdnBackendScheme?.schemeLabel(): String = when (this) {
    CdnBackendScheme.HTTP -> "HTTP"
    CdnBackendScheme.HTTPS -> "HTTPS"
    null -> "–"
}

@Composable
fun CdnCertificate?.certificateLabel(): String = when (this) {
    CdnCertificate.DEFAULT -> stringResource(R.string.net_cdn_cert_default)
    CdnCertificate.LETSENCRYPT -> "Let's Encrypt"
    CdnCertificate.ISSUING -> stringResource(R.string.net_cdn_cert_issuing)
    null -> stringResource(R.string.net_unknown)
}

@StringRes
fun CdnAccessListMode?.accessModeRes(): Int = when (this) {
    CdnAccessListMode.ALLOWLIST -> R.string.net_cdn_acl_allow
    CdnAccessListMode.DENYLIST -> R.string.net_cdn_acl_deny
    null -> R.string.net_unknown
}

@Composable
fun CdnAccessListMode?.accessModeLabel(): String = stringResource(accessModeRes())

fun CdnTransport?.transportLabel(): String = when (this) {
    CdnTransport.TCP -> "TCP"
    CdnTransport.UDP -> "UDP"
    null -> "TCP"
}

@Composable
fun CdnRecordMode.modeTitle(): String = stringResource(when (this) {
    CdnRecordMode.FULL -> R.string.net_cdn_rec_full
    CdnRecordMode.OTHER_FAMILY_ONLY -> R.string.net_cdn_rec_other
})

@Composable
fun CdnRecordMode.modeDescription(): String = stringResource(when (this) {
    CdnRecordMode.FULL -> R.string.net_cdn_rec_full_desc
    CdnRecordMode.OTHER_FAMILY_ONLY -> R.string.net_cdn_rec_other_desc
})

// Zustand eines Records im CDN-Kontext
@Composable
fun Record.cdnStateLabel(): String = stringResource(when (state) {
    RecordState.ACTIVE -> R.string.net_cdn_state_direct
    RecordState.INACTIVE -> R.string.net_inactive
    RecordState.CDN_PROXIED -> R.string.net_cdn_state_via
    RecordState.CDN_PARTIAL -> R.string.net_cdn_state_partial
    RecordState.CDN_RECORD -> R.string.net_cdn_state_managed
    RecordState.FAILOVER_RECORD -> R.string.net_cdn_state_failover
    RecordState.FAILOVER_REPLACED -> R.string.net_cdn_state_failover_replaced
    null -> R.string.net_unknown
})

@Composable
fun Record.cdnStateColor(): Color = colorResource(
    when (state) {
        RecordState.CDN_PROXIED, RecordState.CDN_PARTIAL -> R.color.ipv64_blue
        RecordState.ACTIVE -> R.color.ipv64_green
        RecordState.FAILOVER_RECORD, RecordState.FAILOVER_REPLACED -> R.color.ipv64_orange
        else -> R.color.ipv64_gray
    }
)

// CDN lässt sich einschalten, wenn der Record direkt ausgeliefert wird
fun Record.canEnableCdn(): Boolean = state == RecordState.ACTIVE

// CDN lässt sich ausschalten, wenn der Record (teilweise) über das CDN läuft
fun Record.canDisableCdn(): Boolean = state == RecordState.CDN_PROXIED || state == RecordState.CDN_PARTIAL

// Ziel eines Port-Mappings muss ein Record sein, der über das CDN läuft
fun Record.canBeMappingTarget(): Boolean = canDisableCdn()

// Referenz für die API: die numerische ID (das Record-Token ist ein Geheimnis und wird nicht verwendet)
fun Record.cdnRef(): String? = id?.toString()

// Zeilenbeschriftung eines Records
fun Record.cdnTitle(): String {
    val name = fqdn?.takeIf { it.isNotBlank() }
        ?: listOf(prefix.orEmpty(), domain.orEmpty()).filter { it.isNotBlank() }.joinToString(".")
    return "$name (${type?.value ?: "?"})"
}

// =============================================================================================
// Anzeige: Traffic
// =============================================================================================

fun Double.formatMegabytes(): String =
    if (this >= 1024 * 1024) String.format(Locale.getDefault(), "%.1f TB", this / (1024 * 1024))
    else if (this >= 1024) String.format(Locale.getDefault(), "%.2f GB", this / 1024)
    else String.format(Locale.getDefault(), "%.1f MB", this)

@Composable
fun CdnTraffic?.trafficText(): String {
    if (this == null) return "–"
    return stringResource(R.string.net_traffic_in_out, (incoming ?: 0.0).formatMegabytes(), (outgoing ?: 0.0).formatMegabytes())
}

// =============================================================================================
// Eingaben prüfen
// =============================================================================================

// Port 1..65535 oder null
fun parsePort(text: String, range: IntRange = 1..65535): Int? =
    text.trim().toIntOrNull()?.takeIf { it in range }

// Fehlertext (String-Ressource) für die Zugriffsliste (IP oder CIDR); null = gültig
@StringRes
fun addressError(input: String): Int? {
    val value = input.trim()
    if (value.isEmpty()) return R.string.net_addr_empty
    val parts = value.split('/')
    if (parts.size > 2) return R.string.net_addr_format
    val ip = parts[0]
    val v4 = isIpv4(ip)
    val v6 = !v4 && isIpv6(ip)
    if (!v4 && !v6) return R.string.net_addr_invalid
    if (parts.size == 2) {
        // Nur Ziffern: toIntOrNull würde auch Vorzeichen ("-0", "+8") akzeptieren
        val prefix = parts[1].takeIf { p -> p.isNotEmpty() && p.all { it in '0'..'9' } }?.toIntOrNull()
            ?: return R.string.net_addr_prefix_nan
        val max = if (v4) 32 else 128
        if (prefix !in 0..max) return if (v4) R.string.net_addr_prefix_v4 else R.string.net_addr_prefix_v6
    }
    return null
}

// Anzeige des Access-List-Eintrags
fun AccessListEntry.label(): String = address.orEmpty()

/** Hinweis, wenn der Plan keine weitere CDN-Domain erlaubt (CdnView und Proxy64-Tab). */
fun RequestState.cdnLimitMessage(ctx: Context, availability: FeatureAvailability) {
    val limit = availability as? FeatureAvailability.LimitReached
    message(
        ctx.getString(R.string.net_plan_limit_title),
        if (limit != null) ctx.getString(R.string.net_plan_limit_msg, limit.limit)
        else ctx.getString(R.string.net_plan_limit_none)
    )
}

// =============================================================================================
// CDN64 (Node): Modus, Status je Node
// =============================================================================================

/** Titel und Beschreibung eines CDN64-Modus. */
@Composable
fun cdnModeLabel(mode: Int): Pair<String, String> = when (mode) {
    1 -> stringResource(R.string.net_cdn_mode1_title) to stringResource(R.string.net_cdn_mode1_desc)
    2 -> stringResource(R.string.net_cdn_mode2_title) to stringResource(R.string.net_cdn_mode2_desc)
    3 -> stringResource(R.string.net_cdn_mode3_name) to stringResource(R.string.net_cdn_mode3_desc)
    else -> stringResource(R.string.net_cdn_mode_n, mode) to ""
}

@Composable
fun cdnModeFlow(mode: Int): String? = when (mode) {
    1 -> stringResource(R.string.net_cdn_flow1)
    2 -> stringResource(R.string.net_cdn_flow2)
    3 -> stringResource(R.string.net_cdn_flow3)
    else -> null
}

/** Chip-/Listentext, z. B. "Mode 1". */
@Composable
fun cdnModeShort(mode: Int?): String = mode?.let { stringResource(R.string.net_cdn_mode_n, it) } ?: stringResource(R.string.net_cdn_mode_unknown)

/** CDN64-Status einer Node (null = nicht lesbar, [error] erklärt warum). */
class NodeOnline(val id: String, val name: String, val status: de.sr.ipv64.node64.model.CDNOnlineStatus?, val error: String?)

/** `proxy.online()` je verbundener Proxy-Node (parallel); ein Fehler betrifft nur diese Node. */
suspend fun loadNodeOnline(ctx: Context): List<NodeOnline> = coroutineScope {
    ConnectedNodes.proxyIds.map { id ->
        async {
            val name = LocalNodeStore.name(ctx, id) ?: id
            val node = nodeOf(ctx, id) ?: return@async NodeOnline(id, name, null, ctx.getString(R.string.net_node_no_access))
            try {
                NodeOnline(id, name, node.proxy.online(), null)
            } catch (e: de.sr.ipv64.IPv64Exception) {
                NodeOnline(id, name, null, localNodeError(e).let { "${it.first}: ${it.second}" })
            }
        }
    }.let { it.map { d -> d.await() } }
}

/** Schaltet CDN64 für einen Host ein; liefert den Fehlertext des ersten fehlgeschlagenen Namens oder null. */
suspend fun de.sr.ipv64.node64.Node64.enableCdn64(hostId: Long, mode: Int, healthcheck: Boolean): String? =
    proxy.hosts.enableOnline(hostId, de.sr.ipv64.node64.model.EnableHostOnlineRequest(mode = mode, healthcheck = healthcheck))
        .results.firstOrNull { it.result == de.sr.ipv64.node64.model.OnlineResultState.ERROR }
        ?.let { listOfNotNull(it.name, it.error ?: it.code).joinToString(": ") }
