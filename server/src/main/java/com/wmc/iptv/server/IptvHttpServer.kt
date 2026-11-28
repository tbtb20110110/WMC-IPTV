package com.wmc.iptv.server

import android.content.Context
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

class IptvHttpServer(private val context: Context, port: Int) : NanoHTTPD("0.0.0.0", port) {
    private data class TvChannel(val id: String, val name: String, val group: String, val logo: String, val url: String, val tvgId: String)
    @Volatile private var channels: List<TvChannel> = emptyList()
    @Volatile private var xmltv: String = ""
    private val userId = "wmc-local-user"

    override fun serve(session: IHTTPSession): Response {
        val path = session.uri.substringBefore('?')
        val params = session.parameters
        return try {
            when {
                path == "/health" -> json(JSONObject().put("ok", true).put("service", "WMC IPTV Server").put("channels", channels.size))
                path == "/iptv.m3u" || path == "/playlist.m3u" -> text(m3u(), "audio/x-mpegurl")
                path == "/xmltv.xml" || path == "/epg.xml" -> text(xmltv.ifBlank { fetchXmltv() }, "application/xml; charset=utf-8")
                path == "/System/Info/Public" || path == "/System/Info" ->
                    json(JSONObject().put("ServerName", "WMC IPTV Server").put("Version", "0.1.0").put("Id", "wmc-iptv-server"))
                path == "/Users/Public" -> json(JSONArray().put(JSONObject().put("Name", ServerConfig.username(context)).put("ServerId", "wmc-iptv-server").put("Id", userId)))
                path == "/Users/AuthenticateByName" -> authenticate(session)
                path == "/LiveTv/Info" -> json(JSONObject().put("IsEnabled", true).put("EnabledUsers", JSONArray().put(userId)))
                path == "/LiveTv/Channels" -> {
                    ensureChannels()
                    val array = JSONArray()
                    channels.forEachIndexed { index, c ->
                        array.put(JSONObject().put("Name", c.name).put("Id", c.id).put("ChannelNumber", (index + 1).toString())
                            .put("ChannelType", "TV").put("Type", "TvChannel").put("MediaType", "Video")
                            .put("ImageTags", JSONObject()).put("HasImage", c.logo.isNotBlank())
                            .put("Overview", c.group).put("Path", c.url).put("MediaSources", JSONArray()))
                    }
                    json(JSONObject().put("Items", array).put("TotalRecordCount", channels.size).put("StartIndex", 0))
                }
                path == "/LiveTv/Programs" -> json(JSONObject().put("Items", JSONArray()).put("TotalRecordCount", 0))
                path.startsWith("/LiveTv/Channels/") && path.contains("/stream") -> {
                    ensureChannels()
                    val id = path.removePrefix("/LiveTv/Channels/").substringBefore("/")
                    val channel = channels.firstOrNull { it.id == id } ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "channel not found")
                    proxy(channel.url, session)
                }
                path.startsWith("/Items/") && path.endsWith("/PlaybackInfo") -> {
                    ensureChannels()
                    val id = path.removePrefix("/Items/").substringBefore("/")
                    val c = channels.firstOrNull { it.id == id }
                    val sources = JSONArray()
                    if (c != null) sources.put(JSONObject().put("Id", c.id).put("Path", c.url).put("Protocol", "Http").put("Type", "Default").put("Container", "ts"))
                    json(JSONObject().put("MediaSources", sources).put("PlaySessionId", UUID.randomUUID().toString()))
                }
                path == "/LiveTv/Programs/Recommended" -> json(JSONObject().put("Items", JSONArray()).put("TotalRecordCount", 0))
                path == "/favicon.ico" -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "")
                else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found: $path")
            }
        } catch (e: Exception) {
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, e.message ?: "server error")
        }
    }

    private fun authenticate(session: IHTTPSession): Response {
        val body = HashMap<String, String>()
        runCatching { session.parseBody(body) }
        val raw = body["postData"].orEmpty()
        val name = Regex("\"Username\"\\s*:\\s*\"([^\"]*)\"").find(raw)?.groupValues?.get(1)
            ?: session.parameters["Username"]?.firstOrNull().orEmpty()
        val pass = Regex("\"Pw\"\\s*:\\s*\"([^\"]*)\"").find(raw)?.groupValues?.get(1)
            ?: session.parameters["Pw"]?.firstOrNull().orEmpty()
        if (name != ServerConfig.username(context) || pass != ServerConfig.password(context)) {
            return newFixedLengthResponse(Response.Status.UNAUTHORIZED, MIME_PLAINTEXT, "Unauthorized")
        }
        val user = JSONObject().put("Name", name).put("Id", userId)
        return json(JSONObject().put("User", user).put("SessionInfo", JSONObject()).put("AccessToken", "wmc-local-token"))
    }

    private fun ensureChannels() {
        if (channels.isNotEmpty()) return
        val source = ServerConfig.m3u(context)
        val connection = (URL(source).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000; readTimeout = 25000; setRequestProperty("User-Agent", "WMC-IPTV-Server/0.1")
        }
        val parsed = try {
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { parseM3u(it.readText()) }
        } finally { connection.disconnect() }
        channels = parsed
    }

    private fun parseM3u(data: String): List<TvChannel> {
        val out = mutableListOf<TvChannel>()
        var name = ""; var group = "其他"; var logo = ""; var tvgId = ""
        val attr = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")
        data.lineSequence().forEach { raw ->
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.startsWith("#EXTINF", true)) {
                val attrs = attr.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                name = line.substringAfterLast(',').trim()
                group = attrs["group-title"] ?: "其他"; logo = attrs["tvg-logo"] ?: ""; tvgId = attrs["tvg-id"] ?: ""
            } else if (line.startsWith("http://") || line.startsWith("https://")) {
                if (name.isNotBlank()) {
                    val id = (tvgId.ifBlank { group + "_" + name }).lowercase().replace(Regex("[^a-z0-9一-龥]+"), "_")
                    out += TvChannel(id, name, group, logo, line, tvgId)
                }
                name = ""
            }
        }
        return out.distinctBy { it.id }
    }

    private fun m3u(): String {
        ensureChannels()
        return buildString {
            append("#EXTM3U\n")
            channels.forEach { c ->
                append("#EXTINF:-1 tvg-id=\"").append(c.tvgId).append("\" tvg-logo=\"").append(c.logo)
                    .append("\" group-title=\"").append(c.group).append("\",").append(c.name).append("\n")
                append("http://").append(hostAddress()).append(":").append(ServerConfig.port(context))
                    .append("/LiveTv/Channels/").append(c.id).append("/stream.m3u8\n")
            }
        }
    }

    private fun fetchXmltv(): String {
        val conn = (URL(ServerConfig.xmltv(context)).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000; readTimeout = 30000
        }
        return try { conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.also { xmltv = it } }
        finally { conn.disconnect() }
    }

    private fun proxy(address: String, session: IHTTPSession): Response {
        val conn = (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 0; instanceFollowRedirects = true
            setRequestProperty("User-Agent", session.headers["user-agent"] ?: "WMC-IPTV-Server")
            session.headers["range"]?.let { setRequestProperty("Range", it) }
        }
        val code = conn.responseCode
        val stream = if (code >= 400) conn.errorStream else conn.inputStream
        val status = when (code) {
            206 -> Response.Status.PARTIAL_CONTENT
            404 -> Response.Status.NOT_FOUND
            416 -> Response.Status.BAD_REQUEST
            in 200..299 -> Response.Status.OK
            else -> Response.Status.INTERNAL_ERROR
        }
        val response = newChunkedResponse(status, conn.contentType ?: "application/octet-stream", stream)
        conn.getHeaderField("Content-Range")?.let { response.addHeader("Content-Range", it) }
        conn.getHeaderField("Accept-Ranges")?.let { response.addHeader("Accept-Ranges", it) }
        conn.getHeaderField("Content-Length")?.let { response.addHeader("Content-Length", it) }
        response.addHeader("Cache-Control", "no-store")
        return response
    }

    private fun hostAddress(): String = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .first { !it.isLoopbackAddress && it.hostAddress?.contains(':') == false }.hostAddress ?: "127.0.0.1"
    }.getOrDefault("127.0.0.1")

    private fun json(value: JSONObject) = newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", value.toString())
    private fun json(value: JSONArray) = newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", value.toString())
    private fun text(value: String, mime: String) = newFixedLengthResponse(Response.Status.OK, mime, value)
}