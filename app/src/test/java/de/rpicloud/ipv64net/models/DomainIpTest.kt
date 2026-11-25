package de.rpicloud.ipv64net.models

import de.sr.ipv64.model.DomainDetail
import de.sr.ipv64.model.Record
import de.sr.ipv64.model.RecordType
import de.sr.ipv64.model.RecordState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainIpTest {
    @Test
    fun noAddressRecordsMeansNoIp() {
        assertFalse(DomainDetail().hasIp())
        assertFalse(DomainDetail(records = listOf(Record(type = RecordType.TXT))).hasIp())
    }

    @Test
    fun aOrAaaaRecordMeansIp() {
        assertTrue(DomainDetail(records = listOf(Record(type = RecordType.A))).hasIp())
        assertTrue(DomainDetail(records = listOf(Record(type = RecordType.AAAA))).hasIp())
    }

    private fun rec(type: RecordType, content: String, state: RecordState? = null) =
        Record(type = type, content = content, state = state)

    @Test
    fun cdnFailoverAndInactiveRecordsAreNotOwn() {
        val d = DomainDetail(
            records = listOf(
                rec(RecordType.A, "1.1.1.1", RecordState.CDN_RECORD),
                rec(RecordType.AAAA, "::2", RecordState.FAILOVER_RECORD),
                rec(RecordType.A, "3.3.3.3", RecordState.INACTIVE)
            )
        )
        assertFalse(d.hasIp())
        assertFalse(d.mismatchV4("9.9.9.9"))
        assertFalse(d.mismatchV6("::9"))
    }

    @Test
    fun mismatchUsesOwnRecordsOnly() {
        val d = DomainDetail(
            records = listOf(
                rec(RecordType.A, "1.1.1.1", RecordState.CDN_RECORD),
                rec(RecordType.A, "2.2.2.2")
            )
        )
        assertTrue(d.hasIp())
        assertTrue(d.mismatchV4("9.9.9.9"))
        assertFalse(d.mismatchV4("2.2.2.2"))
    }
}
