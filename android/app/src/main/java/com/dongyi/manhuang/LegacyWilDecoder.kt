package com.dongyi.manhuang

import android.graphics.Bitmap
import java.io.File
import java.io.RandomAccessFile

data class WilPreview(
    val bitmap: Bitmap,
    val wilName: String,
    val wixName: String,
    val imageIndex: Int,
    val imageCount: Int,
    val width: Int,
    val height: Int,
    val title: String,
    val colorCount: Int,
    val paletteSize: Int
)

object LegacyWilDecoder {
    fun findFirstPreview(root: File): WilPreview {
        val files = root.walkTopDown().filter { it.isFile }.toList()
        val wixByBase = files.filter { it.extension.equals("wix", true) }
            .associateBy { it.nameWithoutExtension.lowercase() }
        val wilFiles = files.filter { it.extension.equals("wil", true) }
            .sortedWith(compareBy<File> {
                when (it.nameWithoutExtension.lowercase()) {
                    "chsel" -> 0
                    "prguse" -> 1
                    else -> 2
                }
            }.thenByDescending { it.length() })

        var lastError: String? = null
        for (wil in wilFiles) {
            val wix = wixByBase[wil.nameWithoutExtension.lowercase()] ?: continue
            try {
                return decodeFirst(wil, wix)
            } catch (e: Exception) {
                lastError = "${wil.name}: ${e.message}"
            }
        }
        throw IllegalStateException(lastError ?: "未找到可配对的 WIL/WIX 文件")
    }

    private fun decodeFirst(wil: File, wix: File): WilPreview {
        RandomAccessFile(wil, "r").use { wf ->
            RandomAccessFile(wix, "r").use { xf ->
                require(wf.length() >= 56) { "WIL 文件短于 56 字节" }
                require(xf.length() >= 48) { "WIX 文件短于 48 字节" }

                // Classic Mir2 WIL/WIX headers reserve 44 bytes for the title,
                // followed by a 32-bit little-endian image count.
                val titleBytes = ByteArray(44)
                wf.seek(0)
                wf.readFully(titleBytes)
                val title = titleBytes.toString(Charsets.US_ASCII).trimEnd('\u0000', ' ')

                wf.seek(44)
                val imageCount = readIntLE(wf)
                val colorCount = readIntLE(wf)
                val paletteSize = readIntLE(wf)
                require(imageCount in 1..2_000_000) { "WIL 图片数量异常：$imageCount" }
                require(colorCount in 1..65536) { "调色板颜色数异常：$colorCount" }
                require(paletteSize in 4..65536 && paletteSize % colorCount == 0) {
                    "调色板大小异常：$paletteSize / $colorCount"
                }
                require(56L + paletteSize <= wf.length()) { "调色板超出文件范围" }

                // WIX has the same 44-byte title field; count is at byte 44
                // and the offset table starts immediately after it at byte 48.
                xf.seek(44)
                val wixCount = readIntLE(xf)
                require(wixCount in 1..2_000_000) { "WIX 图片数量异常：$wixCount" }
                require(wixCount == imageCount) {
                    "WIL/WIX 图片数量不一致：WIL=$imageCount，WIX=$wixCount"
                }
                require(48L + wixCount.toLong() * 4L <= xf.length()) {
                    "WIX 索引表超出文件范围"
                }

                val palette = ByteArray(paletteSize)
                wf.seek(56)
                wf.readFully(palette)
                val entrySize = paletteSize / colorCount
                require(entrySize >= 3) { "调色板项长度不足：$entrySize" }

                for (index in 0 until wixCount) {
                    xf.seek(48L + index.toLong() * 4L)
                    val offset = readIntLE(xf).toLong() and 0xffffffffL
                    if (offset < 56L + paletteSize || offset + 8L > wf.length()) continue
                    wf.seek(offset)
                    val width = readShortLE(wf)
                    val height = readShortLE(wf)
                    readShortLE(wf) // image x offset
                    readShortLE(wf) // image y offset
                    if (width !in 1..2048 || height !in 1..2048) continue
                    val pixelCount = width.toLong() * height.toLong()
                    if (pixelCount > 4_000_000L || offset + 8L + pixelCount > wf.length()) continue

                    val indexed = ByteArray(pixelCount.toInt())
                    wf.readFully(indexed)
                    val pixels = IntArray(indexed.size)
                    for (p in indexed.indices) {
                        val colorIndex = indexed[p].toInt() and 0xff
                        val paletteIndex = colorIndex * entrySize
                        if (paletteIndex + 2 >= palette.size) {
                            pixels[p] = 0
                        } else {
                            val blue = palette[paletteIndex].toInt() and 0xff
                            val green = palette[paletteIndex + 1].toInt() and 0xff
                            val red = palette[paletteIndex + 2].toInt() and 0xff
                            val alpha = if (colorIndex == 0) 0 else 255
                            pixels[p] = (alpha shl 24) or (red shl 16) or (green shl 8) or blue
                        }
                    }
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
                    return WilPreview(
                        bitmap, wil.name, wix.name, index, imageCount, width, height,
                        title, colorCount, paletteSize
                    )
                }
                throw IllegalStateException("索引表中没有找到有效图像记录")
            }
        }
    }

    private fun readIntLE(file: RandomAccessFile): Int {
        val a = file.read()
        val b = file.read()
        val c = file.read()
        val d = file.read()
        require(d >= 0) { "读取整数时文件结束" }
        return a or (b shl 8) or (c shl 16) or (d shl 24)
    }

    private fun readShortLE(file: RandomAccessFile): Int {
        val a = file.read()
        val b = file.read()
        require(b >= 0) { "读取短整数时文件结束" }
        return a or (b shl 8)
    }
}
