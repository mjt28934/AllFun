package app.allfun.data.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whether the queue may spend data on the current link.
 *
 * This is the rule behind "Download only on Wi-Fi". Downloads are expected to work on
 * any connection unless the user opts into Wi-Fi only, and then mobile data has to park
 * instead of downloading. Testing the matrix keeps the setting from silently turning
 * into a one-way switch that stops mobile downloads even when it is off.
 */
class WifiOnlyTest {

    @Test
    fun `any connection is used when Wi-Fi only is off`() {
        // The default. Mobile data is metered and must still download.
        assertTrue(mayDownload(wifiOnly = false, metered = true))
        assertTrue(mayDownload(wifiOnly = false, metered = false))
    }

    @Test
    fun `mobile data parks when Wi-Fi only is on`() {
        assertFalse(mayDownload(wifiOnly = true, metered = true))
    }

    @Test
    fun `an unmetered link downloads when Wi-Fi only is on`() {
        assertTrue(mayDownload(wifiOnly = true, metered = false))
    }
}
