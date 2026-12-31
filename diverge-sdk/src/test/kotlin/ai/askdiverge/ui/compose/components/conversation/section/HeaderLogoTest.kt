package ai.askdiverge.ui.compose.components.conversation.section

import android.content.Context
import androidx.compose.ui.Alignment
import coil3.request.CachePolicy
import coil3.size.Dimension
import coil3.size.Size
import ai.askdiverge.domain.model.config.theme.header.HeaderAlignment
import io.mockk.mockk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.DisplayName

@DisplayName("HeaderLogo")
internal class HeaderLogoTest {

    @Test
    fun `the logo is decoded at the height it is drawn at, whatever its width`() = runTest {
        val request = headerLogoRequest(
            context = mockk<Context>(relaxed = true),
            url = "https://cdn.example/logo.png",
            heightPx = 120
        )

        assertEquals("https://cdn.example/logo.png", request.data)
        assertEquals(Size(Dimension.Undefined, Dimension(120)), request.sizeResolver.size())
    }

    @Test
    fun `the logo may be cached on disk, as the assistant's avatar is`() {
        val request = headerLogoRequest(
            context = mockk<Context>(relaxed = true),
            url = "https://cdn.example/logo.png",
            heightPx = 120
        )

        assertEquals(CachePolicy.ENABLED, request.diskCachePolicy)
    }

    @Test
    fun `the logo follows the configured alignment, and an unknown one places it at the start`() {
        assertEquals(Alignment.CenterStart, HeaderAlignment.LEFT.toLogoAlignment())
        assertEquals(Alignment.Center, HeaderAlignment.CENTER.toLogoAlignment())
        assertEquals(Alignment.CenterEnd, HeaderAlignment.RIGHT.toLogoAlignment())
        assertEquals(Alignment.CenterStart, HeaderAlignment.UNKNOWN.toLogoAlignment())
    }
}
