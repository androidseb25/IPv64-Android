package de.rpicloud.ipv64net.main.views.network

import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import de.rpicloud.ipv64net.R
import de.rpicloud.ipv64net.helper.TimedCache
import de.rpicloud.ipv64net.models.isIpv4
import de.rpicloud.ipv64net.models.isIpv6
import de.sr.ipv64.model.Dns64Blocklist
import de.sr.ipv64.model.Dns64Client
import de.sr.ipv64.model.Dns64RuleAction
import de.sr.ipv64.model.Dns64Server
import de.sr.ipv64.model.Dns64Source
import de.sr.ipv64.model.Dns64SourceKind
import de.sr.ipv64.model.Dns64State

// =============================================================================================
// Cache der Client-Liste (30 s); Änderungen schreiben das zurückgelieferte Objekt zurück
// =============================================================================================

val Dns64Cache = TimedCache<List<Dns64Client>>(30_000)

// Client in der gecachten Liste ersetzen bzw. anhängen; ohne gecachte Liste nichts tun
fun dns64CacheUpsert(client: Dns64Client) {
    val current = Dns64Cache.peek() ?: return
    Dns64Cache.put(
        if (current.any { it.id == client.id }) current.map { if (it.id == client.id) client else it }
        else current + client
    )
}

fun dns64CacheRemove(id: String) {
    val current = Dns64Cache.peek() ?: return
    Dns64Cache.put(current.filterNot { it.id == id })
}

// Maximale Anzahl Quell-Adressen je Art
const val DNS64_MAX_SOURCES_PER_KIND = 5

// =============================================================================================
// Zustand und Beschriftungen
// =============================================================================================

@Composable
fun Dns64Client.displayName(): String =
    name?.takeIf { it.isNotBlank() } ?: clientId?.takeIf { it.isNotBlank() } ?: stringResource(R.string.net_dns64_client)

// Der Client oder eine seiner Regeln wird noch vom Hintergrunddienst umgesetzt
fun Dns64Client.isApplying(): Boolean =
    state == Dns64State.APPLYING || rules.any { it.state == Dns64State.APPLYING }

@Composable
fun Dns64State?.dns64Label(): String = stringResource(when (this) {
    Dns64State.READY -> R.string.net_dns64_state_ready
    Dns64State.APPLYING -> R.string.net_dns64_state_applying
    null -> R.string.net_unknown
})

@Composable
fun Dns64State?.dns64Color(): Color = colorResource(
    when (this) {
        Dns64State.READY -> R.color.ipv64_green
        Dns64State.APPLYING -> R.color.ipv64_orange
        null -> R.color.ipv64_gray
    }
)

@Composable
fun Dns64RuleAction?.dns64ActionColor(): Color = colorResource(
    when (this) {
        Dns64RuleAction.ALLOW -> R.color.ipv64_green
        Dns64RuleAction.BLOCK -> R.color.ipv64_red
        null -> R.color.ipv64_gray
    }
)

@Composable
fun Dns64RuleAction?.dns64ActionLabel(): String = stringResource(when (this) {
    Dns64RuleAction.ALLOW -> R.string.net_allow
    Dns64RuleAction.BLOCK -> R.string.net_block
    null -> R.string.net_unknown
})

@StringRes
fun Dns64Blocklist.dns64TitleRes(): Int = when (this) {
    Dns64Blocklist.ADS -> R.string.net_dns64_bl_ads
    Dns64Blocklist.ADULT -> R.string.net_dns64_bl_adult
    Dns64Blocklist.THREATS -> R.string.net_dns64_bl_threats
}

@Composable
fun Dns64Blocklist.dns64Title(): String = stringResource(dns64TitleRes())

@Composable
fun Dns64Blocklist.dns64Description(): String = stringResource(when (this) {
    Dns64Blocklist.ADS -> R.string.net_dns64_bl_ads_desc
    Dns64Blocklist.ADULT -> R.string.net_dns64_bl_adult_desc
    Dns64Blocklist.THREATS -> R.string.net_dns64_bl_threats_desc
})

