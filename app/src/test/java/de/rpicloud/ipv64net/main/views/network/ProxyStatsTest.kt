package de.rpicloud.ipv64net.main.views.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ProxyStatsTest {
    private val hourMs = 3_600_000L
    private val now = 1_000_000 * hourMs + 1234

    @Test
    fun fillsGapsAndComputesAnswered() {
        val row = ProxyStats.Row(999_998 * hourMs, requests = 100.0, c4 = 5.0, c5 = 2.0, bytes = 10.0, bytesIn = 3.0, blocked = 20.0, decoy = 7.0, connBlocked = 4.0)
        val pts = ProxyStats.series(listOf(row), 4, now)
        assertEquals(4, pts.size)
        assertEquals(1_000_000 * hourMs, pts.last().time)
        assertEquals(0.0, pts[0].ok, 0.0)
        // ok = 100 - (20 - 4) - 7 - 5 - 2
        assertEquals(70.0, pts[1].ok, 0.0)
        assertEquals(3.0, pts[1].up, 0.0)
        assertEquals(0.0, pts[3].requests, 0.0)
    }

    @Test
    fun answeredNeverNegative() {
        val old = ProxyStats.Row(999_999 * hourMs, requests = 1.0, c4 = 5.0)
        assertEquals(0.0, ProxyStats.series(listOf(old), 2, now)[0].ok, 0.0)
    }

    @Test
    fun parsesTimelineAndSkipsBadRows() {
        val json = Json.parseToJsonElement(
            """{"timeline":[{"hour":"1970-01-01T01:00:00Z","requests":5,"4xx":1,"bytes_in":2.5},{"hour":"x"},{"requests":1}]}"""
        ).jsonObject
        val rows = ProxyStats.parseRows(json)
        assertEquals(listOf(ProxyStats.Row(hourMs, requests = 5.0, c4 = 1.0, bytesIn = 2.5)), rows)
        assertEquals(emptyList<ProxyStats.Row>(), ProxyStats.parseRows(Json.parseToJsonElement("{}").jsonObject))
    }
}
