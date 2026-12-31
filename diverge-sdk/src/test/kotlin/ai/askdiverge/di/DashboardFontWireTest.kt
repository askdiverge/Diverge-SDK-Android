package ai.askdiverge.di

import ai.askdiverge.ChatbotCallbacks
import ai.askdiverge.ChatbotFeature
import ai.askdiverge.DivergeEnvironment
import ai.askdiverge.domain.model.config.theme.font.ThemeAndroidFont
import io.mockk.coEvery
import io.mockk.mockk
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/**
 * The font download as the chat's own dependency graph makes it. The graph builds the client itself,
 * so the request is read where it arrives: a socket on this machine. Nothing leaves it.
 */
internal class DashboardFontWireTest {

    @TempDir
    lateinit var directory: File

    @Test
    fun `the font is downloaded without the visitor's token or an SDK header`() = runTest {
        val sut = makeSUT()
        sut.startSessionUseCase().getOrThrow()

        val request = ServerSocket(0, 1, InetAddress.getByName(LOCAL_HOST)).use { server ->
            server.soTimeout = 10_000
            val received = async(Dispatchers.IO) { server.answerNotFound() }
            sut.createDashboardFontLoader { directory }.load(
                ThemeAndroidFont(
                    assetUrl = "http://$LOCAL_HOST:${server.localPort}/inter.ttc",
                    sha256 = "a1".repeat(32)
                )
            )
            received.await()
        }

        assertEquals("GET /inter.ttc HTTP/1.1", request.first())
        val headers = request.drop(1).map { it.substringBefore(':').lowercase() }
        assertTrue(headers.none { it == "authorization" || it.startsWith("x-diverge") }, "$headers")
    }

    /** Takes one request, answers it with a 404 and returns its first line and headers. */
    private fun ServerSocket.answerNotFound(): List<String> = accept().use { socket ->
        val request = socket.getInputStream().bufferedReader()
            .lineSequence()
            .takeWhile { it.isNotEmpty() }
            .toList()
        socket.getOutputStream().write(
            "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()
        )
        request
    }

    private fun makeSUT() = ChatbotDependencies(
        chatbotCallbacks = mockk<ChatbotCallbacks>(relaxed = true) {
            coEvery { fetchToken() } returns Result.success("token-1")
        },
        environment = DivergeEnvironment.DEVELOPMENT,
        features = ChatbotFeature.entries.toSet()
    )

    private companion object {
        const val LOCAL_HOST = "127.0.0.1"
    }
}
