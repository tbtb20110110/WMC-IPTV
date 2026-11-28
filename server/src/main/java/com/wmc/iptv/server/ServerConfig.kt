package com.wmc.iptv.server

import android.content.Context

object ServerConfig {
    private const val PREFS = "server_config"
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun port(context: Context) = prefs(context).getInt("port", 8096)
    fun m3u(context: Context) = prefs(context).getString("m3u", "https://raw.githubusercontent.com/cs3306/IPTV-Sources/main/data/output/iptv_collection.m3u") ?: ""
    fun xmltv(context: Context) = prefs(context).getString("xmltv", "https://live.fanmingming.cn/e.xml") ?: ""
    fun username(context: Context) = prefs(context).getString("username", "iptv") ?: "iptv"
    fun password(context: Context) = prefs(context).getString("password", "123456") ?: "123456"
    fun save(context: Context, port: Int, m3u: String, xmltv: String, username: String, password: String) {
        prefs(context).edit().putInt("port", port.coerceIn(1024, 65535))
            .putString("m3u", m3u.trim()).putString("xmltv", xmltv.trim())
            .putString("username", username.trim()).putString("password", password).apply()
    }
}