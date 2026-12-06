package app.allfun.data.net

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The connection class decides which release a film starts with, so the boundaries are
 * pinned here rather than only in the platform call that feeds them.
 */
class ConnectionClassTest {

    @Test
    fun `a metered link is slow even when it is fast`() {
        // Tethering on 5G is quick but costs per byte, so the smaller release still wins.
        assertEquals(ConnectionClass.SLOW, connectionClassFor(metered = true, linkKbps = 80_000))
    }

    @Test
    fun `an unmeasurable unmetered link is moderate, not slow`() {
        // 0 means Android could not report a rate (some Wi-Fi drivers and VPNs). Treating
        // that as slow would cap quality on a perfectly good connection.
        assertEquals(ConnectionClass.MODERATE, connectionClassFor(metered = false, linkKbps = 0))
        assertEquals(ConnectionClass.MODERATE, connectionClassFor(metered = false, linkKbps = -1))
    }

    @Test
    fun `a thin unmetered link is slow`() {
        assertEquals(ConnectionClass.SLOW, connectionClassFor(metered = false, linkKbps = 1_000))
        assertEquals(ConnectionClass.SLOW, connectionClassFor(metered = false, linkKbps = 1_499))
    }

    @Test
    fun `a normal link is moderate and a wide one is fast`() {
        assertEquals(ConnectionClass.MODERATE, connectionClassFor(metered = false, linkKbps = 1_500))
        assertEquals(ConnectionClass.MODERATE, connectionClassFor(metered = false, linkKbps = 9_999))
        assertEquals(ConnectionClass.FAST, connectionClassFor(metered = false, linkKbps = 10_000))
        assertEquals(ConnectionClass.FAST, connectionClassFor(metered = false, linkKbps = 100_000))
    }
}
