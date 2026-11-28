package com.wmc.iptv.data

import com.wmc.iptv.model.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object ChannelRepository {
    val defaultSources = listOf(
        "https://raw.githubusercontent.com/cs3306/IPTV-Sources/main/data/output/iptv_collection.m3u",
        "https://raw.githubusercontent.com/BurningC4/Chinese-IPTV/master/TV-IPV4.m3u"
    )

    suspend fun load(sourceUrls: List<String> = defaultSources): List<Channel> = withContext(Dispatchers.IO) {
        val all = mutableListOf<Channel>()
        sourceUrls.filter { it.startsWith("http://") || it.startsWith("https://") }.forEach { address ->
            runCatching {
                val connection = (URL(address).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12000
                    readTimeout = 25000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "WMC-IPTV/0.2 AndroidTV")
                }
                try {
                    if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
                    val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    all += M3uParser.parseAny(body, address)
                } finally {
                    connection.disconnect()
                }
            }
        }
        all.distinctBy { it.url }.filter { isChinaChannel(it) }
    }

    private fun isChinaChannel(c: Channel): Boolean {
        val text = c.group + " " + c.name
        val markers = listOf("中国大陆", "央视", "CCTV", "卫视", "地方", "北京", "上海", "天津", "重庆",
            "河北", "山西", "辽宁", "吉林", "黑龙江", "江苏", "浙江", "安徽", "福建", "江西",
            "山东", "河南", "湖北", "湖南", "广东", "广西", "海南", "四川", "贵州", "云南",
            "陕西", "甘肃", "青海", "内蒙古", "宁夏", "新疆", "西藏", "香港", "澳门")
        return markers.any { text.contains(it, ignoreCase = true) }
    }
}
