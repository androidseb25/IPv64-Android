package de.rpicloud.ipv64net.main.views.network

import java.time.OffsetDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** Stündliche Proxy64-Zeitreihe (Port von Node64 `cdn64-chart.js series()`); reines Kotlin, ohne Android. */
internal object ProxyStats {
    private const val HOUR = 3_600_000L

    /** Eine `timeline`-Zeile von `/cdn64/stats`; fehlende Schlüssel sind 0. */
    data class Row(
        val hour: Long, val requests: Double = 0.0, val c4: Double = 0.0, val c5: Double = 0.0, val bytes: Double = 0.0,
        val bytesIn: Double = 0.0, val blocked: Double = 0.0, val decoy: Double = 0.0, val connBlocked: Double = 0.0
    )

    data class Point(
        val time: Long, val ok: Double, val c4: Double, val err: Double, val blocked: Double, val decoy: Double,
        val requests: Double, val bytes: Double, val up: Double
    )

    /** Zeilen ohne lesbare Stunde werden übersprungen. */
    fun parseRows(stats: JsonObject): List<Row> = (stats["timeline"] as? JsonArray).orEmpty().mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        val hour = (o["hour"] as? JsonPrimitive)?.takeIf { it.isString }
            ?.let { runCatching { OffsetDateTime.parse(it.content).toInstant().toEpochMilli() }.getOrNull() }
            ?: return@mapNotNull null
        fun n(k: String) = (o[k] as? JsonPrimitive)?.doubleOrNull ?: 0.0
        Row(hour, n("requests"), n("4xx"), n("5xx"), n("bytes"), n("bytes_in"), n("blocked"), n("decoy"), n("conn_blocked"))
    }

    /** Jede Stunde des Zeitraums bis zur aktuellen, älteste zuerst; Stunden ohne Zeile sind 0. */
    fun series(rows: List<Row>, hours: Int, nowMs: Long = System.currentTimeMillis()): List<Point> {
        val current = Math.floorDiv(nowMs, HOUR) * HOUR
        val byHour = rows.associateBy { it.hour }
        return (hours - 1 downTo 0).map { i ->
            val t = current - i * HOUR
            val r = byHour[t]
            val blocked = r?.blocked ?: 0.0
            val conn = r?.connBlocked ?: 0.0
            val decoy = r?.decoy ?: 0.0
            val c4 = r?.c4 ?: 0.0
            val err = r?.c5 ?: 0.0
            val req = r?.requests ?: 0.0
            // requests enthalten Abgewiesene und Honeypot-Anfragen, nicht abgewiesene Verbindungen; ältere Stunden nie unter 0
            Point(t, maxOf(0.0, req - (blocked - conn) - decoy - c4 - err), c4, err, blocked, decoy, req, r?.bytes ?: 0.0, r?.bytesIn ?: 0.0)
        }
    }
}
