package com.dongyi.manhuang

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.ScrollView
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
            setPadding(20, 24, 20, 16)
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

        root.addView(Button(this).apply {
            text = "解码并显示首张原版 WIL 素材"
            setOnClickListener { decodeWilPreview(resourceRoot) }
        })
        wilPreviewImage = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "原版 WIL 素材预览"
        }
        root.addView(wilPreviewImage, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 220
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
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)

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


    private fun decodeWilPreview(resourceRoot: File) {
        resourceScanReport.text = "正在识别周年版 WIL/WIX 文件头并解码图像……"
        Thread {
            try {
                val allFiles = resourceRoot.walkTopDown().filter { it.isFile }.toList()
                val wixByBase = allFiles.filter { it.extension.equals("wix", true) }
                    .associateBy { it.nameWithoutExtension.lowercase() }
                val wilFiles = allFiles.filter { it.extension.equals("wil", true) }
                    .sortedWith(compareBy<File> {
                        when (it.nameWithoutExtension.lowercase()) {
                            "chsel" -> 0
                            "prguse" -> 1
                            else -> 2
                        }
                    }.thenByDescending { it.length() })

                var lastError = "没有找到同名 WIL/WIX 文件"
                var decoded: Pair<android.graphics.Bitmap, String>? = null
                for (wil in wilFiles) {
                    val wix = wixByBase[wil.nameWithoutExtension.lowercase()] ?: continue
                    try {
                        WilLibrary(wil, wix).use { library ->
                            val index = (0 until library.indexEntryCount).firstOrNull { library.hasImage(it) }
                                ?: throw IllegalStateException("索引中没有有效图像记录")
                            val (bitmap, info) = library.decode(index)
                            decoded = bitmap to buildString {
                                appendLine("周年版 WIL/WIX 解码成功")
                                appendLine("文件：${wil.name} + ${wix.name}")
                                appendLine("格式标题：${library.imageTitle}")
                                appendLine("图像索引：$index / ${library.indexEntryCount}")
                                appendLine("图像尺寸：${info.width} × ${info.height}")
                                appendLine("绘制偏移：${info.drawX}, ${info.drawY}")
                                appendLine("调色板颜色数：${library.colorCount}")
                                appendLine("当前显示的是首个有效图像记录；后续还需验证动画帧序列和地图关联。")
                            }
                        }
                        if (decoded != null) break
                    } catch (e: Exception) {
                        lastError = "${wil.name}: ${e.javaClass.simpleName}: ${e.message}"
                    }
                }
                val result = decoded
                runOnUiThread {
                    if (result != null) {
                        wilPreviewImage.setImageBitmap(result.first)
                        resourceScanReport.text = result.second
                    } else {
                        resourceScanReport.text = "周年版 WIL/WIX 解码失败：$lastError"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    resourceScanReport.text = "资源解析异常：${e.javaClass.simpleName}: ${e.message}"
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
