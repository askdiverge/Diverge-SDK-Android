package ai.askdiverge.ui.compose.theme.font

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * One face of a font file.
 *
 * @property index its place in a collection; 0 in a file with a single face.
 * @property weights the weights it can draw: its own, or those of [VARIABLE_WEIGHTS] its weight axis
 * covers.
 * @property isVariable whether [weights] are picked on its weight axis.
 */
internal data class FontFileFace(
    val index: Int,
    val weights: List<Int>,
    val isItalic: Boolean,
    val isVariable: Boolean
)

/** The weights the chat's text uses. */
private val VARIABLE_WEIGHTS = listOf(400, 500, 600, 700)

private const val REGULAR_WEIGHT = 400

// Four-letter tags, as OpenType stores them: https://learn.microsoft.com/typography/opentype/spec/otff
private val COLLECTION = tag("ttcf")
private val SINGLE_FONTS = setOf(0x00010000, tag("OTTO"), tag("true"))
private val STYLE_TABLE = tag("OS/2")
private val VARIATIONS_TABLE = tag("fvar")
private val WEIGHT_AXIS = tag("wght")

private fun tag(name: String): Int = name.fold(0) { tag, letter -> (tag shl 8) or letter.code }

/**
 * The faces in an OpenType or TrueType [file], or in a collection of them, in file order. Throws an
 * [IOException] when it is neither or is cut short.
 */
internal fun readFontFileFaces(file: File): List<FontFileFace> =
    RandomAccessFile(file, "r").use { font ->
        if (font.readInt() != COLLECTION) return listOf(font.readFace(index = 0, start = 0))
        font.seek(8)
        val starts = List(font.readInt().coerceIn(0, MAX_FACES)) { font.readOffset() }
        starts.mapIndexed { index, start -> font.readFace(index, start) }
    }

// More than any real collection holds, so a damaged count cannot ask for an endless list.
private const val MAX_FACES = 256

private fun RandomAccessFile.readFace(
    index: Int,
    start: Long
): FontFileFace {
    seek(start)
    if (readInt() !in SINGLE_FONTS) throw IOException("Not an OpenType or TrueType font")
    val tableCount = readUnsignedShort()
    seek(start + 12)
    val tables = buildMap {
        repeat(tableCount) {
            val name = readInt()
            readInt() // The checksum.
            put(name, readOffset())
            readInt() // The length.
        }
    }

    var weight = REGULAR_WEIGHT
    var isItalic = false
    tables[STYLE_TABLE]?.let { table ->
        seek(table + 4)
        weight = readUnsignedShort().coerceIn(1, 1000)
        seek(table + 62)
        isItalic = readUnsignedShort() and 1 != 0
    }
    val axisWeights = tables[VARIATIONS_TABLE]?.let { readAxisWeights(it) }.orEmpty()
    return FontFileFace(
        index = index,
        weights = axisWeights.ifEmpty { listOf(weight) },
        isItalic = isItalic,
        isVariable = axisWeights.isNotEmpty()
    )
}

private fun RandomAccessFile.readAxisWeights(table: Long): List<Int> {
    seek(table + 4)
    val firstAxis = table + readUnsignedShort()
    readUnsignedShort() // Reserved.
    val axisCount = readUnsignedShort()
    val axisSize = readUnsignedShort()
    repeat(axisCount) { axis ->
        seek(firstAxis + axis * axisSize)
        if (readInt() == WEIGHT_AXIS) {
            // 16.16 fixed-point numbers: the lowest, the default and the highest weight.
            val lowest = readInt() shr 16
            readInt()
            val highest = readInt() shr 16
            return VARIABLE_WEIGHTS.filter { it in lowest..highest }
        }
    }
    return emptyList()
}

private fun RandomAccessFile.readOffset(): Long = readInt().toLong() and 0xFFFFFFFFL
