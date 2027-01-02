package ai.askdiverge.ui.compose.extension

import androidx.compose.ui.platform.UriHandler
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test

internal class UriHandlerExtensionsTest {

    private val uriHandler = mockk<UriHandler>(relaxUnitFun = true)

    @Test
    fun `a link opens in the platform handler`() {
        uriHandler.openUriIfPossible("https://example.com/product")

        verify(exactly = 1) { uriHandler.openUri("https://example.com/product") }
    }

    @Test
    fun `a link no app can open does nothing`() {
        every { uriHandler.openUri(any()) } throws IllegalArgumentException("Can't open https://example.com/product")

        uriHandler.openUriIfPossible("https://example.com/product")
    }
}
