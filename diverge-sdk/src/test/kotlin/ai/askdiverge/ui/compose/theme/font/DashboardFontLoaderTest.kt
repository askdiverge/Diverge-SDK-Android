package ai.askdiverge.ui.compose.theme.font

import androidx.compose.ui.text.font.FontFamily
import ai.askdiverge.domain.font.FontFiles
import ai.askdiverge.domain.model.config.theme.font.ThemeAndroidFont
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.io.TempDir

@OptIn(ExperimentalCoroutinesApi::class)
@DisplayName("DashboardFontLoader")
internal class DashboardFontLoaderTest {

    @TempDir
    lateinit var directory: File

    private val files = mockk<FontFiles>()
    private val font = ThemeAndroidFont(assetUrl = "https://cdn.example.com/inter.ttc", sha256 = "hash")

    @Test
    fun `the family of the stored file is returned and the file is kept`() = runTest {
        val file = storedFile()
        val sut = makeSUT(read = { if (it == file) FontFamily.Serif else null })

        assertEquals(FontFamily.Serif, sut.load(font))
        assertTrue(file.exists())
    }

    @Test
    fun `a sound font this device cannot use is kept, so it is not downloaded again`() = runTest {
        val file = storedFile()

        assertNull(makeSUT(read = { null }).load(font))
        assertTrue(file.exists())
    }

    @Test
    fun `a damaged file is dropped, so it is downloaded again`() = runTest {
        listOf<(File) -> FontFamily?>(
            { throw IOException("cut short") },
            { throw RuntimeException("Font asset not found") }
        ).forEach { read ->
            val file = storedFile()

            assertNull(makeSUT(read = read).load(font))
            assertFalse(file.exists())
        }
    }

    @Test
    fun `a font that cannot be downloaded gives none`() = runTest {
        coEvery { files.fetch(any(), any()) } throws IOException("offline")

        assertNull(makeSUT(read = { FontFamily.Serif }).load(font))
    }

    @Test
    fun `two chats loading a font take turns`() = runTest {
        val downloaded = CompletableDeferred<File>()
        coEvery { files.fetch(any(), any()) } coAnswers { downloaded.await() }
        val first = async { makeSUT(read = { FontFamily.Serif }).load(font) }
        val second = async { makeSUT(read = { FontFamily.Serif }).load(font) }
        runCurrent()
        coVerify(exactly = 1) { files.fetch(any(), any()) }

        downloaded.complete(File(directory, "hash"))

        assertEquals(FontFamily.Serif, first.await())
        assertEquals(FontFamily.Serif, second.await())
        coVerify(exactly = 2) { files.fetch(any(), any()) }
    }

    @Test
    fun `a chat closed while its font loads lets the next one load`() = runTest {
        coEvery { files.fetch(any(), any()) } coAnswers { awaitCancellation() }
        val closed = launch { makeSUT(read = { FontFamily.Serif }).load(font) }
        runCurrent()
        closed.cancelAndJoin()
        storedFile()

        assertEquals(FontFamily.Serif, makeSUT(read = { FontFamily.Serif }).load(font))
    }

    @Test
    fun `a font without a hash is not requested`() = runTest {
        assertNull(makeSUT(read = { FontFamily.Serif }).load(font.copy(sha256 = null)))

        coVerify(exactly = 0) { files.fetch(any(), any()) }
    }

    private fun storedFile(): File = File(directory, "hash").also {
        it.writeText("font")
        coEvery { files.fetch(assetUrl = font.assetUrl, sha256 = "hash") } returns it
    }

    private fun TestScope.makeSUT(read: (File) -> FontFamily?) = DashboardFontLoader(
        files = files,
        read = read,
        ioDispatcher = UnconfinedTestDispatcher(testScheduler)
    )
}
