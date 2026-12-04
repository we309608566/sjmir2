package com.dongyi.manhuang

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import java.io.File

/** Manual-index three-layer workbench. It exposes real Hum/Hair/Weapon frames and their WIL draw offsets. */
class CharacterLayerPreviewActivity : Activity() {
    private lateinit var bodyIndex: EditText
    private lateinit var hairIndex: EditText
    private lateinit var weaponIndex: EditText
    private lateinit var order: Spinner
    private lateinit var preview: LayerView
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(14, 14, 14, 18) }
        root.addView(TextView(this).apply { text = "角色三层合成预览"; textSize = 21f })
        root.addView(TextView(this).apply {
            text = "独立读取 Hum / Hair / Weapon 帧，按各自 WIL 绘制偏移合成。当前用帧索引手动核对，尚未假定十周年装备特征映射。"
            textSize = 13f; setPadding(0, 8, 0, 10)
        })
        bodyIndex = input("身体帧索引", "0")
        hairIndex = input("头发帧索引（-1=不显示）", "-1")
        weaponIndex = input("武器帧索引（-1=不显示）", "-1")
        root.addView(label("身体 Hum.wil")); root.addView(bodyIndex)
        root.addView(label("头发 Hair.wil")); root.addView(hairIndex)
        root.addView(label("武器 Weapon.wil")); root.addView(weaponIndex)
        order = Spinner(this).apply {
            adapter = ArrayAdapter(this@CharacterLayerPreviewActivity, android.R.layout.simple_spinner_item,
                listOf("武器在后（身体前）", "武器在前（身体后）")).also {
                it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
        }
        root.addView(label("绘制顺序")); root.addView(order)
        root.addView(Button(this).apply { text = "合成三层角色"; setOnClickListener { renderLayers() } })
        status = TextView(this).apply {
            text = "资源目录：/storage/emulated/0/mir2/Data"
            textSize = 12f; setTextIsSelectable(true); setPadding(0, 8, 0, 8)
        }
        root.addView(status)
        preview = LayerView(this)
        root.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(Button(this).apply { text = "返回"; setOnClickListener { finish() } })
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
    }

    private fun label(s: String) = TextView(this).apply { text = s; textSize = 13f; setPadding(0, 5, 0, 1) }
    private fun input(h: String, v: String) = EditText(this).apply {
        hint = h; setSingleLine(true)
        inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
        setText(v)
    }
    private data class Layer(val name: String, val bitmap: Bitmap, val info: WilLibrary.FrameInfo)

    private fun pair(base: String): Pair<File, File> {
        val dir = File("/storage/emulated/0/mir2/Data")
        val files = dir.walkTopDown().filter { it.isFile && it.nameWithoutExtension.equals(base, true) }.toList()
        val wil = files.firstOrNull { it.extension.equals("wil", true) } ?: error("Data 中找不到 " + base + ".wil")
        val wix = files.firstOrNull { it.extension.equals("wix", true) } ?: error("Data 中找不到 " + base + ".wix")
        return wil to wix
    }
    private fun readLayer(base: String, index: Int): Layer? {
        if (index < 0) return null
        val files = pair(base)
        return WilLibrary(files.first, files.second).use { lib ->
            require(index < lib.indexEntryCount) { base + " 帧索引越界，总数 " + lib.indexEntryCount }
            require(lib.hasImage(index)) { base + " 帧 " + index + " 是空索引" }
            val decoded = lib.decode(index)
            Layer(base, decoded.first, decoded.second)
        }
    }

    private fun renderLayers() {
        status.text = "正在读取三层素材……"
        Thread {
            var body: Layer? = null; var hair: Layer? = null; var weapon: Layer? = null
            try {
                body = readLayer("Hum", bodyIndex.text.toString().toIntOrNull() ?: 0) ?: error("身体层不能为空")
                hair = readLayer("Hair", hairIndex.text.toString().toIntOrNull() ?: -1)
                weapon = readLayer("Weapon", weaponIndex.text.toString().toIntOrNull() ?: -1)
                val layers = if (order.selectedItemPosition == 0) listOfNotNull(weapon, body, hair)
                    else listOfNotNull(body, hair, weapon)
                val anchor = 512
                val left = layers.minOf { anchor + it.info.drawX }
                val top = layers.minOf { anchor + it.info.drawY }
                val right = layers.maxOf { anchor + it.info.drawX + it.info.width }
                val bottom = layers.maxOf { anchor + it.info.drawY + it.info.height }
                val composite = Bitmap.createBitmap((right-left).coerceAtLeast(1), (bottom-top).coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                val canvas = Canvas(composite); canvas.drawColor(Color.TRANSPARENT)
                val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
                layers.forEach { layer ->
                    canvas.drawBitmap(layer.bitmap, (anchor + layer.info.drawX - left).toFloat(),
                        (anchor + layer.info.drawY - top).toFloat(), paint)
                }
                val report = StringBuilder()
                report.append("合成完成；绘制顺序：").append(layers.joinToString(" → ") { it.name }).append('\n')
                report.append("画布：").append(composite.width).append(" × ").append(composite.height).append('\n')
                listOfNotNull(body, hair, weapon).forEach {
                    report.append(it.name).append("：").append(it.info.width).append("×").append(it.info.height)
                        .append("，偏移 ").append(it.info.drawX).append(",").append(it.info.drawY).append('\n')
                }
                report.append("说明：当前为手动帧索引合成检查；装备特征自动映射和逐帧 WORDER 表尚未接入。")
                runOnUiThread { preview.setBitmap(composite); status.text = report.toString() }
                listOfNotNull(body, hair, weapon).forEach { it.bitmap.recycle() }
            } catch (e: Exception) {
                listOfNotNull(body, hair, weapon).forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
                runOnUiThread { status.text = "合成失败：" + e.javaClass.simpleName + ": " + e.message }
            }
        }.start()
    }

    private class LayerView(context: android.content.Context) : View(context) {
        private var bitmap: Bitmap? = null
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fun setBitmap(value: Bitmap) { bitmap?.takeUnless { it.isRecycled }?.recycle(); bitmap = value; invalidate() }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas); canvas.drawColor(Color.rgb(42, 44, 48))
            val image = bitmap ?: return
            val scale = minOf(width.toFloat() / image.width, height.toFloat() / image.height, 2.5f)
            val w = image.width * scale; val h = image.height * scale
            val left = (width - w) / 2f; val top = (height - h) / 2f
            canvas.drawBitmap(image, null, android.graphics.RectF(left, top, left+w, top+h), paint)
        }
    }
}
