package app.allfun.data.source

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * Opening a title asks for its detail page from two screens at once. An extension
 * rejects a second `getMangaUpdate` for the same manga while the first is in flight, so
 * the two asks have to become one - otherwise one screen is told there are no chapters.
 */
class SingleFlightTest {

    @Test
    fun `concurrent callers share one fetch`() = runBlocking {
        val flight = SingleFlight()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val calls = AtomicInteger(0)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()

        try {
            val first = async {
                flight.run(scope, "same") {
                    calls.incrementAndGet()
                    started.complete(Unit)
                    release.await()
                    "answer"
                }
            }
            // Wait until the fetch is actually running, so the next call is made while it
            // is still in flight rather than after it has finished.
            started.await()
            val second = async {
                flight.run(scope, "same") { calls.incrementAndGet(); "other" }
            }
            delay(50)
            assertTrue("the second caller waits for the first fetch", !second.isCompleted)
            release.complete(Unit)

            assertEquals("answer", first.await())
            assertEquals("answer", second.await())
            assertEquals("the provider is asked once", 1, calls.get())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `a cancelled waiter does not let a third caller start a second fetch`() = runBlocking {
        val flight = SingleFlight()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val calls = AtomicInteger(0)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        try {
            val first = async {
                flight.run(scope, "same") {
                    calls.incrementAndGet()
                    started.complete(Unit)
                    release.await()
                    "answer"
                }
            }
            started.await()
            first.cancel()

            // The shared job is still running, so a new caller must join it rather than
            // starting a second request against the same title.
            val third = async {
                flight.run(scope, "same") { calls.incrementAndGet(); "other" }
            }
            delay(50)
            assertTrue("the new caller joins the running fetch", !third.isCompleted)
            release.complete(Unit)
            assertEquals("answer", third.await())
            assertEquals(1, calls.get())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `different keys are fetched separately`() = runBlocking {
        val flight = SingleFlight()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val calls = AtomicInteger(0)
        try {
            val a = async { flight.run(scope, "one") { calls.incrementAndGet(); "a" } }
            val b = async { flight.run(scope, "two") { calls.incrementAndGet(); "b" } }
            assertEquals("a", a.await())
            assertEquals("b", b.await())
            assertEquals(2, calls.get())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `a later call fetches again`() = runBlocking {
        val flight = SingleFlight()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val calls = AtomicInteger(0)
        try {
            repeat(2) {
                flight.run(scope, "same") { calls.incrementAndGet() }
            }
            assertEquals("the entry is removed when the fetch finishes", 2, calls.get())
            assertEquals(0, flight.inFlight())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `a failure reaches every caller and does not poison the next call`() = runBlocking {
        val flight = SingleFlight()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        try {
            val first = async {
                runCatching {
                    flight.run(scope, "same") {
                        started.complete(Unit)
                        release.await()
                        error("provider refused")
                    }
                }
            }
            started.await()
            val second = async {
                runCatching { flight.run(scope, "same") { "ignored" } }
            }
            delay(50)
            assertTrue("the second caller joins the failing fetch", !second.isCompleted)
            release.complete(Unit)
            assertTrue(first.await().isFailure)
            assertTrue("both callers see the same failure", second.await().isFailure)
            assertEquals(
                "a failed fetch must not stay in the map",
                "recovered",
                flight.run(scope, "same") { "recovered" }
            )
        } finally {
            scope.cancel()
        }
    }
}
