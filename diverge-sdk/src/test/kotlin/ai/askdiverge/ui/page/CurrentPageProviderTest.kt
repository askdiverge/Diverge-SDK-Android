package ai.askdiverge.ui.page

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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
