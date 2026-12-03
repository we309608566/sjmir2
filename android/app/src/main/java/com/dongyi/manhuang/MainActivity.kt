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
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private var permissionRequestInFlight = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        renderPermissionGate()
        if (!hasRequiredStorageAccess()) requestStorageAccess()
    }

    override fun onResume() {
        super.onResume()
        permissionRequestInFlight = false
        if (::root.isInitialized && hasRequiredStorageAccess()) renderResourceDiagnostics()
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
            appendLine()
            append("当前为 Android 一体端基础工程。下一阶段接入 jootm2 HTML5 客户端与内置服务端；目前尚未启动游戏服务端。")
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 32, 24, 24)
        }
        root.addView(TextView(this).apply { text = "东夷蛮荒 · 资源检查"; textSize = 22f })
        root.addView(TextView(this).apply { text = report; textSize = 15f; setPadding(0, 20, 0, 0) })
        setContentView(root)
    }

    companion object { private const val STORAGE_PERMISSION_REQUEST = 4102 }
}
