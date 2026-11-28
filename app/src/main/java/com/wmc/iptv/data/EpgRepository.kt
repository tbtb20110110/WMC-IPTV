package com.wmc.iptv.data

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale

object EpgRepository {
    private const val EPG_URL = "https://raw.githubusercontent.com/BurningC4/Chinese-IPTV/master/guide.xml"
    @Volatile private var cachedXml: String? = null

    suspend fun currentProgramme(channelName: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val xml = cachedXml ?: download().also { cachedXml = it }
            val parser = Xml.newPullParser().apply { setInput(xml.reader()) }
            var channel = ""
            var title = ""
            var start = 0L
            var stop = 0L
            var inProgramme = false
            var event = parser.eventType
            val now = System.currentTimeMillis()
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "programme" -> {
                            inProgramme = true
                            channel = parser.getAttributeValue(null, "channel") ?: ""
                            start = parseTime(parser.getAttributeValue(null, "start") ?: "")
                            stop = parseTime(parser.getAttributeValue(null, "stop") ?: "")
                            title = ""
                        }
                        "title" -> if (inProgramme) title = parser.nextText()
                    }
                    XmlPullParser.END_TAG -> if (parser.name == "programme") {
                        if (channel.contains(channelName, true) && start <= now && stop > now) {
                            return@withContext title.ifBlank { null }
                        }
                        inProgramme = false
                    }
                }
                event = parser.next()
            }
            null
        }.getOrNull()
    }

    private fun download(): String {
        val connection = (URL(EPG_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000
            readTimeout = 20000
            setRequestProperty("User-Agent", "WMC-IPTV/0.1")
        }
        return try { connection.inputStream.bufferedReader().use { it.readText() } }
        finally { connection.disconnect() }
    }

    private fun parseTime(value: String): Long = runCatching {
        val format = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
        format.parse(value.trim())?.time ?: 0L
    }.getOrDefault(0L)
}
