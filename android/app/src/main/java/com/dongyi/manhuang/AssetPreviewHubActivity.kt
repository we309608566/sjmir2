package com.dongyi.manhuang

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import java.io.File

/** Eight-category browser for original local WIL/WIX resource sets. */
class AssetPreviewHubActivity : Activity() {
    private data class Category(val title: String, val prefixes: List<String>, val note: String)
    private data class PairFile(val base: String, val wil: File, val wix: File)
    private val categories = listOf(
        Category("1. 人物动作", listOf("Hum", "Hair", "Weapon"), "人物身体、头发、武器帧。"),
        Category("2. 怪物素材", listOf("Mon"), "怪物各组帧；检查方向、动作和透明边缘。"),
        Category("3. NPC 素材", listOf("NPC"), "NPC 站立与动作帧。"),
        Category("4. 地图地砖", listOf("Tiles", "SmTiles"), "地面大图块与中层小图块。"),
        Category("5. 地图物件", listOf("Objects"), "前景建筑、树木、石块和遮挡对象。"),
        Category("6. 道具素材", listOf("Items", "Item"), "物品图标和地面物品图。"),
        Category("7. 特效素材", listOf("Magic", "Effect", "Eff", "Skill"), "法术、技能和动画特效。"),
        Category("8. UI 素材", listOf("Prguse", "Interface", "UI"), "界面按钮、面板和图标。")
    )
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var categorySpinner: Spinner
    private lateinit var fileSpinner: Spinner
    private lateinit var frameInput: EditText
    private lateinit var status: TextView
    private lateinit var image: ImageView
    private var pairs: List<PairFile> = emptyList()
    private var previewBitmap: Bitmap? = null
    private var playing = false
    private var currentFrame = 0
    private var generation = 0
    private val rootDir get() = File("/storage/emulated/0/mir2/Data")
    private val tick = object : Runnable {
        override fun run() {
            if (!playing) return
            showFrame(findNextValid(currentFrame + 1, 1))
            handler.postDelayed(this, 220L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(14, 14, 14, 18) }
        page.addView(TextView(this).apply { text = "八类原版素材预览"; textSize = 22f })
        page.addView(TextView(this).apply {
            text = "统一测试入口 · 读取 /storage/emulated/0/mir2/Data 中真实 WIL/WIX 文件。先选类别，再选资源文件和帧序号。"
            textSize = 13f; setPadding(0, 6, 0, 10)
        })
        page.addView(label("素材类别"))
        categorySpinner = Spinner(this).apply { adapter = makeAdapter(categories.map { it.title }) }
        page.addView(categorySpinner)
        page.addView(label("资源文件"))
        fileSpinner = Spinner(this)
        page.addView(fileSpinner)
        page.addView(Button(this).apply { text = "按类别扫描本地资源"; setOnClickListener { stopPlayback(); scanCategory() } })
        frameInput = EditText(this).apply {
            setSingleLine(true); inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText("0"); hint = "WIL 帧序号"
        }
        page.addView(label("帧序号")); page.addView(frameInput)
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(Button(this@AssetPreviewHubActivity).apply {
            text = "上一有效帧"; setOnClickListener { stopPlayback(); showFrame(findNextValid(readFrame() - 1, -1)) }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        controls.addView(Button(this@AssetPreviewHubActivity).apply {
            text = "显示帧"; setOnClickListener { stopPlayback(); showFrame(readFrame()) }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        controls.addView(Button(this@AssetPreviewHubActivity).apply {
            text = "下一有效帧"; setOnClickListener { stopPlayback(); showFrame(findNextValid(readFrame() + 1, 1)) }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        page.addView(controls)
        page.addView(Button(this).apply {
            text = "自动播放 / 停止"
            setOnClickListener { if (playing) stopPlayback() else { playing = true; handler.removeCallbacks(tick); tick.run() } }
        })
        status = TextView(this).apply { text = "请选择素材类别并扫描。"; textSize = 12f; setTextIsSelectable(true); setPadding(2, 8, 2, 8) }
        page.addView(status)
        image = ImageView(this).apply {
            adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(42, 44, 48)); contentDescription = "传奇原版素材帧"
        }
        page.addView(image, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 360))
        page.addView(Button(this).apply { text = "返回资源主界面"; setOnClickListener { finish() } })
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(page, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        categorySpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                stopPlayback(); pairs = emptyList(); fileSpinner.adapter = makeAdapter(emptyList())
                status.text = categories[position].note + "\n点击“按类别扫描本地资源”。"
            }
        }
        scanCategory()
    }

    private fun label(s: String) = TextView(this).apply { text = s; textSize = 13f; setPadding(0, 5, 0, 1) }
    private fun makeAdapter(items: List<String>) = ArrayAdapter(this, android.R.layout.simple_spinner_item, items).also {
        it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
    }
    private fun readFrame() = frameInput.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0

    private fun scanCategory() {
        status.text = "正在扫描 Data 目录……"
        Thread {
            try {
                val category = categories[categorySpinner.selectedItemPosition.coerceIn(categories.indices)]
                val allWil = rootDir.walkTopDown().filter { it.isFile && it.extension.equals("wil", true) }.toList()
                val found = allWil.mapNotNull { wil ->
                    val wix = File(wil.parentFile, wil.nameWithoutExtension + ".wix")
                    if (!wix.isFile) return@mapNotNull null
                    val base = wil.nameWithoutExtension
                    if (category.prefixes.any { base.startsWith(it, true) }) PairFile(base, wil, wix) else null
                }.sortedBy { it.base.lowercase() }
                runOnUiThread {
                    pairs = found
                    fileSpinner.adapter = makeAdapter(found.map { it.base })
                    status.text = category.note + "\n找到 ${found.size} 组 WIL/WIX。"
                    if (found.isEmpty()) status.append("\n未匹配到默认命名前缀；请检查十周年客户端实际文件名。")
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "扫描失败：${e.javaClass.simpleName}: ${e.message}" }
            }
        }.start()
    }

    private fun selectedPair(): PairFile? = pairs.getOrNull(fileSpinner.selectedItemPosition)

    private fun findNextValid(start: Int, direction: Int): Int {
        val pair = selectedPair() ?: return -1
        return try {
            WilLibrary(pair.wil, pair.wix).use { lib ->
                if (lib.indexEntryCount == 0) return@use -1
                var i = start.coerceIn(0, lib.indexEntryCount - 1)
                repeat(lib.indexEntryCount) {
                    if (lib.hasImage(i)) {
                        try { lib.frameInfo(i); return@use i } catch (_: Exception) { }
                    }
                    i += direction
                    if (i !in 0 until lib.indexEntryCount) i = if (direction > 0) 0 else lib.indexEntryCount - 1
                }
                -1
            }
        } catch (_: Exception) { -1 }
    }

    private fun showFrame(index: Int) {
        val pair = selectedPair()
        if (pair == null) { status.text = "当前类别没有可用 WIL/WIX 配对文件。"; return }
        if (index < 0) { status.text = "没有找到有效帧；请检查文件或帧索引。"; return }
        val request = ++generation
        currentFrame = index
        frameInput.setText(index.toString())
        status.text = "正在读取 ${pair.base} 第 $index 帧……"
        Thread {
            try {
                WilLibrary(pair.wil, pair.wix).use { lib ->
                    require(index < lib.indexEntryCount) { "帧索引越界：总数 ${lib.indexEntryCount}" }
                    require(lib.hasImage(index)) { "该帧为空索引" }
                    val (bitmap, info) = lib.decode(index)
                    val count = lib.indexEntryCount
                    runOnUiThread {
                        if (request != generation || isFinishing) bitmap.recycle() else {
                            previewBitmap?.takeUnless { it.isRecycled }?.recycle()
                            previewBitmap = bitmap
                            image.setImageBitmap(bitmap)
                            status.text = "${pair.base}.wil · 帧 $index / ${count - 1}\n${info.width}×${info.height} · 绘制偏移 ${info.drawX},${info.drawY}\n类别：${categories[categorySpinner.selectedItemPosition].title}"
                        }
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { if (request == generation) status.text = "读取失败：${e.javaClass.simpleName}: ${e.message}" }
            }
        }.start()
    }

    private fun stopPlayback() { playing = false; handler.removeCallbacks(tick) }
    override fun onDestroy() {
        stopPlayback(); generation++
        previewBitmap?.takeUnless { it.isRecycled }?.recycle(); previewBitmap = null
        super.onDestroy()
    }
}