// adult und threats gibt es nicht im Free-Paket; der Server antwortet dort mit 403
fun Dns64Blocklist.isPaidOnly(): Boolean = this == Dns64Blocklist.ADULT || this == Dns64Blocklist.THREATS

// Name eines Servers für die Anzeige (Standort, sonst Hostname)
@Composable
fun Dns64Server.displayName(index: Int): String =
    location?.takeIf { it.isNotBlank() } ?: hostname?.takeIf { it.isNotBlank() } ?: stringResource(R.string.net_dns64_server_n, index + 1)

// Quellen einer Art (ohne Art: Einträge mit fqdn zählen als Record)
fun List<Dns64Source>.ofKind(kind: Dns64SourceKind): List<Dns64Source> =
    filter { (it.kind ?: if (it.fqdn != null) Dns64SourceKind.RECORD else Dns64SourceKind.IP) == kind }

// Anzeigetext einer Quelle: Record = FQDN (mit aktueller Adresse), IP = Adresse
@Composable
fun Dns64Source.displayText(): String = when {
    !fqdn.isNullOrBlank() -> fqdn!!
    !address.isNullOrBlank() -> address!!
    else -> stringResource(R.string.net_dns64_unknown_source)
}

// Antworten auf Änderungen (PATCH, POST) enthalten Regeln/Quellen nicht (nur die Detailansicht): sie bleiben dann
// erhalten, ebenso nicht gelieferte Details (Stamps, Name, Client-ID). [detail] = vollständige Detailantwort (GET).
fun mergeDns64(old: Dns64Client?, new: Dns64Client, detail: Boolean = false): Dns64Client {
    if (old == null || detail) return new
    val servers = if (new.servers.isEmpty()) old.servers else new.servers.map { server ->
        if (server.stamps != null) server
        else server.copy(stamps = old.servers.firstOrNull { it.hostname == server.hostname }?.stamps)
    }
    return new.copy(
        name = new.name ?: old.name,
        clientId = new.clientId ?: old.clientId,
        servers = servers,
        createdAt = new.createdAt ?: old.createdAt,
        rules = if (new.rules.isEmpty()) old.rules else new.rules,
        sources = if (new.sources.isEmpty()) old.sources else new.sources
    )
}

// =============================================================================================
// Eingaben prüfen
// =============================================================================================

// Domain für eine Regel bereinigen (Schema, Pfad, Punkt am Ende entfernen); null = ungültig
fun normalizeDns64Domain(input: String): String? {
    var d = input.trim().lowercase()
    d = d.removePrefix("https://").removePrefix("http://")
    d = d.substringBefore('/').substringBefore('?').trimEnd('.')
    if (d.isEmpty() || !d.contains('.')) return null
    if (d.startsWith('.') || d.contains("..")) return null
    if (!d.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' || it == '*' }) return null
    return d
}

// Nur Adress-Literale zulassen (keine Namen, damit nie eine DNS-Auflösung stattfindet)
fun isIpLiteral(input: String): Boolean = input.trim().let { isIpv4(it) || isIpv6(it) }

// =============================================================================================
// Android Private DNS
// =============================================================================================

// Öffnet die Private-DNS-Einstellungen bzw. als Rückfall die Netzwerk-Einstellungen; false = nichts ließ sich öffnen
fun openPrivateDnsSettings(ctx: Context): Boolean {
    val intents = listOf(
        Intent("android.settings.PRIVATE_DNS_SETTINGS"),
        Intent(Settings.ACTION_WIRELESS_SETTINGS)
    )
    for (intent in intents) {
        try {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        } catch (e: ActivityNotFoundException) {
            // nächste Möglichkeit versuchen
        } catch (e: SecurityException) {
            // nächste Möglichkeit versuchen
        }
    }
    return false
}
