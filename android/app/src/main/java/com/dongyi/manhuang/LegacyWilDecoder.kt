package com.dongyi.manhuang

import android.graphics.Bitmap
import java.io.File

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

/** Preview adapter over the anniversary-client #ILIB/#INDX WIL/WIX reader. */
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

        val errors = mutableListOf<String>()
        for (wil in wilFiles) {
            val wix = wixByBase[wil.nameWithoutExtension.lowercase()] ?: continue
            try {
                WilLibrary(wil, wix).use { lib ->
                    val limit = minOf(lib.indexEntryCount, 2048)
                    for (index in 0 until limit) {
                        if (!lib.hasImage(index)) continue
                        try {
                            val (bitmap, info) = lib.decode(index)
                            return WilPreview(
                                bitmap = bitmap,
                                wilName = wil.name,
                                wixName = wix.name,
                                imageIndex = index,
                                imageCount = lib.indexEntryCount,
                                width = info.width,
                                height = info.height,
                                title = lib.imageTitle,
                                colorCount = lib.colorCount,
                                paletteSize = if (lib.colorCount <= 256) 1024 else 0
                            )
                        } catch (e: Exception) {
                            errors += "${wil.name}[$index]: ${e.message}"
                        }
                    }
                    errors += "${wil.name}: 索引总数 ${lib.indexEntryCount}，前 ${limit} 项没有可解码图像"
                }
            } catch (e: Exception) {
                errors += "${wil.name}: ${e.message}"
            }
        }
        throw IllegalStateException(errors.take(8).joinToString("\n").ifBlank {
            "未找到可配对的 WIL/WIX 文件"
        })
    }
}
