package com.wmc.iptv.data

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class Programme(val channelId: String, val title: String, val start: Long, val stop: Long)

object EpgRepository {
    private const val EPG_URL = "https://raw.githubusercontent.com/BurningC4/Chinese-IPTV/master/guide.xml"

    suspend fun currentProgramme(channelName: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(EPG_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 15000
            }
            val xml = try { connection.inputStream.bufferedReader().use { it.readText() } }
                      finally { connection.disconnect() }
            val parser = Xml.newPullParser().apply { setInput(xml.reader()) }
            var channel = ""
            var title = ""
            var start = 0L
            var stop = 0L
            var event = parser.eventType
            val now = System.currentTimeMillis()
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "programme" -> {
                            channel = parser.getAttributeValue(null, "channel") ?: ""
                            start = parseTime(parser.getAttributeValue(null, "start") ?: "")
                            stop = parseTime(parser.getAttributeValue(null, "stop") ?: "")
                            title = ""
                        }
                        "title" -> title = parser.nextText()
                    }
                    if (parser.name == "programme" && channel.contains(channelName, true) &&
                        start <= now && stop > now) return@withContext title.ifBlank { null }
                }
                event = parser.next()
            }
            null
        }.getOrNull()
    }

    private fun parseTime(value: String): Long = runCatching {
        val format = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        format.parse(value)?.time ?: 0L
    }.getOrDefault(0L)
}
