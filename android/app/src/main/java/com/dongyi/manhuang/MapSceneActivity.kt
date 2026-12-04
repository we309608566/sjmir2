package com.dongyi.manhuang

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import java.io.File

/** Interactive 13x9-cell native MAP viewport for real local client maps. */
class MapSceneActivity : Activity() {
    private val dataDir = File("/storage/emulated/0/mir2/Data")
    private val mapDir = File("/storage/emulated/0/mir2/Map")
    private lateinit var mapSpinner: Spinner
    private lateinit var xInput: EditText
    private lateinit var yInput: EditText
    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private var maps: List<File> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        maps = mapDir.walkTopDown().filter { it.isFile && it.extension.equals("map", true) }.sortedBy { it.name }.toList()
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 12, 12, 16)
        }
        page.addView(TextView(this).apply {
            text = "MAP 场景浏览 · 真实地图分区查看"
            textSize = 20f
        })
        page.addView(TextView(this).apply {
            text = "选择本地 Map/*.map，按地图单元坐标移动 13×9 视口。地面 / 中层 / 前景对象使用原生解析器绘制。"
            textSize = 13f
        })
        mapSpinner = Spinner(this)
        mapSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item,
            maps.map { it.name }).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        page.addView(mapSpinner)
        val coords = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        xInput = EditText(this).apply { setSingleLine(); inputType = 2; setText("0"); hint = "起始 X" }
        yInput = EditText(this).apply { setSingleLine(); inputType = 2; setText("0"); hint = "起始 Y" }
        coords.addView(xInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        coords.addView(yInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        page.addView(coords)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun action(label: String, dx: Int, dy: Int) = Button(this).apply {
            text = label
            setOnClickListener {
                xInput.setText(((xInput.text.toString().toIntOrNull() ?: 0) + dx).coerceAtLeast(0).toString())
                yInput.setText(((yInput.text.toString().toIntOrNull() ?: 0) + dy).coerceAtLeast(0).toString())
                renderMap()
            }
        }
        actions.addView(action("←", -8, 0), LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(action("→", 8, 0), LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(action("↑", 0, -8), LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(action("↓", 0, 8), LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(actions)
        page.addView(Button(this).apply { text = "加载当前地图区域"; setOnClickListener { renderMap() } })
        status = TextView(this).apply { textSize = 12f; setTextIsSelectable(true) }
        page.addView(status)
        preview = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "传奇原版 MAP 场景视口"
            setBackgroundColor(0xff1c1f1d.toInt())
        }
        page.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 420))
        page.addView(Button(this).apply { text = "返回资源主界面"; setOnClickListener { finish() } })
        val scroll = ScrollView(this)
        scroll.addView(page)
        setContentView(scroll)
        if (maps.isNotEmpty()) renderMap() else status.text = "未找到 MAP 文件：" + mapDir.absolutePath
    }

    private fun renderMap() {
        val mapFile = maps.getOrNull(mapSpinner.selectedItemPosition) ?: run {
            status.text = "没有可用 MAP 文件"
            return
        }
        try {
            val x = (xInput.text.toString().toIntOrNull() ?: 0).coerceAtLeast(0)
            val y = (yInput.text.toString().toIntOrNull() ?: 0).coerceAtLeast(0)
            val result = MapTileRenderer.render(mapFile, dataDir, startCellX = x, startCellY = y)
            preview.setImageBitmap(result.bitmap)
            status.text = result.summary
        } catch (e: Exception) {
            status.text = "地图加载失败：" + e.message
            preview.setImageDrawable(null)
        }
    }
}
