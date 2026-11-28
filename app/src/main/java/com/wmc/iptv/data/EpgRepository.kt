package com.wmc.iptv.data

import android.util.Xml
import com.wmc.iptv.model.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class Programme(
    val channelId: String,
    val title: String,
    val startTime: Long,
    val endTime: Long,
    val description: String = ""
)

private data class EpgData(
    val aliases: Map<String, Set<String>>,
    val programmes: List<Programme>
)

object EpgRepository {
    private val epgUrls = listOf(
        "https://live.fanmingming.cn/e.xml",
        "https://raw.githubusercontent.com/fanmingming/live/main/e.xml"
    )

    @Volatile private var cached: EpgData? = null

    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        cached = null
        runCatching { loadData() }.isSuccess
    }

    suspend fun programmes(channel: Channel): List<Programme> = withContext(Dispatchers.IO) {
        runCatching {
            val data = cached ?: loadData().also { cached = it }
            val keys = buildSet {
                add(normalize(channel.tvgId.orEmpty()))
                add(normalize(channel.tvgName.orEmpty()))
                add(normalize(channel.name))
            }.filter { it.isNotBlank() }
            val channelIds = data.aliases.filter { (id, names) ->
                keys.any { key -> normalize(id) == key || names.any { normalize(it) == key } }
            }.keys.toMutableSet()
            if (channel.tvgId.isNullOrBlank().not()) channelIds += channel.tvgId!!
            if (channelIds.isEmpty()) {
                data.aliases.forEach { (id, names) ->
                    if (keys.any { key -> key.length >= 4 && names.any {
                        val alias = normalize(it)
                        alias.contains(key) || key.contains(alias)
                    } }) channelIds += id
                }
            }
            data.programmes.filter { it.channelId in channelIds }
                .sortedBy { it.startTime }
        }.getOrDefault(emptyList())
    }

    suspend fun currentProgramme(channel: Channel): Programme? {
        val now = System.currentTimeMillis()
        return programmes(channel).firstOrNull { it.startTime <= now && it.endTime > now }
    }

    // Compatibility helper for the original first build.
    suspend fun currentProgramme(channelName: String): String? {
        val now = System.currentTimeMillis()
        return withContext(Dispatchers.IO) {
            runCatching {
                val data = cached ?: loadData().also { cached = it }
                val key = normalize(channelName)
                val ids = data.aliases.filter { (id, names) ->
                    normalize(id) == key || names.any { normalize(it) == key }
                }.keys
                data.programmes.firstOrNull {
                    it.channelId in ids && it.startTime <= now && it.endTime > now
                }?.title
            }.getOrNull()
        }
    }

    private fun loadData(): EpgData {
        var lastError: Throwable? = null
        for (address in epgUrls) {
            try {
                val connection = (URL(address).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "WMC-IPTV/0.2 AndroidTV")
                    setRequestProperty("Accept", "application/xml,text/xml,*/*")
                }
                try {
                    if (connection.responseCode !in 200..299) {
                        throw IllegalStateException("EPG HTTP ${connection.responseCode}")
                    }
                    val parsed = parse(connection.inputStream)
                    if (parsed.programmes.isEmpty()) throw IllegalStateException("EPG 文件中没有节目数据")
                    return parsed
                } finally {
                    connection.disconnect()
                }
            } catch (error: Throwable) {
                lastError = error
            }
        }
        throw IllegalStateException("无法获取节目单", lastError)
    }

    private fun parse(input: java.io.InputStream): EpgData {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(input, null)
        }
        val aliases = mutableMapOf<String, MutableSet<String>>()
        val programmes = mutableListOf<Programme>()
        var channelId = ""
        var programmeChannel = ""
        var title = ""
        var description = ""
        var start = 0L
        var stop = 0L
        var inChannel = false
        var inProgramme = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "channel" -> {
                        inChannel = true
                        channelId = parser.getAttributeValue(null, "id").orEmpty()
                        if (channelId.isNotBlank()) aliases.getOrPut(channelId) { mutableSetOf() }
                    }
                    "display-name" -> if (inChannel) {
                        val name = parser.nextText().trim()
                        if (name.isNotBlank() && channelId.isNotBlank()) {
                            aliases.getOrPut(channelId) { mutableSetOf() }.add(name)
                        }
                    }
                    "programme" -> {
                        inProgramme = true
                        programmeChannel = parser.getAttributeValue(null, "channel").orEmpty()
                        start = parseTime(parser.getAttributeValue(null, "start").orEmpty())
                        stop = parseTime(parser.getAttributeValue(null, "stop").orEmpty())
                        title = ""
                        description = ""
                    }
                    "title" -> if (inProgramme) title = parser.nextText().trim()
                    "desc" -> if (inProgramme) description = parser.nextText().trim()
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "channel" -> inChannel = false
                    "programme" -> {
                        if (programmeChannel.isNotBlank() && title.isNotBlank() && stop > start) {
                            programmes += Programme(programmeChannel, title, start, stop, description)
                        }
                        inProgramme = false
                    }
                }
            }
            event = parser.next()
        }
        return EpgData(aliases.mapValues { it.value.toSet() }, programmes)
    }

    private fun parseTime(value: String): Long = runCatching {
        val format = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).apply {
            isLenient = false
        }
        format.parse(value.trim())?.time ?: 0L
    }.getOrDefault(0L)

    private fun normalize(value: String): String =
        value.lowercase(Locale.ROOT)
            .replace("高清", "")
            .replace(Regex("[^a-z0-9一-龥]"), "")
}
