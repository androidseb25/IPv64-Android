package de.rpicloud.ipv64net.main.views.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeScanHostsTest {
    private fun ip(a: Int, b: Int, c: Int, d: Int) = (a.toLong() shl 24) or (b.toLong() shl 16) or (c.toLong() shl 8) or d.toLong()

    @Test
    fun slash24_excludesNetworkBroadcastAndSelf() {
        val hosts = nodeScanHosts(ip(192, 168, 1, 20), 24)
        assertEquals(253, hosts.size)
        assertEquals("192.168.1.1", hosts.first())
        assertEquals("192.168.1.254", hosts.last())
        assertFalse("192.168.1.20" in hosts)
        assertFalse("192.168.1.0" in hosts || "192.168.1.255" in hosts)
    }

    @Test
    fun slash16_clampsToDevicesSlash24() {
        val hosts = nodeScanHosts(ip(10, 0, 5, 7), 16)
        assertEquals(253, hosts.size)
        assertTrue(hosts.all { it.startsWith("10.0.5.") })
    }

    @Test
    fun smallerNetwork_isRespected() {
        // /28: .16-.31, Hosts .17-.30 ohne sich selbst (.20)
        val hosts = nodeScanHosts(ip(192, 168, 1, 20), 28)
        assertEquals(13, hosts.size)
        assertEquals("192.168.1.17", hosts.first())
        assertEquals("192.168.1.30", hosts.last())
    }

    @Test
    fun slash31AndSlash32_haveNoHosts() {
        assertTrue(nodeScanHosts(ip(192, 168, 1, 20), 31).isEmpty())
        assertTrue(nodeScanHosts(ip(192, 168, 1, 20), 32).isEmpty())
    }
}
