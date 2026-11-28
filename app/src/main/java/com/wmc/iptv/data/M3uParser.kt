package com.wmc.iptv.data

import com.wmc.iptv.model.Channel
import org.json.JSONArray

object M3uParser {
    private val attr = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")

    fun parseAny(text: String, source: String): List<Channel> {
        val body = text.trim().removePrefix("\uFEFF")
        return when {
            body.startsWith("#EXTM3U", true) -> parse(body, source)
            body.startsWith("[") -> parseJson(body, source)
            else -> parseTxt(body, source)
        }
    }

    fun parse(text: String, source: String): List<Channel> {
        val result = mutableListOf<Channel>()
        var name = ""
        var group = "其他"
        var logo: String? = null
        var tvgId: String? = null
        var tvgName: String? = null
        var number: String? = null
        text.lineSequence().forEach { raw ->
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.startsWith("#EXTINF", true)) {
                val attrs = attr.findAll(line).associate {
                    it.groupValues[1].lowercase() to it.groupValues[2]
                }
                group = attrs["group-title"]?.ifBlank { null } ?: "其他"
                logo = attrs["tvg-logo"]?.ifBlank { null }
                tvgId = attrs["tvg-id"]?.ifBlank { null }
                tvgName = attrs["tvg-name"]?.ifBlank { null }
                number = attrs["tvg-chno"]?.ifBlank { null }
                name = line.substringAfterLast(',', "").trim().ifBlank { tvgName ?: "未知频道" }
            } else if (line.isNotEmpty() && !line.startsWith("#") && name.isNotBlank()) {
                if (line.startsWith("http://") || line.startsWith("https://")) {
                    result += createChannel(name, group, logo, line, source, tvgId, tvgName, number)
                }
                name = ""
                logo = null
                tvgId = null
                tvgName = null
                number = null
            }
        }
        return result
    }

    private fun parseTxt(text: String, source: String): List<Channel> {
        val result = mutableListOf<Channel>()
        var group = "其他"
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isBlank() || line.startsWith("#")) return@forEach
            val pair = line.split(",", limit = 2)
            if (pair.size != 2) return@forEach
            val name = pair[0].trim()
            val value = pair[1].trim()
            if (value.equals("#genre#", true)) {
                group = name.ifBlank { "其他" }
            } else if (name.isNotBlank() && (value.startsWith("http://") || value.startsWith("https://"))) {
                result += createChannel(name, group, null, value, source)
            }
        }
        return result
    }

    private fun parseJson(text: String, source: String): List<Channel> {
        val result = mutableListOf<Channel>()
        val array = JSONArray(text)
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val name = item.optString("title").ifBlank { item.optString("name") }
            val group = item.optString("group").ifBlank { "其他" }
            val urls = mutableListOf<String>()
            val uriArray = item.optJSONArray("uris")
            if (uriArray != null) {
                for (j in 0 until uriArray.length()) {
                    uriArray.optString(j).takeIf { it.startsWith("http://") || it.startsWith("https://") }?.let(urls::add)
                }
            }
            item.optString("url").takeIf { it.startsWith("http://") || it.startsWith("https://") }?.let {
                if (it !in urls) urls.add(it)
            }
            if (name.isBlank() || urls.isEmpty()) continue
            val headers = mutableMapOf<String, String>()
            val headerObject = item.optJSONObject("headers")
            if (headerObject != null) {
                val keys = headerObject.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    headers[key] = headerObject.optString(key)
                }
            }
            val number = item.optString("number").ifBlank { null }
            val tvgName = item.optString("name").ifBlank { null }
            val id = (group + "_" + name).lowercase().replace(Regex("[^a-z0-9一-龥]+"), "_").trim('_')
            result += Channel(
                id, name, group, item.optString("logo").ifBlank { null },
                urls.first(), source, item.optString("name").ifBlank { null },
                tvgName, number, urls, headers
            )
        }
        return result
    }

    private fun createChannel(
        name: String, group: String, logo: String?, url: String, source: String,
        tvgId: String? = null, tvgName: String? = null, number: String? = null
    ): Channel {
        val id = (group + "_" + name).lowercase()
            .replace(Regex("[^a-z0-9一-龥]+"), "_").trim('_')
        return Channel(id, name, group, logo, url, source, tvgId, tvgName, number)
    }
}
