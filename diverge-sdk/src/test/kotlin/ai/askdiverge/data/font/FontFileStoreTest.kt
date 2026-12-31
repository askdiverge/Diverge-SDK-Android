package ai.askdiverge.data.font

import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.io.TempDir

/** The client answers from an interceptor, so nothing leaves the process. */
@DisplayName("FontFileStore")
internal class FontFileStoreTest {

    @TempDir
    lateinit var cache: File

    private val directory: File get() = File(cache, "fonts")
    private val requests = CopyOnWriteArrayList<Request>()

    @Test
    fun `a font is downloaded once and read from its slot after that`() = runTest {
        val sut = makeSUT()

        val first = sut.fetch(assetUrl = ASSET_URL, sha256 = FIRST_HASH)
        val second = sut.fetch(assetUrl = ASSET_URL, sha256 = FIRST_HASH)

        assertEquals(File(directory, FIRST_HASH), first)
        assertEquals(first, second)
        assertContentEquals("font".toByteArray(), first.readBytes())
        assertEquals(listOf(ASSET_URL), requests.map { it.url.toString() })
    }

    @Test
    fun `the download carries no visitor token and no SDK header`() = runTest {
        makeSUT().fetch(assetUrl = ASSET_URL, sha256 = FIRST_HASH)

        val headers = requests.single().headers
        assertNull(headers["Authorization"])
        assertTrue(headers.names().none { it.startsWith("X-Diverge", ignoreCase = true) })
    }

    @Test
    fun `a changed font replaces the one before it`() = runTest {
        val sut = makeSUT()
        sut.fetch(assetUrl = ASSET_URL, sha256 = FIRST_HASH)

        sut.fetch(assetUrl = ASSET_URL, sha256 = SECOND_HASH)

        assertEquals(listOf(SECOND_HASH), directory.list()?.toList())
    }

    @Test
    fun `a failed download keeps the font already there and leaves nothing of its own`() = runTest {
        makeSUT().fetch(assetUrl = ASSET_URL, sha256 = FIRST_HASH)

        assertFailsWith<IOException> {
            makeSUT(status = 404).fetch(assetUrl = ASSET_URL, sha256 = SECOND_HASH)
        }

        assertEquals(listOf(FIRST_HASH), directory.list()?.toList())
    }

    @Test
    fun `a hash that is not a SHA-256 digest never becomes a file name`() = runTest {
        val sut = makeSUT()

        listOf("", "../../databases/host.db", FIRST_HASH.dropLast(1), "$FIRST_HASH/x").forEach { hash ->
            assertFailsWith<IllegalArgumentException> {
                sut.fetch(assetUrl = ASSET_URL, sha256 = hash)
            }
        }

        assertTrue(requests.isEmpty())
        assertEquals(emptyList(), cache.list()?.toList())
    }

    private fun makeSUT(status: Int = 200) = FontFileStore(
        directory = { directory },
        client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                requests += chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(status)
                    .message("")
                    .body("font".toResponseBody())
                    .build()
            }
            .build()
    )

    private companion object {
        const val ASSET_URL = "https://cdn.example.com/fonts/inter.ttc"
        val FIRST_HASH = "a1".repeat(32)
        val SECOND_HASH = "b2".repeat(32)
    }
}
