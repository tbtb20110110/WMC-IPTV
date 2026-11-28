package com.wmc.iptv.server

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.net.NetworkInterface

class ServerActivity : Activity() {
    private lateinit var port: EditText
    private lateinit var m3u: EditText
    private lateinit var xmltv: EditText
    private lateinit var username: EditText
    private lateinit var password: EditText
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 24, 28, 24)
            gravity = Gravity.CENTER_VERTICAL
        }
        fun field(label: String, value: String, singleLine: Boolean = true): EditText {
            root.addView(TextView(this).apply { text = label; textSize = 16f })
            return EditText(this).apply {
                setText(value); textSize = 14f; isSingleLine = singleLine
                root.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        }
        root.addView(TextView(this).apply { text = "WMC IPTV Server"; textSize = 25f })
        port = field("监听端口", ServerConfig.port(this).toString())
        m3u = field("M3U 地址", ServerConfig.m3u(this))
        xmltv = field("XMLTV 地址", ServerConfig.xmltv(this))
        username = field("Emby 用户名", ServerConfig.username(this))
        password = field("Emby 密码", ServerConfig.password(this))
        status = TextView(this).apply { textSize = 15f; setPadding(0, 18, 0, 18) }
        root.addView(status)
        root.addView(Button(this).apply {
            text = "保存并启动服务"
            setOnClickListener {
                ServerConfig.save(this@ServerActivity, port.text.toString().toIntOrNull() ?: 8096,
                    m3u.text.toString(), xmltv.text.toString(), username.text.toString(), password.text.toString())
                val intent = Intent(this@ServerActivity, ServerService::class.java)
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
                status.text = "已请求启动。端口：${ServerConfig.port(this@ServerActivity)}\n局域网地址：${localAddress()}"
            }
        })
        root.addView(Button(this).apply {
            text = "仅启动服务"
            setOnClickListener {
                val intent = Intent(this@ServerActivity, ServerService::class.java)
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
                status.text = "已请求启动服务"
            }
        })
        status.text = "默认地址：${localAddress()}\n端口：${ServerConfig.port(this)}"
        setContentView(root)
    }

    private fun localAddress(): String = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .first { !it.isLoopbackAddress && it.hostAddress?.contains(':') == false }.hostAddress ?: "请查看路由器设备列表"
    }.getOrDefault("请查看路由器设备列表")
}