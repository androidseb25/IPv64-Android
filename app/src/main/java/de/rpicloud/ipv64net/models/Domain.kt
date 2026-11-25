package de.rpicloud.ipv64net.models

import android.net.InetAddresses
import de.rpicloud.ipv64net.helper.v64domains
import de.sr.ipv64.model.Domain
import de.sr.ipv64.model.DomainDetail
import de.sr.ipv64.model.DomainKind
import de.sr.ipv64.model.DynDnsOutcome
import de.sr.ipv64.model.IgnoreFamily
import de.sr.ipv64.model.Record
import de.sr.ipv64.model.RecordState
import de.sr.ipv64.model.RecordType
import java.net.Inet6Address
import androidx.annotation.StringRes
import de.rpicloud.ipv64net.helper.AppStrings
import de.rpicloud.ipv64net.R

const val NO_IPV4 = "0.0.0.0"
const val NO_IPV6 = "::"

val Domain.IsWildcard: String
    get() = if (wildcard == true) AppStrings.get(R.string.app_yes) else AppStrings.get(R.string.app_no)

val DomainDetail.IsWildcard: String
    get() = if (wildcard == true) AppStrings.get(R.string.app_yes) else AppStrings.get(R.string.app_no)

// IPs der A- und AAAA-Records der Domain
val DomainDetail.ipv4: String
    get() = records.firstOrNull { it.type == RecordType.A }?.content ?: NO_IPV4

val DomainDetail.ipv6: String
    get() = records.firstOrNull { it.type == RecordType.AAAA }?.content ?: NO_IPV6

// Eigene (DynDNS-)Records: CDN-, Failover- und inaktive Records zählen nicht (state null = aktiv)
fun DomainDetail.ownRecords(type: RecordType): List<Record> = records.filter {
    it.type == type && it.state !in setOf(RecordState.CDN_RECORD, RecordState.FAILOVER_RECORD, RecordState.INACTIVE)
}

/** Hat die Domain überhaupt eine eigene IP (A- oder AAAA-Record)? */
fun DomainDetail.hasIp(): Boolean = ownRecords(RecordType.A).isNotEmpty() || ownRecords(RecordType.AAAA).isNotEmpty()

// Die Vergleichs-IPs sind die aktuellen IPs des Geräts, nicht die der Domain.
// Abweichung zählt nur, wenn die Domain schon einen eigenen Record dieses Typs hat und die Familie nicht ignoriert wird
fun DomainDetail.mismatchV4(myIpv4: String): Boolean {
    val own = ownRecords(RecordType.A)
    return myIpv4 != NO_IPV4 && ignore != IgnoreFamily.IPV4 && own.isNotEmpty() && own.none { it.content == myIpv4 }
}

// Mit festem IPv6-Präfix passt die Geräteadresse nie 1:1 zum Record
fun DomainDetail.mismatchV6(myIpv6: String): Boolean {
    val own = ownRecords(RecordType.AAAA)
    return myIpv6 != NO_IPV6 && ignore != IgnoreFamily.IPV6 && ipv6Prefix.isNullOrBlank() &&
            own.isNotEmpty() && own.none { it.content == myIpv6 }
}

val Domain.baseDomain: String
    get() {
        val parts = name?.split(".")
        parts?.size?.let {
            if (it >= 2) {
                val domain = parts.takeLast(2).joinToString(".")
                return if (domain in String().v64domains()) domain else "Own Domain"
            }
        }
        return "Own Domain"
    }


// Platzhalter-IPs (unbekannte eigene IP) liefern null
fun knownIp(ip: String?): String? =
    ip?.takeIf { it.isNotBlank() && it != NO_IPV4 && it != NO_IPV6 && it != "::1" }

// ---------------------------------------------------------------------------------------------
// Domain-Art (Filter-Chips der Domainliste)
// ---------------------------------------------------------------------------------------------

enum class DomainKindFilter(@StringRes private val labelRes: Int) {
    ALL(R.string.app_kind_all), DYNDNS(R.string.app_tab_domains), OWN(R.string.app_kind_own);

    val label: String get() = AppStrings.get(labelRes)
}

// Art der Domain; fehlt sie in der Antwort, wird sie aus der Zone abgeleitet (IPv64-Zone = DynDNS)
val Domain.effectiveKind: DomainKind
    get() = kind ?: if (baseDomain == "Own Domain") DomainKind.OWN else DomainKind.DYNDNS

fun Domain.matches(filter: DomainKindFilter): Boolean = when (filter) {
    DomainKindFilter.ALL -> true
    DomainKindFilter.DYNDNS -> effectiveKind == DomainKind.DYNDNS
    DomainKindFilter.OWN -> effectiveKind == DomainKind.OWN
}

val DomainKind?.label: String
    get() = when (this) {
        DomainKind.DYNDNS -> AppStrings.get(R.string.app_tab_domains)
        DomainKind.OWN -> AppStrings.get(R.string.app_kind_own_domain)
        null -> "–"
    }

