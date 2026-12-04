package com.dongyi.manhuang

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import org.json.JSONObject
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * First playable flow harness: server/realm selection -> character selection -> map entry.
 * It uses local 10th-anniversary client assets and existing MAP/WIL decoders.
 */
class GameFlowActivity : Activity() {
    private val rootDir = File("/storage/emulated/0/mir2")
    private val assetDataDir get() = File(rootDir, "Data")
    private val mapDir get() = File(rootDir, "Map")
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var page: LinearLayout
    private var mapFiles: List<File> = emptyList()
    private var mapIndex = 0
    private var cellX = 0
    private var cellY = 0
    private var facing = 0
    private var gender = 0
    private var characterBitmap: Bitmap? = null
    private var mapBitmap: Bitmap? = null
    private var sceneImage: ImageView? = null
    private var sceneStatus: TextView? = null
    private var rendering = false
    private var movementX = 0
    private var movementY = 0
    private var gateFrame = 0
    private var gameConnection: NativeGameConnection? = null
    private var connectionStatus: TextView? = null
    @Volatile private var serverState: String = "尚未连接"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mapFiles = mapDir.walkTopDown().filter { it.isFile && it.extension.equals("map", true) }.sortedBy { it.name }.toList()
        showRealmSelect()
    }

    private fun basePage(title: String, subtitle: String): LinearLayout {
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(18, 18, 18, 18)
        }
        page.addView(TextView(this).apply { text = title; textSize = 23f; gravity = Gravity.CENTER })
        page.addView(TextView(this).apply { text = subtitle; textSize = 13f; gravity = Gravity.CENTER; setPadding(0, 8, 0, 16) })
        return page
    }

    private fun install(view: View) { setContentView(view) }

    private fun showRealmSelect() {
        val p = basePage("东夷蛮荒 · 选择服务器", "本阶段先验证本地客户端进入流程；网络登录暂不作为阻塞项。")
        val address = EditText(this).apply { setSingleLine(); setText("127.0.0.1:7000"); hint = "服务器 IP:端口" }
        p.addView(TextView(this).apply { text = "本地服务器 WebSocket 地址"; textSize = 14f })
        address.setText("ws://127.0.0.1:8080/ws")
        p.addView(address, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, -2))
        connectionStatus = TextView(this).apply { text = "服务器：正在连接……"; textSize = 12f; setPadding(0, 8, 0, 8) }
        p.addView(connectionStatus)
        p.addView(Button(this).apply {
            text = "重新连接本地服务器"
            setOnClickListener { connectToServer(address.text.toString().trim()) }
        })
        p.addView(Button(this).apply {
            text = "进入角色选择"
            setOnClickListener { showCharacterSelect(address.text.toString()) }
        })
        p.addView(TextView(this).apply {
            text = "资源目录：" + rootDir.absolutePath + "\n发现地图文件：${mapFiles.size} 个"
            textSize = 12f; setPadding(0, 18, 0, 0)
        })
        install(p)
        connectToServer(address.text.toString().trim())
    }

    private fun connectToServer(address: String) {
        if (address.isBlank()) {
            serverState = "服务器地址为空"
            connectionStatus?.text = "服务器：$serverState"
            return
        }
        gameConnection?.close()
        serverState = "连接中：$address"
        connectionStatus?.text = "服务器：$serverState"
        gameConnection = NativeGameConnection(object : NativeGameConnection.Listener {
            override fun onOpen() {
                runOnUiThread {
                    serverState = "WebSocket 已连接，等待 pong"
                    connectionStatus?.text = "服务器：$serverState"
                    if (gameConnection?.send("ping") != true) {
                        serverState = "已连接，但 ping 发送失败"
                        connectionStatus?.text = "服务器：$serverState"
                    }
                }
            }
            override fun onMessage(text: String) {
                runOnUiThread {
                    val type = try { JSONObject(text).optString("type") } catch (_: Exception) { "" }
                    serverState = if (type.equals("pong", true)) "服务器在线 · pong 已确认" else "已连接 · 收到服务端消息"
                    connectionStatus?.text = "服务器：$serverState"
                }
            }
            override fun onClosed(reason: String) {
                runOnUiThread { serverState = "连接关闭：$reason"; connectionStatus?.text = "服务器：$serverState" }
            }
            override fun onFailure(error: String) {
                runOnUiThread { serverState = "连接失败：$error"; connectionStatus?.text = "服务器：$serverState" }
            }
        }).also { it.connect(address) }
    }

    private fun showCharacterSelect(server: String) {
        val p = basePage("选择角色", "服务器：$server\n先用一个角色模型验证角色选择到地图的完整链路。")
        val portrait = ImageView(this).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER }
        p.addView(portrait, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 250))
        val info = TextView(this).apply { text = "正在读取 Hum.wil 站立帧……"; textSize = 13f; gravity = Gravity.CENTER }
        p.addView(info)
        val options = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        options.addView(Button(this@GameFlowActivity).apply {
            text = "男角色"; setOnClickListener { gender = 0; loadPortrait(portrait, info) }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        options.addView(Button(this@GameFlowActivity).apply {
            text = "女角色"; setOnClickListener { gender = 1; loadPortrait(portrait, info) }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        p.addView(options)
        p.addView(Button(this).apply { text = "创建/进入此角色"; setOnClickListener { showGateThenGame() } })
        p.addView(Button(this).apply { text = "返回选区"; setOnClickListener { showRealmSelect() } })
        install(p)
        loadPortrait(portrait, info)
    }

    private fun loadPortrait(target: ImageView, info: TextView) {
        thread {
            try {
                val pair = findPair("Hum")
                WilLibrary(pair.first, pair.second).use { lib ->
                    val index = CharacterAnimationSpec.frameIndex(CharacterAnimationSpec.actions[0], 0, 0, gender)
                    val bitmap = lib.decode(index).first
                    runOnUiThread {
                        characterBitmap?.takeUnless { it.isRecycled }?.recycle()
                        characterBitmap = bitmap
                        target.setImageBitmap(bitmap)
                        info.text = "角色模型：Hum.wil · 站立 · 性别/序列偏移 $gender · 帧 $index"
                    }
                }
            } catch (e: Exception) { runOnUiThread { info.text = "角色读取失败：" + e.message } }
        }
    }

    private fun showGateThenGame() {
        // A timed transition screen is used until the exact 10-frame gate resource mapping is confirmed.
        gateFrame = 0
        val p = basePage("正在进入游戏", "角色已选定，正在准备地图资源……")
        val progress = TextView(this).apply { textSize = 17f; gravity = Gravity.CENTER }
        p.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 220))
        install(p)
        val runnable = object : Runnable {
            override fun run() {
                progress.text = "场景载入  ${gateFrame + 1}/10"
                gateFrame++
                if (gateFrame < 10) mainHandler.postDelayed(this, 120L) else showGameScene()
            }
        }
        mainHandler.post(runnable)
    }

    private fun showGameScene() {
        val p = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(8, 8, 8, 8) }
        p.addView(TextView(this).apply { text = "比奇地图 · 游戏流程验证"; textSize = 18f })
        sceneStatus = TextView(this).apply { textSize = 11f; text = "服务器：$serverState\n正在加载地图……"; setPadding(2, 4, 2, 4) }
        p.addView(sceneStatus)
        sceneImage = ImageView(this).apply {
            adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(25, 29, 27))
        }
        p.addView(sceneImage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val joystick = JoystickView()
        bottom.addView(joystick, LinearLayout.LayoutParams(150, 150))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        actions.addView(Button(this@GameFlowActivity).apply {
            text = "攻击"; setOnClickListener { facing = (facing + 1) % 8; sceneStatus?.text = "攻击动作入口已触发（战斗逻辑待接入）" }
        })
        actions.addView(Button(this@GameFlowActivity).apply {
            text = "返回角色"; setOnClickListener { showCharacterSelect("本地流程") }
        })
        bottom.addView(actions, LinearLayout.LayoutParams(0, -2, 1f))
        p.addView(bottom)
        install(p)
        renderScene()
    }

    private inner class JoystickView : View(this@GameFlowActivity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var cx = 0f
        private var cy = 0f
        private var knobX = 0f
        private var knobY = 0f
        private var active = false
        private val tick = object : Runnable {
            override fun run() {
                if (!active) return
                val dx = knobX - cx
                val dy = knobY - cy
                if (abs(dx) + abs(dy) > 18f) {
                    movementX = if (abs(dx) > 18f) if (dx > 0) 1 else -1 else 0
                    movementY = if (abs(dy) > 18f) if (dy > 0) 1 else -1 else 0
                    if (movementX != 0 || movementY != 0) {
                        cellX = (cellX + movementX).coerceAtLeast(0)
                        cellY = (cellY + movementY).coerceAtLeast(0)
                        if (movementX != 0) facing = if (movementX > 0) 2 else 6
                        else facing = if (movementY > 0) 4 else 0
                        renderScene()
                    }
                }
                postDelayed(this, 240L)
            }
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            cx = width / 2f; cy = height / 2f
            if (!active) { knobX = cx; knobY = cy }
            paint.color = 0x55333333
            canvas.drawCircle(cx, cy, width.coerceAtMost(height) * .46f, paint)
            paint.color = 0xff9b8b69.toInt()
            canvas.drawCircle(knobX, knobY, width.coerceAtMost(height) * .17f, paint)
        }
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    active = true
                    val dx = event.x - width / 2f; val dy = event.y - height / 2f
                    val limit = width.coerceAtMost(height) * .30f
                    val length = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
                    val scale = minOf(1f, limit / length)
                    knobX = width / 2f + dx * scale; knobY = height / 2f + dy * scale
                    if (event.action == MotionEvent.ACTION_DOWN) post(tick)
                    invalidate(); return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    active = false; removeCallbacks(tick); knobX = width / 2f; knobY = height / 2f; invalidate(); return true
                }
            }
            return true
        }
    }

    private fun renderScene() {
        if (rendering || mapFiles.isEmpty()) return
        rendering = true
        val mapFile = mapFiles[mapIndex.coerceIn(mapFiles.indices)]
        val x = cellX; val y = cellY
        thread {
            try {
                val result = MapTileRenderer.render(mapFile, assetDataDir, startCellX = x, startCellY = y)
                val character = decodeCurrentCharacter()
                runOnUiThread {
                    mapBitmap?.takeUnless { it.isRecycled }?.recycle()
                    mapBitmap = result.bitmap
                    val base = result.bitmap.copy(Bitmap.Config.ARGB_8888, true)
                    val canvas = Canvas(base)
                    character?.let {
                        val left = (base.width - it.width) / 2f
                        val top = (base.height - it.height) / 2f
                        canvas.drawBitmap(it, left, top, Paint(Paint.FILTER_BITMAP_FLAG))
                        it.recycle()
                    }
                    sceneImage?.setImageBitmap(base)
                    sceneStatus?.text = "${mapFile.name} · 单元 ${x},${y} · 方向 $facing\n${result.summary.lines().take(4).joinToString("\n")}"
                    sceneStatus?.text = "服务器：$serverState\n${mapFile.name} · 单元 ${x},${y} · 方向 $facing\n${result.summary.lines().take(4).joinToString("\n")}"
                    rendering = false
                }
            } catch (e: Exception) {
                runOnUiThread { sceneStatus?.text = "场景渲染失败：" + e.message; rendering = false }
            }
        }
    }

    private fun decodeCurrentCharacter(): Bitmap? = try {
        val pair = findPair("Hum")
        WilLibrary(pair.first, pair.second).use { lib ->
            val action = CharacterAnimationSpec.actions[0]
            val index = CharacterAnimationSpec.frameIndex(action, facing, 0, gender)
            lib.decode(index).first
        }
    } catch (_: Exception) { null }

    private fun findPair(base: String): Pair<File, File> {
        val files = assetDataDir.walkTopDown().filter { it.isFile && it.nameWithoutExtension.equals(base, true) }.toList()
        val wil = files.firstOrNull { it.extension.equals("wil", true) } ?: error("缺少 $base.wil")
        val wix = files.firstOrNull { it.extension.equals("wix", true) } ?: error("缺少 $base.wix")
        return wil to wix
    }

    override fun onDestroy() {
        gameConnection?.close()
        gameConnection = null
        mainHandler.removeCallbacksAndMessages(null)
        mapBitmap?.takeUnless { it.isRecycled }?.recycle()
        characterBitmap?.takeUnless { it.isRecycled }?.recycle()
        super.onDestroy()
    }
}
