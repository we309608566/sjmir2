package com.dongyi.manhuang

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import java.io.File

/** Native Canvas preview of the original MAP back and middle tile layers. */
object MapTileRenderer {
    data class Result(val bitmap: Bitmap, val summary: String)

    fun render(mapFile: File, dataDir: File, tileBase: String = "Tiles", smallTileBase: String = "SmTiles"): Result {
        val map = MapLibrary(mapFile)
        try {
            val tilePair = findPair(dataDir, tileBase)
            val smallPair = findPair(dataDir, smallTileBase)
            WilLibrary(tilePair.first, tilePair.second).use { tiles ->
                WilLibrary(smallPair.first, smallPair.second).use { smallTiles ->
                    val columns = 13
                    val rows = 9
                    // The geometric map center may contain no SmTiles. Find a representative
                    // preview window with the highest MiddImg density before decoding.
                    val previewOrigin = findMiddleDenseOrigin(map, columns, rows)
                    val startX = previewOrigin.first
                    val startY = previewOrigin.second
                    val endX = (startX + columns).coerceAtMost(map.width)
                    val endY = (startY + rows).coerceAtMost(map.height)
                    val actualColumns = endX - startX
                    val actualRows = endY - startY
                    val outWidth = (actualColumns * 48).coerceAtLeast(1)
                    val outHeight = (actualRows * 32).coerceAtLeast(1)
                    val output = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(output)
                    canvas.drawColor(Color.rgb(28, 31, 29))
                    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                    val backCache = HashMap<Int, Bitmap>()
                    val middleCache = HashMap<Int, Bitmap>()
                    var backCount = 0
                    var middleCount = 0
                    try {
                        // Original client draws the ground layer first, only on even/even map cells.
                        for (x in startX until endX) {
                            for (y in startY until endY) {
                                if (x % 2 != 0 || y % 2 != 0) continue
                                val id = map.cell(x, y).backImage and 0x7fff
                                if (id <= 0 || id > tiles.indexEntryCount) continue
                                val bitmap = backCache[id] ?: decodeTile(tiles, id - 1)?.also { backCache[id] = it } ?: continue
                                val dx = (x - startX) * 48f
                                val dy = (y - startY) * 32f
                                // BackImg is a 96x64 large tile placed on a 48x32 map-unit grid.
                                canvas.drawBitmap(bitmap, null, RectF(dx, dy, dx + 96f, dy + 64f), paint)
                                backCount++
                            }
                        }
                        // Middle layer is alpha blended above the ground, following DrawTileMap.
                        for (x in startX until endX) {
                            for (y in startY until endY) {
                                val id = map.cell(x, y).middleImage
                                if (id <= 0 || id > smallTiles.indexEntryCount) continue
                                val bitmap = middleCache[id] ?: decodeTile(smallTiles, id - 1)?.also { middleCache[id] = it } ?: continue
                                val dx = (x - startX) * 48f
                                val dy = (y - startY) * 32f
                                canvas.drawBitmap(bitmap, null, RectF(dx, dy, dx + 48f, dy + 32f), paint)
                                middleCount++
                            }
                        }
                    } finally {
                        backCache.values.forEach { it.recycle() }
                        middleCache.values.forEach { it.recycle() }
                    }
                    val stats = map.scanLayers()
                    val summary = buildString {
                        appendLine("地图：${mapFile.name}  标题：${map.title.ifBlank { "（无标题）" }}")
                        appendLine("尺寸：${map.width} × ${map.height} 个地图单元")
                        appendLine("本次预览区域：X $startX..$endX，Y $startY..$endY")
                        appendLine("预览地砖绘制：$backCount；中层图块绘制：$middleCount")
                        appendLine("全图引用统计：地面 ${stats.backTiles}；中层 ${stats.middleTiles}；前景对象 ${stats.frontObjects}")
                        appendLine("阻挡标记：地面 ${stats.blockedBack}；前景 ${stats.blockedFront}")
                        append("说明：当前阶段绘制原版地面层和中层；前景对象/动画与碰撞层随后接入。")
                    }
                    return Result(output, summary)
                }
            }
        } finally {
            map.close()
        }
    }

    private fun findMiddleDenseOrigin(map: MapLibrary, columns: Int, rows: Int): Pair<Int, Int> {
        val maxX = (map.width - columns).coerceAtLeast(0)
        val maxY = (map.height - rows).coerceAtLeast(0)
        val centerX = maxX / 2
        val centerY = maxY / 2
        var bestX = centerX
        var bestY = centerY
        var bestCount = -1
        // Coarse 16-cell scan keeps file I/O bounded on large 700x700 maps.
        val step = 16
        var x = 0
        while (x <= maxX) {
            var y = 0
            while (y <= maxY) {
                var count = 0
                for (cx in x until (x + columns).coerceAtMost(map.width)) {
                    for (cy in y until (y + rows).coerceAtMost(map.height)) {
                        if (map.cell(cx, cy).middleImage > 0) count++
                    }
                }
                val candidateDistance = kotlin.math.abs(x - centerX) + kotlin.math.abs(y - centerY)
                val bestDistance = kotlin.math.abs(bestX - centerX) + kotlin.math.abs(bestY - centerY)
                if (count > bestCount || (count == bestCount && candidateDistance < bestDistance)) {
                    bestCount = count
                    bestX = x
                    bestY = y
                }
                y += step
            }
            x += step
        }
        return bestX.coerceAtMost(maxX) to bestY.coerceAtMost(maxY)
    }

    private fun decodeTile(library: WilLibrary, index: Int): Bitmap? {
        if (index < 0 || index >= library.indexEntryCount || !library.hasImage(index)) return null
        return try { library.decode(index).first } catch (_: Exception) { null }
    }

    private fun findPair(root: File, base: String): Pair<File, File> {
        val found = root.walkTopDown().filter { it.isFile && it.nameWithoutExtension.equals(base, true) }.toList()
        val wil = found.firstOrNull { it.extension.equals("wil", true) }
            ?: throw IllegalArgumentException("Data 中找不到 $base.wil，请核对地砖资源文件名")
        val wix = found.firstOrNull { it.extension.equals("wix", true) }
            ?: throw IllegalArgumentException("Data 中找不到 $base.wix")
        return wil to wix
    }
}
