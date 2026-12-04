package com.dongyi.manhuang

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.concurrent.thread

/**
 * Phase-one native client flow for the JootM2 JSON/WebSocket server.
 * Server messages, not local button timers, authorize every network transition.
 */
class GameFlowActivity : Activity() {
    private val rootDir = File("/storage/emulated/0/mir2")
    private val resourceDataDir get() = File(rootDir, "Data")
    private val mapDir get() = File(rootDir, "Map")
    private val main = Handler(Looper.getMainLooper())
    private var connection: NativeGameConnection? = null
    private var serverReady = false
    private var gateFinished = false
    private var characterList: List<JSONObject> = emptyList()
    private var selectedCharacter: JSONObject? = null
    private var pendingNoticeName: String? = null
    private var currentPlayer: JSONObject? = null
    private var currentMap: JSONObject? = null
    private var currentPage: View? = null
    private var connectionLabel: TextView? = null
    private var gateOverlay: ImageView? = null
    private var gateFrames: List<Bitmap> = emptyList()
    private var gateIndex = 0
    private var mapBitmap: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        applyImmersiveMode()
        showServerSelect()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveMode()
    }

    @Suppress("DEPRECATION")
    private fun applyImmersiveMode() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
    }

    private fun basePage(title: String, subtitle: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(20, 16, 20, 16)
            setBackgroundColor(Color.rgb(20, 18, 16))
            addView(TextView(this@GameFlowActivity).apply {
                text = title
                textSize = 24f
                setTextColor(Color.rgb(235, 222, 190))
                gravity = Gravity.CENTER
            })
            addView(TextView(this@GameFlowActivity).apply {
                text = subtitle
                textSize = 13f
                setTextColor(Color.LTGRAY)
                gravity = Gravity.CENTER
                setPadding(0, 8, 0, 16)
            })
        }

    private fun install(view: View) {
        currentPage = view
        setContentView(view)
    }

    private fun status(text: String) {
        runOnUiThread { connectionLabel?.text = text }
    }

    private fun showServerSelect() {
        val p = basePage("东夷蛮荒 · 选择服务器", "连接本机或局域网中的 JootM2 服务端")
        val address = EditText(this).apply {
            setSingleLine(true)
            setText("ws://127.0.0.1:8080/ws")
            hint = "WebSocket 地址"
        }
        p.addView(address, LinearLayout.LayoutParams(320, ViewGroup.LayoutParams.WRAP_CONTENT))
        connectionLabel = TextView(this).apply {
            text = "服务器：尚未连接"
            setTextColor(Color.LTGRAY)
            textSize = 13f
            setPadding(0, 10, 0, 10)
        }
        p.addView(connectionLabel)
        p.addView(Button(this).apply {
            text = "连接服务器"
            setOnClickListener { connect(address.text.toString().trim()) }
        })
        p.addView(Button(this).apply {
            text = "进入登录"
            setOnClickListener {
                if (serverReady) showLogin()
                else status("请先连接服务器，并等待 pong 响应")
            }
        })
        install(p)
        connect(address.text.toString())
    }

    private fun connect(url: String) {
        if (url.isBlank()) {
            status("服务器地址为空")
            return
        }
        serverReady = false
        connection?.close()
        status("服务器：连接中 $url")
        connection = NativeGameConnection(object : NativeGameConnection.Listener {
            override fun onOpen() {
                runOnUiThread {
                    status("WebSocket 已连接，正在验证服务端响应……")
                    connection?.send("ping")
                }
            }

            override fun onMessage(text: String) {
                val msg = try { JSONObject(text) } catch (_: Exception) { return }
                handleServerMessage(msg)
            }

            override fun onClosed(reason: String) {
                serverReady = false
                status("服务器连接关闭：$reason")
            }

            override fun onFailure(error: String) {
                serverReady = false
                status("服务器连接失败：$error")
            }
        }).also { it.connect(url) }
    }

    private fun send(type: String, payload: JSONObject = JSONObject()): Boolean {
        val ok = connection?.send(type, payload) == true
        if (!ok) status("消息发送失败：$type（连接未就绪）")
        return ok
    }

    private fun handleServerMessage(msg: JSONObject) {
        when (msg.optString("type")) {
            "pong" -> {
                serverReady = true
                status("服务器通信正常 · pong 已确认")
            }
            "loginResult" -> runOnUiThread {
                if (msg.optBoolean("ok")) {
                    startGateAndLoadCharacters()
                } else {
                    showLogin(msg.optString("error", "登录失败"))
                }
            }
            "registerResult" -> runOnUiThread {
                if (msg.optBoolean("ok")) {
                    showLogin("注册成功，请登录")
                } else {
                    showRegister(msg.optString("error", "注册失败"))
                }
            }
            "characterList" -> {
                val array = msg.optJSONArray("characters") ?: JSONArray()
                val list = ArrayList<JSONObject>()
                for (i in 0 until array.length()) {
                    array.optJSONObject(i)?.let { list.add(it) }
                }
                characterList = list
                runOnUiThread {
                    if (gateFinished) showCharacterSelect()
                }
            }
            "createCharacterResult" -> runOnUiThread {
                if (msg.optBoolean("ok")) {
                    status("角色创建成功，正在刷新角色列表")
                    send("listCharacters")
                } else {
                    showCharacterSelect(msg.optString("error", "角色创建失败"))
                }
            }
            "enterGameResult" -> if (!msg.optBoolean("ok")) {
                runOnUiThread { showCharacterSelect(msg.optString("error", "进入游戏失败")) }
            }
            "notice" -> runOnUiThread {
                val lines = msg.optJSONArray("lines") ?: JSONArray()
                showNotice(lines)
            }
            "enterGame" -> runOnUiThread { enterGameScene(msg) }
        }
    }

    private fun showLogin(message: String? = null) {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        install(root)
        loadFrameAsync("ChrSel", 22) { bg ->
            if (currentPage !== root) return@loadFrameAsync
            addImage(root, bg, FrameLayout.LayoutParams(-1, -1))
            loadFrameAsync("Prguse", 60) { panel ->
                if (currentPage !== root) return@loadFrameAsync
                root.post {
                    if (currentPage !== root || root.width <= 0 || root.height <= 0) return@post
                    val scale = minOf(root.width * 0.34f / panel.width, root.height * 0.78f / panel.height)
                    val panelWidth = (panel.width * scale).toInt().coerceAtLeast(1)
                    val panelHeight = (panel.height * scale).toInt().coerceAtLeast(1)
                    val panelBox = FrameLayout(this)
                    panelBox.addView(ImageView(this).apply {
                        setImageBitmap(panel)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }, FrameLayout.LayoutParams(panelWidth, panelHeight))

                    val account = EditText(this).apply {
                        hint = "账号"
                        setSingleLine(true)
                        setTextColor(Color.WHITE)
                        setHintTextColor(Color.LTGRAY)
                        setBackgroundColor(0xff171717.toInt())
                    }
                    val password = EditText(this).apply {
                        hint = "密码"
                        setSingleLine(true)
                        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                        setTextColor(Color.WHITE)
                        setHintTextColor(Color.LTGRAY)
                        setBackgroundColor(0xff171717.toInt())
                    }
                    val sx = panel.width / 296f * scale
                    val sy = panel.height / 254f * scale
                    fun addField(v: View, x: Int, y: Int) {
                        val lp = FrameLayout.LayoutParams((137 * sx).toInt().coerceAtLeast(1), (26 * sy).toInt().coerceAtLeast(1))
                        lp.leftMargin = (x * sx).toInt()
                        lp.topMargin = (y * sy).toInt()
                        panelBox.addView(v, lp)
                    }
                    addField(account, 98, 86)
                    addField(password, 98, 118)

                    val login = Button(this).apply {
                        text = "登录"
                        setOnClickListener {
                            val payload = JSONObject()
                                .put("username", account.text.toString().trim())
                                .put("password", password.text.toString())
                            if (payload.optString("username").isBlank() || payload.optString("password").isBlank()) {
                                status("请输入账号和密码")
                            } else send("login", payload)
                        }
                    }
                    val register = Button(this).apply {
                        text = "注册"
                        setOnClickListener { showRegister() }
                    }
                    val buttons = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        addView(login, LinearLayout.LayoutParams(0, (44 * scale).toInt().coerceAtLeast(1), 1f))
                        addView(register, LinearLayout.LayoutParams(0, (44 * scale).toInt().coerceAtLeast(1), 1f))
                    }
                    val buttonLp = FrameLayout.LayoutParams((240 * sx).toInt().coerceAtLeast(1), (44 * scale).toInt().coerceAtLeast(1))
                    buttonLp.leftMargin = (28 * sx).toInt()
                    buttonLp.topMargin = (184 * sy).toInt()
                    panelBox.addView(buttons, buttonLp)
                    root.addView(panelBox, FrameLayout.LayoutParams(panelWidth, panelHeight, Gravity.CENTER))
                    if (message != null) status(message)
                }
            }
        }
    }

    private fun showRegister(message: String? = null) {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        install(root)
        loadFrameAsync("ChrSel", 22) { bg ->
            if (currentPage !== root) return@loadFrameAsync
            addImage(root, bg, FrameLayout.LayoutParams(-1, -1))
            loadFrameAsync("Prguse", 63) { panel ->
                if (currentPage !== root) return@loadFrameAsync
                root.post {
                    if (currentPage !== root || root.width <= 0 || root.height <= 0) return@post
                    val scale = minOf(root.width * 0.42f / panel.width, root.height * 0.86f / panel.height)
                    val panelWidth = (panel.width * scale).toInt().coerceAtLeast(1)
                    val panelHeight = (panel.height * scale).toInt().coerceAtLeast(1)
                    val box = FrameLayout(this)
                    box.addView(ImageView(this).apply {
                        setImageBitmap(panel)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }, FrameLayout.LayoutParams(panelWidth, panelHeight))

                    val user = EditText(this).apply { hint = "账号"; setSingleLine(); setTextColor(Color.WHITE) }
                    val pass = EditText(this).apply {
                        hint = "密码"; setSingleLine()
                        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                        setTextColor(Color.WHITE)
                    }
                    val confirm = EditText(this).apply {
                        hint = "确认密码"; setSingleLine()
                        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                        setTextColor(Color.WHITE)
                    }
                    val sx = panel.width / 640f * scale
                    val sy = panel.height / 473f * scale
                    fun field(v: View, y: Int) {
                        val lp = FrameLayout.LayoutParams((150 * sx).toInt().coerceAtLeast(1), (28 * sy).toInt().coerceAtLeast(1))
                        lp.leftMargin = (161 * sx).toInt()
                        lp.topMargin = ((116 + y) * sy).toInt()
                        box.addView(v, lp)
                    }
                    field(user, 0)
                    field(pass, 21)
                    field(confirm, 42)
                    val buttons = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        addView(Button(this@GameFlowActivity).apply {
                            text = "提交注册"
                            setOnClickListener {
                                if (pass.text.toString() != confirm.text.toString()) {
                                    status("两次密码不一致")
                                } else {
                                    send("register", JSONObject()
                                        .put("username", user.text.toString().trim())
                                        .put("password", pass.text.toString()))
                                }
                            }
                        }, LinearLayout.LayoutParams(0, (46 * scale).toInt().coerceAtLeast(1), 1f))
                        addView(Button(this@GameFlowActivity).apply {
                            text = "返回登录"
                            setOnClickListener { showLogin() }
                        }, LinearLayout.LayoutParams(0, (46 * scale).toInt().coerceAtLeast(1), 1f))
                    }
                    val lp = FrameLayout.LayoutParams((300 * sx).toInt().coerceAtLeast(1), (46 * scale).toInt().coerceAtLeast(1))
                    lp.leftMargin = (160 * sx).toInt()
                    lp.topMargin = (405 * sy).toInt()
                    box.addView(buttons, lp)
                    root.addView(box, FrameLayout.LayoutParams(panelWidth, panelHeight, Gravity.CENTER))
                    if (message != null) status(message)
                }
            }
        }
    }

    private fun startGateAndLoadCharacters() {
        gateFinished = false
        status("登录成功，正在播放原始石门动画")
        send("listCharacters")
        thread {
            try {
                val frames = (23..32).map { index ->
                    decodeFrame("ChrSel", index)
                }
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    gateFrames = frames
                    playGateFrame(0)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status("石门动画素材读取失败：${e.message}")
                }
            }
        }
    }

    private fun playGateFrame(index: Int) {
        if (index >= gateFrames.size) {
            gateFinished = true
            if (characterList.isNotEmpty() || connection != null) showCharacterSelect()
            return
        }
        gateIndex = index
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        install(root)
        val bg = try { decodeFrame("ChrSel", 22) } catch (_: Exception) { null }
        if (bg != null) addImage(root, bg, FrameLayout.LayoutParams(-1, -1))
        val frame = gateFrames[index]
        gateOverlay = ImageView(this).apply { setImageBitmap(frame); scaleType = ImageView.ScaleType.FIT_CENTER }
        root.addView(gateOverlay, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        main.postDelayed({ playGateFrame(index + 1) }, 300L)
    }

    private fun showCharacterSelect(message: String? = null) {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        install(root)
        loadFrameAsync("Prguse", 65) { bg ->
            if (currentPage !== root) return@loadFrameAsync
            addImage(root, bg, FrameLayout.LayoutParams(-1, -1))
            val panel = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(16, 12, 16, 12)
                setBackgroundColor(0xaa17130f.toInt())
            }
            val title = TextView(this).apply {
                text = "角色选择"
                textSize = 20f
                setTextColor(Color.WHITE)
            }
            panel.addView(title)
            val portrait = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            panel.addView(portrait, LinearLayout.LayoutParams(220, 170))
            val info = TextView(this).apply {
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                textSize = 14f
            }
            panel.addView(info)
            val choices = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            characterList.forEachIndexed { index, character ->
                choices.addView(Button(this@GameFlowActivity).apply {
                    text = character.optString("name")
                    setOnClickListener {
                        selectedCharacter = character
                        renderCharacter(character, portrait, info)
                    }
                }, LinearLayout.LayoutParams(0, 44, 1f))
            }
            panel.addView(choices)
            val createName = EditText(this).apply {
                hint = "新角色名称"
                setSingleLine()
                setTextColor(Color.WHITE)
            }
            panel.addView(createName, LinearLayout.LayoutParams(240, 44))
            val create = Button(this).apply {
                text = "创建角色（战士）"
                setOnClickListener {
                    val name = createName.text.toString().trim()
                    if (name.isEmpty()) status("请输入角色名称")
                    else send("createCharacter", JSONObject().put("name", name).put("job", 0).put("sex", 0).put("hair", 0))
                }
            }
            panel.addView(create)
            val enter = Button(this).apply {
                text = "进入游戏"
                setOnClickListener {
                    val character = selectedCharacter
                    if (character == null) status("请先选择角色或创建角色")
                    else {
                        pendingNoticeName = character.optString("name")
                        send("enterGame", JSONObject().put("name", pendingNoticeName))
                    }
                }
            }
            panel.addView(enter)
            root.addView(panel, FrameLayout.LayoutParams(340, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            if (selectedCharacter == null && characterList.isNotEmpty()) selectedCharacter = characterList.first()
            selectedCharacter?.let { renderCharacter(it, portrait, info) }
            if (message != null) status(message)
        }
    }

    private fun renderCharacter(character: JSONObject, image: ImageView, info: TextView) {
        val job = character.optInt("job", 0).coerceIn(0, 2)
        val sex = character.optInt("sex", 0).coerceIn(0, 1)
        val index = 40 + job * 40 + sex * 120
        loadFrameAsync("ChrSel", index) { bitmap ->
            image.setImageBitmap(bitmap)
            info.text = "${character.optString("name")} · 等级 ${character.optInt("level", 1)}"
        }
    }

    private fun showNotice(lines: JSONArray) {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        install(root)
        loadFrameAsync("Prguse", 380) { board ->
            if (currentPage !== root) return@loadFrameAsync
            val box = FrameLayout(this)
            box.addView(ImageView(this).apply {
                setImageBitmap(board)
                scaleType = ImageView.ScaleType.FIT_XY
            }, FrameLayout.LayoutParams(board.width, board.height))
            val text = TextView(this).apply {
                val values = (0 until lines.length()).mapNotNull { lines.optString(it, null) }
                text = values.joinToString("\n")
                textSize = 13f
                setTextColor(0xfff0e6c8.toInt())
                setPadding(8, 8, 8, 8)
            }
            box.addView(text, FrameLayout.LayoutParams(210, 260).apply {
                leftMargin = 23
                topMargin = 20
            })
            loadFrameAsync("Prguse", 361) { button ->
                val confirm = ImageView(this).apply {
                    setImageBitmap(button)
                    isClickable = true
                    setOnClickListener {
                        val name = pendingNoticeName
                        if (!name.isNullOrBlank()) send("noticeOk", JSONObject().put("name", name))
                    }
                }
                box.addView(confirm, FrameLayout.LayoutParams(button.width, button.height).apply {
                    leftMargin = 90
                    topMargin = 305
                })
            }
            root.addView(box, FrameLayout.LayoutParams(board.width, board.height, Gravity.CENTER))
        }
    }

    private fun enterGameScene(snapshot: JSONObject) {
        currentPlayer = snapshot.optJSONObject("player")
        currentMap = snapshot.optJSONObject("map")
        val player = currentPlayer ?: run {
            status("服务端进入游戏响应缺少 player 数据")
            return
        }
        val mapInfo = currentMap ?: run {
            status("服务端进入游戏响应缺少 map 数据")
            return
        }
        val mapName = mapInfo.optString("name")
        val mapFile = mapDir.walkTopDown().firstOrNull {
            it.isFile && it.extension.equals("map", true) &&
                it.nameWithoutExtension.equals(mapName, true)
        }
        if (mapFile == null) {
            status("已收到服务端进入游戏数据，但本地找不到地图：$mapName.map")
            return
        }
        status("服务端已确认进入游戏，正在渲染原始地图：$mapName")
        thread {
            try {
                val x = player.optInt("x", 0)
                val y = player.optInt("y", 0)
                val rendered = MapTileRenderer.render(mapFile, resourceDataDir, startCellX = x, startCellY = y)
                val sprite = decodeFrame("Hum", CharacterAnimationSpec.frameIndex(
                    CharacterAnimationSpec.actions[0], player.optInt("dir", 0).coerceIn(0, 7), 0,
                    player.optInt("sex", 0).coerceIn(0, 1)
                ))
                runOnUiThread {
                    mapBitmap?.takeUnless { it.isRecycled }?.recycle()
                    mapBitmap = rendered.bitmap
                    val output = rendered.bitmap.copy(Bitmap.Config.ARGB_8888, true)
                    val canvas = Canvas(output)
                    canvas.drawBitmap(sprite, (output.width - sprite.width) / 2f,
                        (output.height - sprite.height) / 2f, Paint(Paint.FILTER_BITMAP_FLAG))
                    sprite.recycle()
                    showGameMap(output, mapInfo.optString("title", mapName), x, y)
                }
            } catch (e: Exception) {
                runOnUiThread { status("地图或人物素材加载失败：${e.message}") }
            }
        }
    }

    private fun showGameMap(bitmap: Bitmap, title: String, x: Int, y: Int) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(8, 8, 8, 8)
        }
        root.addView(TextView(this).apply {
            text = "$title · $x:$y"
            setTextColor(Color.WHITE)
            textSize = 16f
        })
        root.addView(ImageView(this).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(TextView(this).apply {
            text = "第一阶段：服务端已确认登录、角色、公告和进入游戏；地图与人物来自本地十周年客户端资源。"
            setTextColor(Color.LTGRAY)
            textSize = 12f
        })
        install(root)
    }

    private fun loadFrameAsync(base: String, index: Int, callback: (Bitmap) -> Unit) {
        thread {
            try {
                val bitmap = decodeFrame(base, index)
                runOnUiThread {
                    if (!isFinishing) callback(bitmap)
                }
            } catch (e: Exception) {
                runOnUiThread { status("$base[$index] 资源读取失败：${e.message}") }
            }
        }
    }

    private fun decodeFrame(base: String, index: Int): Bitmap {
        val pair = findPair(base)
        return WilLibrary(pair.first, pair.second).use { library ->
            require(index in 0 until library.indexEntryCount) { "$base 索引越界：$index / ${library.indexEntryCount}" }
            require(library.hasImage(index)) { "$base[$index] 是空帧" }
            library.decode(index).first
        }
    }

    private fun addImage(root: FrameLayout, bitmap: Bitmap, params: FrameLayout.LayoutParams) {
        root.addView(ImageView(this).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_XY
        }, params)
    }

    private fun findPair(base: String): Pair<File, File> {
        val files = resourceDataDir.walkTopDown().filter {
            it.isFile && it.nameWithoutExtension.equals(base, true)
        }.toList()
        val wil = files.firstOrNull { it.extension.equals("wil", true) }
            ?: error("Data 中缺少 $base.wil")
        val wix = files.firstOrNull { it.extension.equals("wix", true) }
            ?: error("Data 中缺少 $base.wix")
        return wil to wix
    }

    override fun onDestroy() {
        connection?.close()
        connection = null
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
