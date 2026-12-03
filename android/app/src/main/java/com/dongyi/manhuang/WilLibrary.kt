package com.dongyi.manhuang

import android.graphics.Bitmap
import android.graphics.Color
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * WIL/WIX reader following the #ILIB/#INDX layouts used by the anniversary client
 * and cross-checked against pyq0109/mirgo's independent reader.
 */
class WilLibrary(private val wil: File, private val wix: File) : AutoCloseable {
    data class FrameInfo(
        val width: Int,
        val height: Int,
        val drawX: Int,
        val drawY: Int,
        val offset: Long
    )

    private val file = RandomAccessFile(wil, "r")
    private val offsets: LongArray
    private val palette: IntArray
    val colorCount: Int
    private val btVersion: Int
    val imageTitle: String

    private fun readIntLE(input: RandomAccessFile): Int {
        val bytes = ByteArray(4)
        input.readFully(bytes)
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int
    }

    init {
        require(wil.isFile && wix.isFile) { "WIL/WIX file pair not found" }
        require(file.length() >= 1080L) { "WIL file is too small" }

        val titleBytes = ByteArray(40)
        file.seek(0L)
        file.readFully(titleBytes)
        imageTitle = String(titleBytes, Charsets.US_ASCII).trimEnd('\u0000', ' ')
        val magic = titleBytes.copyOfRange(0, 5)
        val isILib = String(magic, Charsets.US_ASCII) == "#ILIB"

        val wilImageCount: Int
        val paletteOffset: Long
        if (isILib) {
            // #ILIB: version flag, image count, color count, palette size at byte 40.
            file.seek(40L)
            val versionFlag = readIntLE(file)
            wilImageCount = readIntLE(file)
            colorCount = readIntLE(file)
            readIntLE(file) // palette size
            btVersion = if (versionFlag == 0) 0 else 1
            paletteOffset = 56L
        } else {
            // Standard WIL: five-byte magic + 36-byte title + four 32-bit fields.
            file.seek(5L + 36L)
            wilImageCount = readIntLE(file)
            colorCount = readIntLE(file)
            readIntLE(file) // palette size
            val versionFlag = readIntLE(file)
            btVersion = if (versionFlag == 0) 1 else 0
            if (btVersion == 1) file.seek(file.filePointer - 4L)
            paletteOffset = file.filePointer
        }

        require(wilImageCount in 1..100_000) {
            "Invalid WIL image count: $wilImageCount"
        }
        require(colorCount in 1..65536) { "Unsupported WIL color count: $colorCount" }
        require(paletteOffset + 1024L <= file.length()) { "Truncated WIL palette" }

        file.seek(paletteOffset)
        val rawPalette = ByteArray(1024)
        file.readFully(rawPalette)
        palette = IntArray(256) { i ->
            val p = i * 4
            val b = rawPalette[p].toInt() and 255
            val g = rawPalette[p + 1].toInt() and 255
            val r = rawPalette[p + 2].toInt() and 255
            Color.argb(if (i == 0) 0 else 255, r, g, b)
        }

        RandomAccessFile(wix, "r").use { idx ->
            require(idx.length() >= 48L) { "WIX file is too small" }
            val wixMagic = ByteArray(5)
            idx.readFully(wixMagic)
            val isIIdx = String(wixMagic, Charsets.US_ASCII) == "#INDX"
            if (isIIdx) {
                idx.seek(44L)
            } else {
                // Standard WIX: magic + title + count + version flag.
                idx.seek(5L + 36L)
            }
            val indexCount = readIntLE(idx)
            if (!isIIdx) {
                readIntLE(idx) // version flag
                if (btVersion == 1) idx.seek(idx.filePointer - 4L)
            }
            require(indexCount == wilImageCount) {
                "WIX/WIL image count mismatch: wix=$indexCount wil=$wilImageCount"
            }
            require(idx.filePointer + indexCount.toLong() * 4L <= idx.length()) {
                "Truncated WIX offset table"
            }
            offsets = LongArray(indexCount) {
                readIntLE(idx).toLong() and 0xffffffffL
            }
        }
    }

    val indexEntryCount: Int get() = offsets.size

