package app.allfun.data.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whether a transfer may start.
 *
 * `INTERNET` alone was not enough for the download queue: a hotel Wi-Fi advertises it
 * while still showing a sign-in page, so requests are answered by that page and a
 * download fails instead of waiting for the network to become usable.
 */
class ReachabilityTest {

    @Test
    fun `a validated network can transfer`() {
        assertTrue(canReachInternet(hasInternet = true, isValidated = true))
    }

    @Test
    fun `a captive portal is not usable yet`() {
        // This is the airport and hotel case: the network is up and claims internet, but
        // Android's probe has not succeeded, so nothing can actually be downloaded.
        assertFalse(canReachInternet(hasInternet = true, isValidated = false))
    }

    @Test
    fun `a network with no internet claim cannot transfer`() {
        assertFalse(canReachInternet(hasInternet = false, isValidated = true))
        assertFalse(canReachInternet(hasInternet = false, isValidated = false))
    }
}