val IgnoreFamily?.label: String
    get() = when (this) {
        IgnoreFamily.IPV4 -> AppStrings.get(R.string.app_ignore_v4)
        IgnoreFamily.IPV6 -> AppStrings.get(R.string.app_ignore_v6)
        IgnoreFamily.NONE, null -> AppStrings.get(R.string.app_none_cap)
    }

// Update-URL für Router/Skripte (enthält das geheime Update-Token: nur sensibel kopieren, nie loggen)
fun domainUpdateUrl(updateToken: String): String = "https://ipv64.net/nic/update?key=$updateToken"

// ---------------------------------------------------------------------------------------------
// Records
// ---------------------------------------------------------------------------------------------

// Von CDN oder DNS-Failover verwaltete Records sind gesperrt (nicht bearbeitbar/löschbar)
val Record.isLocked: Boolean
    get() = when (state) {
        RecordState.CDN_RECORD, RecordState.CDN_PROXIED, RecordState.CDN_PARTIAL,
        RecordState.FAILOVER_RECORD, RecordState.FAILOVER_REPLACED -> true

        else -> false
    }

val RecordState.label: String
    get() = when (this) {
        RecordState.ACTIVE -> AppStrings.get(R.string.app_active)
        RecordState.INACTIVE -> AppStrings.get(R.string.app_rs_inactive)
        RecordState.CDN_RECORD -> AppStrings.get(R.string.app_feature_cdn)
        RecordState.CDN_PROXIED -> AppStrings.get(R.string.app_rs_cdn_proxied)
        RecordState.CDN_PARTIAL -> AppStrings.get(R.string.app_rs_cdn_partial)
        RecordState.FAILOVER_RECORD -> AppStrings.get(R.string.app_acc_group_failover)
        RecordState.FAILOVER_REPLACED -> AppStrings.get(R.string.app_rs_replaced)
    }

// Hinweistext für gesperrte Records
val Record.lockReason: String?
    get() = when (state) {
        RecordState.CDN_RECORD, RecordState.CDN_PROXIED, RecordState.CDN_PARTIAL ->
            AppStrings.get(R.string.app_lock_cdn)

        RecordState.FAILOVER_RECORD, RecordState.FAILOVER_REPLACED ->
            AppStrings.get(R.string.app_lock_failover)

        else -> null
    }

// Präfix für die Anzeige; leer bzw. "@" = die Domain selbst
val Record.prefixLabel: String
    get() = prefix?.takeIf { it.isNotBlank() && it != "@" } ?: "@"

// ---------------------------------------------------------------------------------------------
// DynDNS-Ergebnis
// ---------------------------------------------------------------------------------------------

val DynDnsOutcome?.label: String
    get() = when (this) {
        DynDnsOutcome.CREATED -> AppStrings.get(R.string.app_dd_created)
        DynDnsOutcome.UPDATED -> AppStrings.get(R.string.app_dd_updated)
        DynDnsOutcome.UNCHANGED -> AppStrings.get(R.string.app_dd_unchanged)
        DynDnsOutcome.IGNORED -> AppStrings.get(R.string.app_dd_ignored)
        DynDnsOutcome.INVALID_IP -> AppStrings.get(R.string.app_dd_invalid_ip)
        DynDnsOutcome.CNAME_CONFLICT -> AppStrings.get(R.string.app_dd_cname)
        DynDnsOutcome.CDN_MANAGED -> AppStrings.get(R.string.app_dd_cdn)
        null -> AppStrings.get(R.string.app_dd_unknown)
    }

val DynDnsOutcome?.isFailure: Boolean
    get() = this == DynDnsOutcome.INVALID_IP || this == DynDnsOutcome.CNAME_CONFLICT || this == DynDnsOutcome.CDN_MANAGED

// ---------------------------------------------------------------------------------------------
// IP-Prüfung (einzige Quelle für IPv4/IPv6; der Server prüft endgültig)
// ---------------------------------------------------------------------------------------------

// Vier Dezimal-Oktette 0-255, ohne führende Nullen und Vorzeichen; kein trim (Aufrufer bereinigen die Eingabe)
private val IPV4_REGEX = Regex("""^((25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.){3}(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)$""")

fun isIpv4(s: String): Boolean = IPV4_REGEX.matches(s)

// isNumericAddress löst nie per DNS auf (kein getByName auf Benutzereingaben); benötigt Android
fun isIpv6(s: String): Boolean =
    s.contains(':') && s.length <= 45 && '%' !in s && InetAddresses.isNumericAddress(s) &&
        try {
            // IPv4-mapped (::ffff:1.2.3.4) wird als Inet4Address geparst und damit abgelehnt
            InetAddresses.parseNumericAddress(s) is Inet6Address
        } catch (e: IllegalArgumentException) {
            false
        }
