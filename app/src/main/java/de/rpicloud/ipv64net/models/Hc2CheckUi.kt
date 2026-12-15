package de.rpicloud.ipv64net.models

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import de.rpicloud.ipv64net.R
import de.sr.ipv64.model.Hc2CheckType
import androidx.annotation.StringRes
import de.rpicloud.ipv64net.helper.AppStrings

// Darstellung eines hc2-Check-Zustands (Badge, Zusammenfassung, Ereignisse)
enum class Hc2StateUi(
    @param:StringRes private val labelRes: Int,
    @param:ColorRes val color: Int,
    @param:DrawableRes val icon: Int
) {
    UP(R.string.app_state_up, R.color.ipv64_green, R.drawable.heart_check_24px),
    DOWN(R.string.app_state_down, R.color.ipv64_red, R.drawable.e911_emergency_24px),
    DEGRADED(R.string.app_state_degraded, R.color.ipv64_orange, R.drawable.warning_24px),
    FLAPPING(R.string.app_state_flapping, R.color.ipv64_orange, R.drawable.release_alert_24px),
    PAUSED(R.string.app_state_paused, R.color.ipv64_teal, R.drawable.pause_circle_24px),
    PENDING(R.string.app_state_pending, R.color.ipv64_gray, R.drawable.schedule_24px),
    UNKNOWN(R.string.app_state_unknown, R.color.ipv64_gray, R.drawable.indeterminate_question_box_24px);

    val label: String get() = AppStrings.get(labelRes)

    companion object {
        // Zustand aus der API (up, down, degraded, flapping, paused, pending); Unbekanntes → UNKNOWN
        fun from(state: String?): Hc2StateUi = when (state?.trim()?.lowercase()) {
            "up" -> UP
            "down" -> DOWN
            "degraded" -> DEGRADED
            "flapping" -> FLAPPING
            "paused" -> PAUSED
            "pending" -> PENDING
            else -> UNKNOWN
        }

        // Ein pausierter Check zeigt immer "Paused", auch wenn state noch den letzten Zustand enthält
        fun from(state: String?, paused: Boolean?): Hc2StateUi = if (paused == true) PAUSED else from(state)
    }
}

// Lesbarer Name des Check-Typs
val Hc2CheckType?.label: String
    get() = when (this) {
        Hc2CheckType.HTTP -> "HTTP(S)"
        Hc2CheckType.KEYWORD -> AppStrings.get(R.string.app_check_keyword)
        Hc2CheckType.JSON -> "JSON"
        Hc2CheckType.DNS -> "DNS"
        Hc2CheckType.ICMP -> "Ping (ICMP)"
        Hc2CheckType.TCP -> "TCP"
        Hc2CheckType.PORT -> "Port"
        Hc2CheckType.CERT -> AppStrings.get(R.string.app_check_cert)
        Hc2CheckType.PUSH -> "Push"
        Hc2CheckType.WHOIS -> "WHOIS"
        Hc2CheckType.DOCKER -> "Docker"
        Hc2CheckType.PROXMOX -> "Proxmox"
        null -> AppStrings.get(R.string.app_state_unknown)
    }

// Platzhalter für das Ziel-Feld bei anlegbaren Checks mit Ziel
val Hc2CheckType.targetHint: String
    get() = when (this) {
        Hc2CheckType.HTTP, Hc2CheckType.KEYWORD, Hc2CheckType.JSON -> "https://example.com/health"
        Hc2CheckType.DNS -> "example.com"
        Hc2CheckType.ICMP -> AppStrings.get(R.string.app_check_hint_icmp)
        Hc2CheckType.TCP -> "host:port"
        Hc2CheckType.PORT -> "host:port"
        Hc2CheckType.CERT -> AppStrings.get(R.string.app_check_hint_cert)
        Hc2CheckType.PUSH, Hc2CheckType.DOCKER, Hc2CheckType.PROXMOX -> ""
        Hc2CheckType.WHOIS -> "example.com"
    }

// Sekunden lesbar, z. B. 45 s, 5 min, 1 min 30 s, 2 h, 1 h 30 min, 1 d 2 h
fun formatSeconds(seconds: Int): String {
    if (seconds <= 0) return "0 s"
    val units = listOf(86_400 to "d", 3_600 to "h", 60 to "min", 1 to "s")
    var rest = seconds
    val parts = mutableListOf<String>()
    for ((size, unit) in units) {
        val value = rest / size
        if (value > 0) {
            parts += "$value $unit"
            rest -= value * size
        }
    }
    // Höchstens zwei Einheiten anzeigen
    return parts.take(2).joinToString(" ")
}

// Erinnerungsintervall: null → "–", 0 → "Off", sonst z. B. "15 min", "6 h", "1 d"
fun repeatMinutesLabel(minutes: Int?): String = when {
    minutes == null -> "–"
    minutes <= 0 -> AppStrings.get(R.string.app_off)
    else -> formatSeconds(minutes * 60)
}
