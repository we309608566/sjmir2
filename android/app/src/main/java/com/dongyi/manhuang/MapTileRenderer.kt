package com.dongyi.manhuang

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import java.io.File

/** Native Canvas preview of the original MAP back, middle and front layers. */
object MapTileRenderer {
    data class Result(val bitmap: Bitmap, val summary: String)

    fun render(mapFile: File, dataDir: File, tileBase: String = "Tiles", smallTileBase: String = "SmTiles", startCellX: Int? = null, startCellY: Int? = null): Result {
        val map = MapLibrary(mapFile)
        try {
            val tilePair = findPair(dataDir, tileBase)
            val smallPair = findPair(dataDir, smallTileBase)
            WilLibrary(tilePair.first, tilePair.second).use { tiles ->
                WilLibrary(smallPair.first, smallPair.second).use { smallTiles ->
                    val columns = 13
                    val rows = 9
                    // Prefer a representative area with MiddImg references for this diagnostic preview.
                    val previewOrigin = findMiddleDenseOrigin(map, columns, rows)
                    val maxStartX = (map.width - columns).coerceAtLeast(0)
                    val maxStartY = (map.height - rows).coerceAtLeast(0)
                    val startX = (startCellX ?: previewOrigin.first).coerceIn(0, maxStartX)
                    val startY = (startCellY ?: previewOrigin.second).coerceIn(0, maxStartY)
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
                    val objectLibraries = HashMap<Int, WilLibrary>()
                    val objectCache = HashMap<Pair<Int, Int>, Pair<Bitmap, WilLibrary.FrameInfo>>()
                    val missingObjectGroups = sortedSetOf<Int>()
                    var backCount = 0
                    var middleCount = 0
                    var frontSmallCount = 0
                    var frontLargeCount = 0
                    var frontAlphaSkipped = 0
                    var frontInvalid = 0
                    var frontReferences = 0
                    try {
                        // BackImg is drawn first and only on even/even map cells.
                        for (x in startX until endX) {
                            for (y in startY until endY) {
                                if (x % 2 != 0 || y % 2 != 0) continue
                                val id = map.cell(x, y).backImage and 0x7fff
                                if (id <= 0 || id > tiles.indexEntryCount) continue
                                val bitmap = backCache[id] ?: decodeTile(tiles, id - 1)?.also { backCache[id] = it } ?: continue
                                val dx = (x - startX) * 48f
                                val dy = (y - startY) * 32f
                                canvas.drawBitmap(bitmap, null, RectF(dx, dy, dx + 96f, dy + 64f), paint)
                                backCount++
                            }
                        }

                        // MiddImg is alpha-composited above the ground layer.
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

                        // Original client uses btArea as an Objects library selector:
                        // 0 -> Objects.wil, 1 -> Objects2.wil ... 14 -> Objects15.wil.
                        // Scan beyond the visible rectangle because tall objects are bottom-anchored
                        // to their map cell and can extend into the preview from neighbouring rows.
                        fun objectFrame(areaValue: Int, imageId: Int): Pair<Bitmap, WilLibrary.FrameInfo>? {
                            val area = if (areaValue in 0..14) areaValue else 0
                            val key = area to imageId
                            objectCache[key]?.let { return it }
                            val library = objectLibraries[area] ?: try {
                                val base = if (area == 0) "Objects" else "Objects${area + 1}"
                                val pair = findPair(dataDir, base)
                                WilLibrary(pair.first, pair.second).also { objectLibraries[area] = it }
                            } catch (_: Exception) {
                                missingObjectGroups.add(area)
                                return null
                            }
                            if (imageId !in 0 until library.indexEntryCount || !library.hasImage(imageId)) return null
                            return try {
                                library.decode(imageId).also { objectCache[key] = it }
                            } catch (_: Exception) {
                                frontInvalid++
                                null
                            }
                        }

                        val scanLeft = (startX - 8).coerceAtLeast(0)
                        val scanRight = (endX + 8).coerceAtMost(map.width)
                        val scanTop = (startY - 12).coerceAtLeast(0)
                        val scanBottom = (endY + 12).coerceAtMost(map.height)

                        // Pass 1: classic 48x32 front tiles, in map row order.
                        for (y in scanTop until scanBottom) {
                            for (x in scanLeft until scanRight) {
                                val cell = map.cell(x, y)
                                val frontId = cell.frontImage and 0x7fff
                                if (frontId <= 0) continue
                                frontReferences++
                                if ((cell.animationFrame and 0x80) != 0) {
                                    // The Delphi client routes these through GetObjsEx/DrawBlend,
                                    // whose special cached crop offsets are not represented by a plain WIL frame.
                                    frontAlphaSkipped++
                                    continue
                                }
                                var imageIndex = frontId - 1
                                if ((cell.doorOffset and 0x80) != 0 && (cell.doorIndex and 0x7f) > 0) {
                                    imageIndex += cell.doorOffset and 0x7f
                                }
                                val decoded = objectFrame(cell.area, imageIndex) ?: continue
                                val bitmap = decoded.first
                                if (bitmap.width != 48 || bitmap.height != 32) continue
                                val dx = (x - startX) * 48f
                                val dy = (y - startY) * 32f
                                if (dx + bitmap.width > 0 && dx < outWidth && dy + bitmap.height > 0 && dy < outHeight) {
                                    canvas.drawBitmap(bitmap, dx, dy, paint)
                                    frontSmallCount++
                                }
                            }
                        }

                        // Pass 2: larger scenery is bottom-aligned to the 48x32 map cell.
                        for (y in scanTop until scanBottom) {
                            for (x in scanLeft until scanRight) {
                                val cell = map.cell(x, y)
                                val frontId = cell.frontImage and 0x7fff
                                if (frontId <= 0 || (cell.animationFrame and 0x80) != 0) continue
                                var imageIndex = frontId - 1
                                if ((cell.doorOffset and 0x80) != 0 && (cell.doorIndex and 0x7f) > 0) {
                                    imageIndex += cell.doorOffset and 0x7f
                                }
                                val decoded = objectFrame(cell.area, imageIndex) ?: continue
                                val bitmap = decoded.first
                                if (bitmap.width == 48 && bitmap.height == 32) continue
                                val dx = (x - startX) * 48f
                                val dy = (y - startY) * 32f + 32f - bitmap.height
                                if (dx + bitmap.width > 0 && dx < outWidth && dy + bitmap.height > 0 && dy < outHeight) {
                                    canvas.drawBitmap(bitmap, dx, dy, paint)
                                    frontLargeCount++
                                }
                            }
                        }
                    } finally {
                        backCache.values.forEach { it.recycle() }
                        middleCache.values.forEach { it.recycle() }
                        objectCache.values.forEach { it.first.recycle() }
                        objectLibraries.values.forEach { it.close() }
                    }

                    val stats = map.scanLayers()
                    val summary = buildString {
                        appendLine("地图：${mapFile.name}  标题：${map.title.ifBlank { "（无标题）" }}")
                        appendLine("尺寸：${map.width} × ${map.height} 个地图单元")
                        appendLine("本次预览区域：X $startX..$endX，Y $startY..$endY")
                        appendLine("预览绘制：地面 $backCount；中层 $middleCount；前景小物件 $frontSmallCount；前景大物件 $frontLargeCount")
                        appendLine("全图引用统计：地面 ${stats.backTiles}；中层 ${stats.middleTiles}；前景对象 ${stats.frontObjects}")
                        appendLine("前景诊断：扫描引用 $frontReferences；Alpha 特殊帧暂跳过 $frontAlphaSkipped；解码异常 $frontInvalid")
                        if (missingObjectGroups.isNotEmpty()) {
                            appendLine("缺少 Objects 资源组：${missingObjectGroups.joinToString { if (it == 0) "Objects.wil" else "Objects${it + 1}.wil" }}")
                        }
                        appendLine("阻挡标记：地面 ${stats.blockedBack}；前景 ${stats.blockedFront}")
                        append("说明：前景普通帧与开门帧已接入；Alpha 特殊缓存偏移和实时动画仍待实现/实机核验。")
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
            ?: throw IllegalArgumentException("Data 中找不到 $base.wil，请核对资源文件名")
        val wix = found.firstOrNull { it.extension.equals("wix", true) }
            ?: throw IllegalArgumentException("Data 中找不到 $base.wix")
        return wil to wix
    }
}
