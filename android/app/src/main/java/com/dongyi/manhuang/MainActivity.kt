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
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private var permissionRequestInFlight = false
    private var diagnosticsRendered = false
    private var gameConnection: NativeGameConnection? = null
    private lateinit var serverAddress: EditText
    private lateinit var connectionStatus: TextView
    private lateinit var connectionLog: TextView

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
        val resourceRoot = java.io.File("/storage/emulated/0/mir2")
        val data = java.io.File(resourceRoot, "Data")
        val map = java.io.File(resourceRoot, "Map")
        val wav = java.io.File(resourceRoot, "Wav")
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
            text = "东夷蛮荒 · 原生服务器连接测试"
            textSize = 21f
        })
        root.addView(TextView(this).apply {
            text = report
            textSize = 13f
            setPadding(0, 12, 0, 12)
        })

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

        val connectButton = Button(this).apply {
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
        }
        root.addView(connectButton)

        val pingButton = Button(this).apply {
            text = "发送 ping 测试"
            setOnClickListener {
                val sent = gameConnection?.send("ping") == true
                appendConnectionLog(if (sent) "已发送：ping" else "发送失败：WebSocket 未连接")
            }
        }
        root.addView(pingButton)

        val disconnectButton = Button(this).apply {
            text = "断开连接"
            setOnClickListener {
                gameConnection?.close()
                connectionStatus.text = "状态：已断开"
                appendConnectionLog("主动断开连接")
            }
        }
        root.addView(disconnectButton)

        val scroll = ScrollView(this)
        connectionLog = TextView(this).apply {
            text = "通信日志：\n"
            textSize = 12f
            setTextIsSelectable(true)
            setPadding(8, 8, 8, 8)
        }
        scroll.addView(connectionLog)
        root.addView(scroll, LinearLayout.LayoutParams(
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

    private fun appendConnectionLog(line: String) {
        if (!::connectionLog.isInitialized) return
        connectionLog.append(line + "\n")
    }

    companion object { private const val STORAGE_PERMISSION_REQUEST = 4102 }
}
