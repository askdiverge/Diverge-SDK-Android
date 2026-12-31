package ai.askdiverge.ui.compose.theme.font

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.io.TempDir

@DisplayName("readFontFileFaces")
internal class FontFileFacesTest {

    @TempDir
    lateinit var directory: File

    @Test
    fun `a single font gives its own weight and style`() {
        assertEquals(
            listOf(FontFileFace(index = 0, weights = listOf(700), isItalic = true, isVariable = false)),
            read(face(weight = 700, isItalic = true))
        )
    }

    @Test
    fun `a collection gives every face with its place in the file`() {
        assertEquals(
            listOf(
                FontFileFace(index = 0, weights = listOf(100), isItalic = false, isVariable = false),
                FontFileFace(index = 1, weights = listOf(400), isItalic = false, isVariable = false),
                FontFileFace(index = 2, weights = listOf(400), isItalic = true, isVariable = false)
            ),
            read(
                collection(
                    { start -> face(weight = 100, start = start) },
                    { start -> face(weight = 400, start = start) },
                    { start -> face(weight = 400, isItalic = true, start = start) }
                )
            )
        )
    }

    @Test
    fun `a variable font gives the chat's weights that its axis covers`() {
        assertEquals(
            listOf(
                FontFileFace(
                    index = 0,
                    weights = listOf(400, 500, 600),
                    isItalic = false,
                    isVariable = true
                )
            ),
            read(face(weight = 400, weightAxis = 100..650))
        )
    }

    @Test
    fun `a file that is no font, or is cut short, is refused`() {
        assertFailsWith<IOException> { read("<html>Not found</html>".toByteArray()) }
        assertFailsWith<IOException> { read(face(weight = 400).copyOf(40)) }
        assertFailsWith<IOException> { read(ByteArray(0)) }
    }

    // The stubbed Android of these tests reports API level 0, which takes the path of Android 7.
    @Test
    fun `on Android 7 a sound collection gives no family and a damaged file is refused`() {
        val sound = collection(
            { start -> face(weight = 400, start = start) },
            { start -> face(weight = 700, start = start) }
        )

        assertNull(readFontFamily(fileOf(sound)))
        assertFailsWith<IOException> { readFontFamily(fileOf(sound.copyOf(60))) }
    }

    private fun read(bytes: ByteArray): List<FontFileFace> = readFontFileFaces(fileOf(bytes))

    private fun fileOf(bytes: ByteArray): File =
        File(directory, "font").apply { writeBytes(bytes) }

    /** The header and the tables the reader looks at, as they lie at [start] in the file. */
    private fun face(
        weight: Int,
        isItalic: Boolean = false,
        weightAxis: IntRange? = null,
        start: Int = 0
    ): ByteArray {
        val tableCount = if (weightAxis == null) 1 else 2
        val styleTable = start + 12 + 16 * tableCount
        return bytes {
            writeInt(0x00010000)
            writeShort(tableCount)
            write(ByteArray(6))
            tableRecord("OS/2", offset = styleTable, length = STYLE_TABLE_LENGTH)
            if (weightAxis != null) {
                tableRecord("fvar", offset = styleTable + STYLE_TABLE_LENGTH, length = 36)
            }
            write(ByteArray(4))
            writeShort(weight)
            write(ByteArray(56))
            writeShort(if (isItalic) 1 else 0)
            if (weightAxis != null) {
                writeInt(0x00010000)
                writeShort(16) // Where the axes start.
                writeShort(2)
                writeShort(1) // One axis,
                writeShort(20) // of this size.
                write(ByteArray(4))
                writeBytes("wght")
                writeInt(weightAxis.first shl 16)
                writeInt(weight shl 16)
                writeInt(weightAxis.last shl 16)
                write(ByteArray(4))
            }
        }
    }

    private fun collection(vararg faces: (start: Int) -> ByteArray): ByteArray {
        val headerLength = 12 + 4 * faces.size
        val offsets = mutableListOf<Int>()
        val body = bytes {
            faces.forEach { face ->
                offsets += headerLength + size()
                write(face(offsets.last()))
            }
        }
        return bytes {
            writeBytes("ttcf")
            writeInt(0x00010000)
            writeInt(faces.size)
            offsets.forEach(::writeInt)
            write(body)
        }
    }

    private fun DataOutputStream.tableRecord(
        name: String,
        offset: Int,
        length: Int
    ) {
        writeBytes(name)
        writeInt(0)
        writeInt(offset)
        writeInt(length)
    }

    private fun bytes(write: DataOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().also { DataOutputStream(it).write() }.toByteArray()

    private companion object {
        const val STYLE_TABLE_LENGTH = 64
    }
}
