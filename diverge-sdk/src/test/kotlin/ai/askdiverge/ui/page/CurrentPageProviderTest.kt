package ai.askdiverge.ui.page

import java.io.IOException
import kotlin.coroutines.suspendCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.jupiter.api.DisplayName

@OptIn(ExperimentalCoroutinesApi::class)
@DisplayName("resolveCurrentPage")
internal class CurrentPageProviderTest {

    @Test
    fun `the page the provider names wins over the one the chat was opened from`() = runTest {
        val page = resolveCurrentPage(
            provider = { Result.success("/checkout") },
            openedFrom = "/products"
        )

        assertEquals("/checkout", page)
    }

    @Test
    fun `without a provider the page the chat was opened from is used`() = runTest {
        assertEquals("/products", resolveCurrentPage(provider = null, openedFrom = "/products"))
        assertNull(resolveCurrentPage(provider = null, openedFrom = null))
    }

    @Test
    fun `a provider that names no page, fails or throws leaves the page the chat was opened from`() =
        runTest {
            val providers = listOf<CurrentPageProvider>(
                { Result.success(null) },
                { Result.failure(IOException("no page")) },
                { throw IllegalStateException("no screen") },
                { throw CancellationException("the host's own scope ended") }
            )

            providers.forEach { provider ->
                assertEquals(
                    "/products",
                    resolveCurrentPage(provider = provider, openedFrom = "/products")
                )
            }
        }

    @Test
    fun `a provider that never answers is given up on`() = runTest {
        val page = resolveCurrentPage(
            provider = { awaitCancellation() },
            openedFrom = "/products"
        )

        assertEquals("/products", page)
        assertEquals(CURRENT_PAGE_TIMEOUT_MS, currentTime)
    }

    @Test
    fun `a provider that never resumes and cannot be cancelled is given up on`() = runTest {
        val page = resolveCurrentPage(
            provider = { suspendCoroutine { } },
            openedFrom = "/products"
        )

        assertEquals("/products", page)
        assertEquals(CURRENT_PAGE_TIMEOUT_MS, currentTime)
    }

    @Test
    fun `a provider that fails after it was given up on is ignored`() = runTest {
        val page = resolveCurrentPage(
            provider = {
                withContext(NonCancellable) { delay(CURRENT_PAGE_TIMEOUT_MS * 2) }
                throw IllegalStateException("too late")
            },
            openedFrom = "/products"
        )
        advanceUntilIdle()

        assertEquals("/products", page)
    }

    @Test
    fun `a provider that is given up on is cancelled`() = runTest {
        var isCancelled = false

        resolveCurrentPage(
            provider = {
                try {
                    awaitCancellation()
                } finally {
                    isCancelled = true
                }
            },
            openedFrom = null
        )
        runCurrent()

        assertTrue(isCancelled)
    }

    @Test
    fun `cancelling the send does not wait for a provider that cannot be cancelled`() = runTest {
        val send = launch {
            resolveCurrentPage(provider = { suspendCoroutine { } }, openedFrom = "/products")
        }
        runCurrent()

        send.cancelAndJoin()

        assertEquals(0, currentTime)
    }

    @Test
    fun `cancelling the send while the provider runs stops the send`() = runTest {
        var continued = false
        val send = launch {
            resolveCurrentPage(provider = { awaitCancellation() }, openedFrom = "/products")
            continued = true
        }
        runCurrent()

        send.cancel()
        send.join()

        assertFalse(continued)
    }
}
