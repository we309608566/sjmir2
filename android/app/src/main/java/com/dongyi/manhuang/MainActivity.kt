package com.dongyi.manhuang

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import java.io.File
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private var permissionRequestInFlight = false
    private var diagnosticsRendered = false
    private var gameConnection: NativeGameConnection? = null
    private lateinit var serverAddress: EditText
    private lateinit var connectionStatus: TextView
    private lateinit var connectionLog: TextView
    private lateinit var resourceScanReport: TextView
    private lateinit var wilPreviewImage: ImageView
    private lateinit var wilNameInput: EditText
    private lateinit var frameIndexInput: EditText
    private lateinit var frameStatus: TextView
    private lateinit var mapNameInput: EditText
    private lateinit var mapTileBaseInput: EditText
    private lateinit var mapSmallTileBaseInput: EditText
    private lateinit var mapStatus: TextView
    private lateinit var mapPreviewImage: ImageView
    private lateinit var characterWilInput: EditText
    private lateinit var characterDirectionInput: EditText
    private lateinit var characterGenderInput: EditText
    private lateinit var characterActionSpinner: Spinner
    private lateinit var characterPreviewImage: ImageView
    private lateinit var characterStatus: TextView
    private val characterPlaybackHandler = Handler(Looper.getMainLooper())
    @Volatile private var characterPlaybackRunning = false
    @Volatile private var characterPlaybackFrame = 0
    private var characterPlaybackRoot: File? = null
    private val previewHandler = Handler(Looper.getMainLooper())
    private val mapPlaybackHandler = Handler(Looper.getMainLooper())
    private var mapFiles: List<File> = emptyList()
    private var mapCurrentIndex = 0
    @Volatile private var mapPlaybackRunning = false
    @Volatile private var previewPlaying = false
    @Volatile private var previewFrameIndex = 0
    private var previewRoot: File? = null
    @Volatile private var cachedWilBase: String = ""
    @Volatile private var cachedWilPair: Pair<File, File>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        renderPermissionGate()
        if (!hasRequiredStorageAccess()) requestStorageAccess()
    }

    override fun onResume() {
        super.onResume()
        permissionRequestInFlight = false
        if (::root.isInitialized && hasRequiredStorageAccess() && !diagnosticsRendered) {
            renderResourceDiagnostics()
        }
    }

    override fun onDestroy() {
        stopFramePlayback()
        stopMapPlayback()
        stopCharacterPlayback()
        gameConnection?.close()
        gameConnection = null
        super.onDestroy()
    }

    private fun hasRequiredStorageAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }

    private fun requestStorageAccess() {
        if (permissionRequestInFlight) return
        permissionRequestInFlight = true
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startActivity(Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")
                ))
            } else {
                requestPermissions(
                    arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                    STORAGE_PERMISSION_REQUEST
                )
            }
        } catch (_: Exception) {
            permissionRequestInFlight = false
            renderPermissionGate("无法打开系统权限页面，请在应用设置中手动授予文件访问权限。")
        }
    }

    @Deprecated("Deprecated by Android; retained for compatibility with API 26-32.")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == STORAGE_PERMISSION_REQUEST) {
            permissionRequestInFlight = false
            if (hasRequiredStorageAccess()) renderResourceDiagnostics()
            else renderPermissionGate("尚未获得存储读取权限，无法检查 mir2 资源目录。")
        }
    }

    private fun renderPermissionGate(message: String? = null) {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 32, 28, 32)
        }
        root.addView(TextView(this).apply {
            text = "东夷蛮荒"
            textSize = 26f
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = message ?: "首次启动需要访问设备中的传奇客户端资源。请授予“管理所有文件”权限。"
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 20)
        })
        root.addView(Button(this).apply {
            text = "授予文件访问权限"
            setOnClickListener { requestStorageAccess() }
        })
        setContentView(root)
        if (hasRequiredStorageAccess()) renderResourceDiagnostics()
    }

    private fun renderResourceDiagnostics() {
        gameConnection?.close()
        val resourceRoot = File("/storage/emulated/0/mir2")
        val data = File(resourceRoot, "Data")
        val map = File(resourceRoot, "Map")
        val wav = File(resourceRoot, "Wav")
        val report = buildString {
            appendLine("文件访问权限：已授予")
            appendLine("资源目录：${resourceRoot.absolutePath}")
            appendLine("目录存在：${resourceRoot.isDirectory}")
            appendLine("Data：${if (data.isDirectory) "存在" else "缺失"}")
            appendLine("Map：${if (map.isDirectory) "存在" else "缺失"}")
            appendLine("Wav：${if (wav.isDirectory) "存在" else "缺失"}")
        }

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 20)
            clipToPadding = false
        }
        root.addView(TextView(this).apply {
            text = "东夷蛮荒 · 本地资源加载测试"
            textSize = 21f
        })
        root.addView(TextView(this).apply {
            text = report
            textSize = 13f
            setPadding(0, 12, 0, 8)
        })

        root.addView(Button(this).apply {
            text = "扫描本地资源文件"
            setOnClickListener { scanLocalResources(resourceRoot) }
        })
        resourceScanReport = TextView(this).apply {
            text = "资源扫描：尚未执行"
            textSize = 12f
            setTextIsSelectable(true)
            setPadding(4, 8, 4, 12)
        }
        val scanScroll = ScrollView(this)
        scanScroll.addView(resourceScanReport)
        root.addView(scanScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 180
        ))

        root.addView(TextView(this).apply {
            text = "WIL 动画帧浏览（可指定资源文件和帧序号）"
            textSize = 14f
            setPadding(0, 8, 0, 4)
        })
        val wilControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        wilNameInput = EditText(this).apply {
            setSingleLine(true)
            setText("Prguse")
            hint = "WIL 文件名（不含扩展名）"
            textSize = 13f
        }
        wilControls.addView(wilNameInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f))
        frameIndexInput = EditText(this).apply {
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText("0")
            hint = "帧序号"
            textSize = 13f
        }
        wilControls.addView(frameIndexInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(wilControls)
        val frameButtons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        frameButtons.addView(Button(this@MainActivity).apply {
            text = "加载帧"
            setOnClickListener { stopFramePlayback(); loadSelectedWilFrame(resourceRoot, readFrameIndex()) }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        frameButtons.addView(Button(this@MainActivity).apply {
            text = "上一有效帧"
            setOnClickListener { stopFramePlayback(); loadSelectedWilFrame(resourceRoot, (readFrameIndex() - 1).coerceAtLeast(0), -1) }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        frameButtons.addView(Button(this@MainActivity).apply {
            text = "下一有效帧"
            setOnClickListener { stopFramePlayback(); loadSelectedWilFrame(resourceRoot, readFrameIndex() + 1, 1) }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        frameButtons.addView(Button(this@MainActivity).apply {
            text = "播放/停止"
            setOnClickListener {
                if (previewPlaying) stopFramePlayback()
                else {
                    previewRoot = resourceRoot
                    previewPlaying = true
                    previewFrameIndex = readFrameIndex()
                    scheduleNextPreviewFrame()
                }
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(frameButtons)
        root.addView(Button(this).apply {
            text = "统计 Prguse 全部帧（定位空白帧）"
            setOnClickListener { stopFramePlayback(); scanWilFrameQuality(resourceRoot) }
        })
        frameStatus = TextView(this).apply {
            text = "尚未加载动画帧"
            textSize = 12f
        }
        root.addView(frameStatus)
        wilPreviewImage = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "原版 WIL 动画帧预览"
        }
        root.addView(wilPreviewImage, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 240
        ))

        root.addView(TextView(this).apply {
            text = "原版角色动作预览（Delphi HA 八方向帧序列）"
            textSize = 15f
            setPadding(0, 12, 0, 4)
        })
        val characterControls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        characterWilInput = EditText(this).apply {
            setSingleLine(true); setText("Hum"); hint = "角色 WIL"; textSize = 12f
        }
        characterControls.addView(characterWilInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f))
        characterActionSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_item,
                CharacterAnimationSpec.actions.map { it.label }).also {
                it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
        }
        characterControls.addView(characterActionSpinner, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.5f))
        characterDirectionInput = EditText(this).apply {
            setSingleLine(true); inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText("0"); hint = "方向0-7"; textSize = 12f
        }
        characterControls.addView(characterDirectionInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.7f))
        characterGenderInput = EditText(this).apply {
            setSingleLine(true); inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText("0"); hint = "性别0/1"; textSize = 12f
        }
        characterControls.addView(characterGenderInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.7f))
        root.addView(characterControls)

        val characterButtons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        characterButtons.addView(Button(this@MainActivity).apply {
            text = "显示动作帧"
            setOnClickListener { stopCharacterPlayback(); loadCharacterFrame(resourceRoot) }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        characterButtons.addView(Button(this@MainActivity).apply {
            text = "播放动作"
            setOnClickListener { startCharacterPlayback(resourceRoot) }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        characterButtons.addView(Button(this@MainActivity).apply {
            text = "停止"
            setOnClickListener { stopCharacterPlayback() }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        characterButtons.addView(Button(this@MainActivity).apply {
            text = "切换方向"
            setOnClickListener {
                val next = ((characterDirectionInput.text.toString().toIntOrNull() ?: 0) + 1) % 8
                characterDirectionInput.setText(next.toString())
                stopCharacterPlayback()
                loadCharacterFrame(resourceRoot)
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(characterButtons)
        root.addView(Button(this).apply {
            text = "打开八类素材统一预览"
            setOnClickListener { startActivity(Intent(this@MainActivity, AssetPreviewHubActivity::class.java)) }
        })
        root.addView(Button(this).apply {
            text = "进入 MAP 场景浏览（比奇地图阶段）"
            setOnClickListener { startActivity(Intent(this@MainActivity, MapSceneActivity::class.java)) }
        })
        root.addView(Button(this).apply {
            text = "开始游戏流程验证（选区→角色→地图）"
            setOnClickListener { startActivity(Intent(this@MainActivity, GameFlowActivity::class.java)) }
        })
        root.addView(Button(this).apply {
            text = "打开角色三层合成预览（身体/头发/武器）"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, CharacterLayerPreviewActivity::class.java))
            }
        })
        characterStatus = TextView(this).apply {
            text = "待加载 Hum.wil：先显示站立动作，再测试行走/跑步"
            textSize = 12f; setTextIsSelectable(true); setPadding(0, 6, 0, 6)
        }
        root.addView(characterStatus)
        characterPreviewImage = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "原版角色动作帧预览"
        }
        root.addView(characterPreviewImage, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 260
        ))

        root.addView(TextView(this).apply {
            text = "原版 MAP 逐张测试（地面层 + 中层 + 前景对象）"
            textSize = 15f
            setPadding(0, 12, 0, 4)
        })
        mapNameInput = EditText(this).apply {
            setSingleLine(true)
            setText(findFirstMapBase(resourceRoot))
            hint = "Map 文件名（不含 .map）"
            textSize = 13f
        }
        root.addView(mapNameInput)
        val mapTilesRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        mapTileBaseInput = EditText(this).apply {
            setSingleLine(true)
            setText("Tiles")
            hint = "地面 WIL"
            textSize = 12f
        }
        mapTilesRow.addView(mapTileBaseInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        mapSmallTileBaseInput = EditText(this).apply {
            setSingleLine(true)
            setText("SmTiles")
            hint = "中层 WIL"
            textSize = 12f
        }
        mapTilesRow.addView(mapSmallTileBaseInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(mapTilesRow)
        val mapTestButtons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        mapTestButtons.addView(Button(this@MainActivity).apply {
            text = "上一张"
            setOnClickListener {
                stopMapPlayback()
                ensureMapFiles(resourceRoot)
                if (mapFiles.isNotEmpty()) {
                    mapCurrentIndex = (mapCurrentIndex - 1 + mapFiles.size) % mapFiles.size
                    showMapAtCurrentIndex(resourceRoot)
                }
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        mapTestButtons.addView(Button(this@MainActivity).apply {
            text = "下一张"
            setOnClickListener {
                stopMapPlayback()
                ensureMapFiles(resourceRoot)
                if (mapFiles.isNotEmpty()) {
                    mapCurrentIndex = (mapCurrentIndex + 1) % mapFiles.size
                    showMapAtCurrentIndex(resourceRoot)
                }
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        mapTestButtons.addView(Button(this@MainActivity).apply {
            text = "自动播放"
            setOnClickListener { startMapPlayback(resourceRoot) }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        mapTestButtons.addView(Button(this@MainActivity).apply {
            text = "停止"
            setOnClickListener { stopMapPlayback(); mapStatus.text = "自动测试已停止" }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(mapTestButtons)
        root.addView(Button(this).apply {
            text = "加载当前地图"
            setOnClickListener {
                stopMapPlayback()
                ensureMapFiles(resourceRoot)
                mapCurrentIndex = mapFiles.indexOfFirst { it.nameWithoutExtension.equals(mapNameInput.text.toString().trim(), true) }
                    .takeIf { it >= 0 } ?: mapCurrentIndex
                loadMapPreview(resourceRoot)
            }
        })
        mapStatus = TextView(this).apply {
            text = "尚未加载 MAP"
            textSize = 12f
            setTextIsSelectable(true)
            setPadding(0, 6, 0, 6)
        }
        root.addView(mapStatus)
        mapPreviewImage = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "原版 MAP 地图图块预览"
        }
        root.addView(mapPreviewImage, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 300
        ))

        root.addView(TextView(this).apply {
            text = "Termux 本机服务器 WebSocket 地址"
            textSize = 14f
        })
        serverAddress = EditText(this).apply {
            setSingleLine(true)
            setText("ws://127.0.0.1:8080/ws")
            textSize = 14f
        }
        root.addView(serverAddress, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        connectionStatus = TextView(this).apply {
            text = "状态：尚未连接"
            textSize = 14f
            setPadding(0, 8, 0, 8)
        }
        root.addView(connectionStatus)

        root.addView(Button(this).apply {
            text = "连接 Termux 服务端"
            setOnClickListener {
                val address = serverAddress.text.toString().trim()
                if (address.isBlank()) {
                    appendConnectionLog("地址不能为空")
                } else {
                    connectionStatus.text = "状态：正在连接……"
                    appendConnectionLog("连接：$address")
                    gameConnection?.connect(address)
                }
            }
        })
        root.addView(Button(this).apply {
            text = "发送 ping 测试"
            setOnClickListener {
                val sent = gameConnection?.send("ping") == true
                appendConnectionLog(if (sent) "已发送：ping" else "发送失败：WebSocket 未连接")
            }
        })
        root.addView(Button(this).apply {
            text = "断开连接"
            setOnClickListener {
                gameConnection?.close()
                connectionStatus.text = "状态：已断开"
                appendConnectionLog("主动断开连接")
            }
        })

        val logScroll = ScrollView(this)
        connectionLog = TextView(this).apply {
            text = "通信日志：\n"
            textSize = 12f
            setTextIsSelectable(true)
            setPadding(8, 8, 8, 8)
        }
        logScroll.addView(connectionLog)
        root.addView(logScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 180
        ))
        // The diagnostics screen contains several independent test panels.
        // Put the complete content in a vertical ScrollView so controls below the
        // map preview remain reachable on short phone displays.
        val pageScroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(root, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        setContentView(pageScroll)

        gameConnection = NativeGameConnection(object : NativeGameConnection.Listener {
            override fun onOpen() {
                runOnUiThread {
                    connectionStatus.text = "状态：WebSocket 已连接，正在验证协议……"
                    appendConnectionLog("WebSocket 握手成功")
                    val sent = gameConnection?.send("ping") == true
                    appendConnectionLog(if (sent) "自动发送：{\"type\":\"ping\"}" else "ping 发送失败")
                }
            }
            override fun onMessage(text: String) {
                runOnUiThread {
                    appendConnectionLog("服务端 → 客户端：$text")
                    if (text.contains("\"pong\"")) {
                        connectionStatus.text = "状态：连接成功，服务端 pong 已确认"
                    }
                }
            }
            override fun onClosed(reason: String) {
                runOnUiThread {
                    connectionStatus.text = "状态：连接已关闭"
                    appendConnectionLog("连接关闭：$reason")
                }
            }
            override fun onFailure(error: String) {
                runOnUiThread {
                    connectionStatus.text = "状态：连接失败"
                    appendConnectionLog("连接错误：$error")
                }
            }
        })
        diagnosticsRendered = true
    }

    private fun scanLocalResources(resourceRoot: File) {
        resourceScanReport.text = "正在扫描 Data / Map / Wav，请稍候……"
        Thread {
            try {
                val allFiles = ArrayList<File>()
                val stack = ArrayDeque<File>()
                stack.add(resourceRoot)
                while (stack.isNotEmpty()) {
                    val dir = stack.removeLast()
                    val children = dir.listFiles() ?: continue
                    for (child in children) {
                        if (child.isDirectory) stack.add(child)
                        else if (child.isFile) allFiles.add(child)
                    }
                }

                fun ext(file: File) = file.extension.lowercase(Locale.ROOT)
                val wil = allFiles.filter { ext(it) == "wil" }
                val wix = allFiles.filter { ext(it) == "wix" }
                val maps = allFiles.filter { ext(it) == "map" }
                val wavs = allFiles.filter { ext(it) == "wav" }
                val wilBases = wil.map { it.nameWithoutExtension.lowercase(Locale.ROOT) }.toSet()
                val wixBases = wix.map { it.nameWithoutExtension.lowercase(Locale.ROOT) }.toSet()
                val paired = wilBases.intersect(wixBases).sorted()
                val wilOnly = wilBases - wixBases
                val wixOnly = wixBases - wilBases
                val totalBytes = allFiles.sumOf { it.length() }
                val largest = allFiles.filter {
                    val e = ext(it)
                    e == "wil" || e == "wix" || e == "map"
                }.sortedByDescending { it.length() }.take(12)

                val result = buildString {
                    appendLine("扫描完成：共 ${allFiles.size} 个文件")
                    appendLine("资源总大小：${totalBytes / (1024 * 1024)} MB")
                    appendLine("WIL：${wil.size} 个；WIX：${wix.size} 个；MAP：${maps.size} 个；WAV：${wavs.size} 个")
                    appendLine("同名 WIL/WIX 配对：${paired.size} 组")
                    appendLine("只有 WIL：${wilOnly.size} 组；只有 WIX：${wixOnly.size} 组")
                    if (paired.isNotEmpty()) {
                        appendLine("")
                        appendLine("已配对资源索引（前 30 组）：")
                        paired.take(30).forEach { appendLine("  $it.wil + $it.wix") }
                    }
                    if (largest.isNotEmpty()) {
                        appendLine("")
                        appendLine("较大的资源文件（前 12 个）：")
                        largest.forEach {
                            appendLine("  ${it.relativeTo(resourceRoot).path}  ${it.length() / 1024} KB")
                        }
                    }
                    if (maps.isNotEmpty()) {
                        appendLine("")
                        appendLine("地图文件（前 30 个）：")
                        maps.take(30).forEach {
                            appendLine("  ${it.relativeTo(resourceRoot).path}  ${it.length()} bytes")
                        }
                    }
                }
                runOnUiThread { resourceScanReport.text = result }
            } catch (e: Exception) {
                runOnUiThread { resourceScanReport.text = "扫描失败：${e.javaClass.simpleName}: ${e.message}" }
            }
        }.start()
    }


    private fun findFirstMapBase(resourceRoot: File): String {
        val mapDir = File(resourceRoot, "Map")
        return mapDir.walkTopDown().firstOrNull { it.isFile && it.extension.equals("map", true) }
            ?.nameWithoutExtension ?: ""
    }

    private fun ensureMapFiles(resourceRoot: File) {
        if (mapFiles.isEmpty()) {
            mapFiles = File(resourceRoot, "Map").walkTopDown()
                .filter { it.isFile && it.extension.equals("map", true) }
                .sortedBy { it.nameWithoutExtension.lowercase(Locale.ROOT) }
                .toList()
            val selected = mapFiles.indexOfFirst {
                it.nameWithoutExtension.equals(mapNameInput.text.toString().trim(), true)
            }
            mapCurrentIndex = if (selected >= 0) selected else 0
        }
    }

    private fun showMapAtCurrentIndex(resourceRoot: File) {
        ensureMapFiles(resourceRoot)
        if (mapFiles.isEmpty()) {
            mapStatus.text = "Map 目录中没有找到 .map 文件"
            return
        }
        mapCurrentIndex = mapCurrentIndex.coerceIn(0, mapFiles.lastIndex)
        val file = mapFiles[mapCurrentIndex]
        mapNameInput.setText(file.nameWithoutExtension)
        mapStatus.text = "地图测试 \${mapCurrentIndex + 1}/\${mapFiles.size}：\${file.name}，正在解析……"
        loadMapPreview(resourceRoot)
    }

    private fun startMapPlayback(resourceRoot: File) {
        ensureMapFiles(resourceRoot)
        if (mapFiles.isEmpty()) {
            mapStatus.text = "Map 目录中没有找到 .map 文件"
            return
        }
        mapPlaybackRunning = true
        showMapAtCurrentIndex(resourceRoot)
        mapPlaybackHandler.removeCallbacksAndMessages(null)
        mapPlaybackHandler.postDelayed(object : Runnable {
            override fun run() {
                if (!mapPlaybackRunning || mapFiles.isEmpty()) return
                mapCurrentIndex = (mapCurrentIndex + 1) % mapFiles.size
                showMapAtCurrentIndex(resourceRoot)
                mapPlaybackHandler.postDelayed(this, 3500L)
            }
        }, 3500L)
    }

    private fun stopMapPlayback() {
        mapPlaybackRunning = false
        mapPlaybackHandler.removeCallbacksAndMessages(null)
    }

    private fun loadMapPreview(resourceRoot: File) {
        val requested = mapNameInput.text.toString().trim().removeSuffix(".map").removeSuffix(".MAP")
        val mapDir = File(resourceRoot, "Map")
        mapStatus.text = "正在解析地图 $requested.map 并读取原版地砖……"
        Thread {
            try {
                val mapFile = mapDir.walkTopDown().firstOrNull {
                    it.isFile && it.extension.equals("map", true) &&
                        (requested.isBlank() || it.nameWithoutExtension.equals(requested, true))
                } ?: throw IllegalArgumentException("Map 目录中找不到 $requested.map")
                val result = MapTileRenderer.render(
                    mapFile,
                    File(resourceRoot, "Data"),
                    mapTileBaseInput.text.toString().trim().ifBlank { "Tiles" },
                    mapSmallTileBaseInput.text.toString().trim().ifBlank { "SmTiles" }
                )
                runOnUiThread {
                    mapPreviewImage.setImageBitmap(result.bitmap)
                    mapStatus.text = result.summary
                    mapNameInput.setText(mapFile.nameWithoutExtension)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    mapStatus.text = "地图加载失败：${e.javaClass.simpleName}: ${e.message}"
                }
            }
        }.start()
    }

    private fun readFrameIndex(): Int = frameIndexInput.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0

    private fun stopFramePlayback() {
        previewPlaying = false
        previewHandler.removeCallbacksAndMessages(null)
    }

    private fun findDisplayableFrame(
        library: WilLibrary,
        startIndex: Int,
        direction: Int = 1
    ): Triple<Int, android.graphics.Bitmap, WilLibrary.FrameInfo>? {
        if (library.indexEntryCount == 0) return null
        var index = startIndex.coerceIn(0, library.indexEntryCount - 1)
        var checked = 0
        while (checked < library.indexEntryCount) {
            if (library.hasImage(index)) {
                try {
                    val (bitmap, info) = library.decode(index)
                    // 1x1 records are sentinel/empty slots, not usable animation art.
                    if (info.width > 1 && info.height > 1) {
                        val pixels = IntArray(info.width * info.height)
                        bitmap.getPixels(pixels, 0, info.width, 0, 0, info.width, info.height)
                        if (pixels.any { (it ushr 24) != 0 }) return Triple(index, bitmap, info)
                    }
                    bitmap.recycle()
                } catch (_: Exception) { }
            }
            index = if (direction < 0) {
                if (index == 0) library.indexEntryCount - 1 else index - 1
            } else (index + 1) % library.indexEntryCount
            checked++
        }
        return null
    }

    private fun scanWilFrameQuality(root: File) {
        val base = wilNameInput.text.toString().trim().ifBlank { "Prguse" }
        frameStatus.text = "正在逐帧检查 $base.wil，请稍候……"
        Thread {
            try {
                val pair = findWilPair(root, base)
                val stats = WilLibrary(pair.first, pair.second).use { it.scanFrameStats() }
                val report = buildString {
                    appendLine("$base.wil 帧质量统计完成")
                    appendLine("索引总数：${stats.total}")
                    appendLine("空索引：${stats.emptyOffsets}")
                    appendLine("损坏/越界记录：${stats.invalidHeaders}")
                    appendLine("1 像素宽或高的特殊帧：${stats.onePixelFrames}")
                    appendLine("小尺寸帧（小于 8 像素）：${stats.tinyFrames}")
                    appendLine("常规尺寸帧：${stats.normalFrames}")
                    appendLine("有图像记录但全透明：${stats.transparentFrames}")
                    appendLine("实际含可见像素：${stats.visibleFrames}")
                    appendLine("")
                    appendLine("播放和逐帧浏览会跳过 1 像素帧及全透明帧。")
                }
                runOnUiThread { frameStatus.text = report }
            } catch (e: Exception) {
                runOnUiThread { frameStatus.text = "帧统计失败：${e.javaClass.simpleName}: ${e.message}" }
            }
        }.start()
    }

    private fun scheduleNextPreviewFrame() {
        if (!previewPlaying) return
        val root = previewRoot ?: return
        val base = wilNameInput.text.toString().trim().ifBlank { "Prguse" }
        val current = previewFrameIndex
        Thread {
            try {
                val pair = findWilPair(root, base)
                WilLibrary(pair.first, pair.second).use { library ->
                    val frame = findDisplayableFrame(library, current, 1)
                    runOnUiThread {
                        if (frame != null && previewPlaying) {
                            val (index, bitmap, info) = frame
                            wilPreviewImage.setImageBitmap(bitmap)
                            previewFrameIndex = (index + 1) % library.indexEntryCount
                            frameIndexInput.setText(index.toString())
                            frameStatus.text = "${pair.first.name} · 帧 $index / ${library.indexEntryCount - 1} · ${info.width}×${info.height}"
                            previewHandler.postDelayed({ scheduleNextPreviewFrame() }, 120L)
                        } else if (frame == null) {
                            stopFramePlayback()
                            frameStatus.text = "未找到包含可见像素的图像帧"
                        }
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    stopFramePlayback()
                    frameStatus.text = "播放失败：${e.javaClass.simpleName}: ${e.message}"
                }
            }
        }.start()
    }

    @Synchronized
    private fun findWilPair(root: File, baseName: String): Pair<File, File> {
        val cached = cachedWilPair
        if (cachedWilBase.equals(baseName, true) && cached != null &&
            cached.first.isFile && cached.second.isFile) return cached
        val matches = root.walkTopDown().filter { it.isFile &&
            it.nameWithoutExtension.equals(baseName, ignoreCase = true) }.toList()
        val wil = matches.firstOrNull { it.extension.equals("wil", true) }
            ?: throw IllegalArgumentException("找不到 $baseName.wil")
        val wix = matches.firstOrNull { it.extension.equals("wix", true) }
            ?: throw IllegalArgumentException("找不到 $baseName.wix")
        return (wil to wix).also {
            cachedWilBase = baseName
            cachedWilPair = it
        }
    }

    private fun loadSelectedWilFrame(root: File, requestedIndex: Int, direction: Int = 0) {
        frameStatus.text = "正在读取 ${wilNameInput.text} 第 $requestedIndex 帧……"
        Thread {
            try {
                val pair = findWilPair(root, wilNameInput.text.toString().trim().ifBlank { "Prguse" })
                WilLibrary(pair.first, pair.second).use { library ->
                    require(library.indexEntryCount > 0) { "WIL 索引为空" }
                    val frame = findDisplayableFrame(library, requestedIndex, if (direction < 0) -1 else 1)
                        ?: throw IllegalStateException("该文件没有包含可见像素的有效图像帧")
                    val (shownIndex, bitmap, info) = frame
                    runOnUiThread {
                        wilPreviewImage.setImageBitmap(bitmap)
                        frameIndexInput.setText(shownIndex.toString())
                        frameStatus.text = "${pair.first.name} · 帧 $shownIndex / ${library.indexEntryCount - 1} · ${info.width}×${info.height} · 偏移 ${info.drawX},${info.drawY}"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { frameStatus.text = "读取失败：${e.javaClass.simpleName}: ${e.message}" }
            }
        }.start()
    }


    private fun selectedCharacterAction(): CharacterAnimationSpec.Action =
        CharacterAnimationSpec.actions.getOrElse(characterActionSpinner.selectedItemPosition) {
            CharacterAnimationSpec.actions.first()
        }

    private fun selectedCharacterDirection(): Int =
        (characterDirectionInput.text.toString().toIntOrNull() ?: 0).coerceIn(0, 7)

    private fun selectedCharacterGender(): Int =
        (characterGenderInput.text.toString().toIntOrNull() ?: 0).coerceIn(0, 1)

    private fun findCharacterDisplayableFrame(
        library: WilLibrary,
        action: CharacterAnimationSpec.Action,
        direction: Int,
        gender: Int,
        requestedFrame: Int
    ): Triple<Int, android.graphics.Bitmap, WilLibrary.FrameInfo>? {
        for (step in 0 until action.frameCount) {
            val localFrame = (requestedFrame + step) % action.frameCount
            val imageIndex = CharacterAnimationSpec.frameIndex(action, direction, localFrame, gender)
            if (!library.hasImage(imageIndex)) continue
            try {
                val (bitmap, info) = library.decode(imageIndex)
                val pixels = IntArray(info.width * info.height)
                bitmap.getPixels(pixels, 0, info.width, 0, 0, info.width, info.height)
                if (pixels.any { (it ushr 24) != 0 }) return Triple(imageIndex, bitmap, info)
                bitmap.recycle()
            } catch (_: Exception) { }
        }
        return null
    }

    private fun loadCharacterFrame(resourceRoot: File) {
        val base = characterWilInput.text.toString().trim().ifBlank { "Hum" }
        val action = selectedCharacterAction()
        val direction = selectedCharacterDirection()
        val gender = selectedCharacterGender()
        characterStatus.text = "正在读取 $base.wil：${action.label}，方向 $direction，性别偏移 $gender……"
        Thread {
            try {
                val pair = findWilPair(File(resourceRoot, "Data"), base)
                val frame = WilLibrary(pair.first, pair.second).use { library ->
                    findCharacterDisplayableFrame(library, action, direction, gender, 0)
                        ?: throw IllegalStateException("该动作区间没有可显示帧，请核对 Hum.wil 版本或方向/性别参数")
                }
                runOnUiThread {
                    characterPreviewImage.setImageBitmap(frame.second)
                    characterStatus.text = "${pair.first.name} · ${action.label} · 方向 $direction · 帧索引 ${frame.first} · ${frame.third.width}×${frame.third.height} · 绘制偏移 ${frame.third.drawX},${frame.third.drawY}"
                }
            } catch (e: Exception) {
                runOnUiThread { characterStatus.text = "角色帧读取失败：${e.javaClass.simpleName}: ${e.message}" }
            }
        }.start()
    }

    private fun startCharacterPlayback(resourceRoot: File) {
        stopCharacterPlayback()
        characterPlaybackRoot = resourceRoot
        characterPlaybackFrame = 0
        characterPlaybackRunning = true
        scheduleNextCharacterFrame()
    }

    private fun stopCharacterPlayback() {
        characterPlaybackRunning = false
        characterPlaybackHandler.removeCallbacksAndMessages(null)
    }

    private fun scheduleNextCharacterFrame() {
        if (!characterPlaybackRunning) return
        val root = characterPlaybackRoot ?: return
        val base = characterWilInput.text.toString().trim().ifBlank { "Hum" }
        val action = selectedCharacterAction()
        val direction = selectedCharacterDirection()
        val gender = selectedCharacterGender()
        val requestedFrame = characterPlaybackFrame
        Thread {
            try {
                val pair = findWilPair(File(root, "Data"), base)
                val frame = WilLibrary(pair.first, pair.second).use { library ->
                    findCharacterDisplayableFrame(library, action, direction, gender, requestedFrame)
                }
                runOnUiThread {
                    if (!characterPlaybackRunning) {
                        frame?.second?.recycle()
                        return@runOnUiThread
                    }
                    if (frame == null) {
                        stopCharacterPlayback()
                        characterStatus.text = "动作区间没有可显示帧：${action.label}，请检查资源文件和帧序列"
                        return@runOnUiThread
                    }
                    characterPreviewImage.setImageBitmap(frame.second)
                    characterStatus.text = "${pair.first.name} · ${action.label} · 方向 $direction · 帧索引 ${frame.first} · ${frame.third.width}×${frame.third.height}"
                    characterPlaybackFrame = (requestedFrame + 1) % action.frameCount
                    characterPlaybackHandler.postDelayed(
                        { scheduleNextCharacterFrame() },
                        action.frameDurationMs.toLong().coerceAtLeast(50L)
                    )
                }
            } catch (e: Exception) {
                runOnUiThread {
                    stopCharacterPlayback()
                    characterStatus.text = "角色动作播放失败：${e.javaClass.simpleName}: ${e.message}"
                }
            }
        }.start()
    }

    private fun appendConnectionLog(line: String) {
        if (!::connectionLog.isInitialized) return
        connectionLog.append(line + "\n")
    }

    companion object { private const val STORAGE_PERMISSION_REQUEST = 4102 }
}
