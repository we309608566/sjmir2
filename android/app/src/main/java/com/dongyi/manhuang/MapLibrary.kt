package com.dongyi.manhuang

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Classic Legend II MAP reader, based on GameOfMir/Client/MapUnit.pas.
 * Header: 52 bytes. TMapInfo: 12 packed bytes. Records are column-major:
 * offset = 52 + (x * mapHeight + y) * 12.
 */
class MapLibrary(private val mapFile: File) : AutoCloseable {
    data class Cell(
        val backImage: Int,
        val middleImage: Int,
        val frontImage: Int,
        val doorIndex: Int,
        val doorOffset: Int,
        val animationFrame: Int,
        val animationTick: Int,
        val area: Int,
        val light: Int
    )

    val width: Int
    val height: Int
    val title: String
    private val file = RandomAccessFile(mapFile, "r")

    init {
        require(mapFile.isFile) { "MAP 文件不存在：${mapFile.absolutePath}" }
        require(file.length() >= 52L) { "MAP 文件头不足 52 字节" }
        val header = ByteArray(52)
        file.seek(0L)
        file.readFully(header)
        val b = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        width = b.short.toInt() and 0xffff
        height = b.short.toInt() and 0xffff
        val titleLength = (header[4].toInt() and 0xff).coerceIn(0, 16)
        title = String(header, 5, titleLength, Charsets.US_ASCII).trim()
        require(width in 1..4096 && height in 1..4096) {
            "MAP 尺寸异常：${width}×${height}"
        }
        val required = 52L + width.toLong() * height.toLong() * 12L
        require(required <= file.length()) {
            "MAP 数据不完整：需要 $required 字节，实际 ${file.length()} 字节"
        }
    }

    @Synchronized
    fun cell(x: Int, y: Int): Cell {
        require(x in 0 until width && y in 0 until height) { "地图坐标越界：$x,$y" }
        val offset = 52L + (x.toLong() * height + y) * 12L
        file.seek(offset)
        val bytes = ByteArray(12)
        file.readFully(bytes)
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return Cell(
            b.short.toInt() and 0xffff,
            b.short.toInt() and 0xffff,
            b.short.toInt() and 0xffff,
            b.get().toInt() and 0xff,
            b.get().toInt() and 0xff,
            b.get().toInt() and 0xff,
            b.get().toInt() and 0xff,
            b.get().toInt() and 0xff,
            b.get().toInt() and 0xff
        )
    }

    data class LayerStats(
        val backTiles: Int,
        val middleTiles: Int,
        val frontObjects: Int,
        val blockedBack: Int,
        val blockedFront: Int
    )

    fun scanLayers(): LayerStats {
        var back = 0
        var middle = 0
        var front = 0
        var blockedBack = 0
        var blockedFront = 0
        for (x in 0 until width) {
            for (y in 0 until height) {
                val c = cell(x, y)
                if ((c.backImage and 0x7fff) > 0) back++
                if (c.middleImage > 0) middle++
                if ((c.frontImage and 0x7fff) > 0) front++
                if ((c.backImage and 0x8000) != 0) blockedBack++
                if ((c.frontImage and 0x8000) != 0) blockedFront++
            }
        }
        return LayerStats(back, middle, front, blockedBack, blockedFront)
    }

    override fun close() = file.close()
}
