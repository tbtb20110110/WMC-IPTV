package com.wmc.iptv.data

import com.wmc.iptv.model.Channel

object M3uParser {
    private val attr = Regex("([A-Za-z0-9_-]+)=\\"([^\\"]*)\\"")

    fun parse(text: String, source: String): List<Channel> {
        val result = mutableListOf<Channel>()
        var name = ""
        var group = "其他"
        var logo: String? = null
        var tvgId: String? = null
        var tvgName: String? = null
        var number: String? = null
        text.lineSequence().forEach { raw ->
            val line = raw.trim().removePrefix("\\uFEFF")
            if (line.startsWith("#EXTINF", true)) {
                val attrs = attr.findAll(line).associate {
                    it.groupValues[1].lowercase() to it.groupValues[2]
                }
                group = attrs["group-title"]?.ifBlank { null } ?: "其他"
                logo = attrs["tvg-logo"]?.ifBlank { null }
                tvgId = attrs["tvg-id"]?.ifBlank { null }
                tvgName = attrs["tvg-name"]?.ifBlank { null }
                number = attrs["tvg-chno"]?.ifBlank { null }
                name = line.substringAfterLast(',', "").trim()
                    .ifBlank { tvgName ?: "未知频道" }
            } else if (line.isNotEmpty() && !line.startsWith("#") && name.isNotBlank()) {
                if (line.startsWith("http://") || line.startsWith("https://")) {
                    val id = (group + "_" + name).lowercase()
                        .replace(Regex("[^a-z0-9一-龥]+"), "_").trim('_')
                    result += Channel(id, name, group, logo, line, source, tvgId, tvgName, number)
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
}
