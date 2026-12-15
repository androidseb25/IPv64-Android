package de.rpicloud.ipv64net.main.views.network

import de.sr.ipv64.node64.model.DNS64LogRow
import de.sr.ipv64.node64.model.DNS64UpstreamStats
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpstreamMatchTest {
    private val quad9 = DNS64UpstreamStats(name = "Quad9", url = "tls://dns.quad9.net", ips = listOf("9.9.9.9", "2620:fe::fe"))

    @Test fun matchesNameUrlAndIps() {
        for (u in listOf("Quad9", "tls://dns.quad9.net", "dns.quad9.net", "9.9.9.9", "9.9.9.9:853", "2620:fe::fe", "[2620:fe::fe]:853")) {
            assertTrue(u, DNS64LogRow(upstream = u).isFrom(quad9))
        }
    }

    @Test fun rejectsOtherOrBlank() {
        for (u in listOf(null, "", "1.1.1.1", "1.1.1.1:53", "quad9.net")) assertFalse(DNS64LogRow(upstream = u).isFrom(quad9))
        // Teilstring der URL zählt nicht
        assertFalse(DNS64LogRow(upstream = "Quad9").isFrom(DNS64UpstreamStats(name = "Quad9 ECS", url = "https://dns11.quad9.net/dns-query")))
        assertFalse(DNS64LogRow(upstream = "1.1.1.1").isFrom(DNS64UpstreamStats(name = "X", url = "https://1.1.1.10/dns-query")))
    }
}