    data class FrameStats(
        val total: Int,
        val emptyOffsets: Int,
        val invalidHeaders: Int,
        val onePixelFrames: Int,
        val tinyFrames: Int,
        val normalFrames: Int,
        val transparentFrames: Int,
        val visibleFrames: Int
    )

    /** Scan this WIL index and distinguish empty slots, tiny sentinels and visible frames. */
    @Synchronized
    fun scanFrameStats(): FrameStats {
        var empty = 0
        var invalid = 0
        var onePixel = 0
        var tiny = 0
        var normal = 0
        var transparent = 0
        var visible = 0
        for (i in offsets.indices) {
            if (!hasImage(i)) {
                empty++
                continue
            }
            try {
                val info = frameInfo(i)
                if (info.width == 1 || info.height == 1) {
                    onePixel++
                    continue
                }
                if (info.width < 8 || info.height < 8) tiny++ else normal++
                val bitmap = decode(i).first
                val pixels = IntArray(info.width * info.height)
                bitmap.getPixels(pixels, 0, info.width, 0, 0, info.width, info.height)
                if (pixels.any { (it ushr 24) != 0 }) visible++ else transparent++
                bitmap.recycle()
            } catch (_: Exception) {
                invalid++
            }
        }
        return FrameStats(offsets.size, empty, invalid, onePixel, tiny, normal, transparent, visible)
    }

    /** True when the WIX slot points at a real image record rather than an empty frame. */
    fun hasImage(index: Int): Boolean = index in offsets.indices && offsets[index] >= 1080L

    private fun rowBytes(width: Int, bytesPerPixel: Int): Int {
        val bitsPerPixel = bytesPerPixel * 8
        return ((width * bitsPerPixel + 31) / 32) * 4
    }

    fun frameInfo(index: Int): FrameInfo {
        require(index in offsets.indices) { "Image index out of range: $index" }
        val offset = offsets[index]
        val recordHeaderSize = if (btVersion == 0) 12L else 8L
        require(offset >= 1080L && offset + recordHeaderSize <= file.length()) {
            "Invalid WIL offset for image $index: $offset"
        }

        file.seek(offset)
        val header = ByteArray(8)
        file.readFully(header)
        val b = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val width = b.short.toInt()
        val height = b.short.toInt()
        val x = b.short.toInt()
        val y = b.short.toInt()
        require(width in 1..4096 && height in 1..4096) {
            "Invalid dimensions at image $index: ${width}x${height}"
        }

        val bytesPerPixel = if (colorCount > 256) 2 else 1
        val pixelOffset = offset + recordHeaderSize
        val pixelLength = rowBytes(width, bytesPerPixel).toLong() * height
        require(pixelOffset + pixelLength <= file.length()) {
            "Truncated image $index at offset $pixelOffset"
        }
        return FrameInfo(width, height, x, y, offset)
    }

    @Synchronized
    fun decode(index: Int): Pair<Bitmap, FrameInfo> {
        val info = frameInfo(index)
        val bytesPerPixel = if (colorCount > 256) 2 else 1
        val stride = rowBytes(info.width, bytesPerPixel)
        val headerBytes = if (btVersion == 0) 12L else 8L
        file.seek(info.offset + headerBytes)
        val raw = ByteArray(stride * info.height)
        file.readFully(raw)

        val colors = IntArray(info.width * info.height)
        for (y in 0 until info.height) {
            val row = y * stride
            for (x in 0 until info.width) {
                val dst = (info.height - 1 - y) * info.width + x
                colors[dst] = if (bytesPerPixel == 1) {
                    palette[raw[row + x].toInt() and 255]
                } else {
                    val lo = raw[row + x * 2].toInt() and 255
                    val hi = raw[row + x * 2 + 1].toInt() and 255
                    val value = lo or (hi shl 8)
                    if (value == 0) Color.TRANSPARENT else {
                        val r5 = (value ushr 11) and 0x1f
                        val g6 = (value ushr 5) and 0x3f
                        val b5 = value and 0x1f
                        Color.argb(255, (r5 shl 3) or (r5 ushr 2),
                            (g6 shl 2) or (g6 ushr 4), (b5 shl 3) or (b5 ushr 2))
                    }
                }
            }
        }

        val bitmap = Bitmap.createBitmap(info.width, info.height, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(colors, 0, info.width, 0, 0, info.width, info.height)
        return bitmap to info
    }

    override fun close() = file.close()
}
