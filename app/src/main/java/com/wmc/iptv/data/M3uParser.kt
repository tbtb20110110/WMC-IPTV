package com.wmc.iptv.data

import com.wmc.iptv.model.Channel

object M3uParser {
    private val attr = Regex("""([\\w-]+)="([^"]*)"""")

    fun parse(text: String, source: String): List<Channel> {
        val result = mutableListOf<Channel>()
        var name = ""
        var group = "其他"
        var logo: String? = null
        text.lineSequence().forEach { raw ->
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.startsWith("#EXTINF", true)) {
                val attrs = attr.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                group = attrs["group-title"]?.ifBlank { null } ?: "其他"
                logo = attrs["tvg-logo"]?.ifBlank { null }
                name = line.substringAfterLast(',', "").trim().ifBlank { attrs["tvg-name"] ?: "未知频道" }
            } else if (line.isNotEmpty() && !line.startsWith("#") && name.isNotBlank()) {
                if (line.startsWith("http://") || line.startsWith("https://")) {
                    val id = (attrsSafeId(name, group))
                    result += Channel(id, name, group, logo, line, source)
                }
                name = ""
                logo = null
            }
        }
        return result
    }

    private fun attrsSafeId(name: String, group: String) =
        (group + "_" + name).lowercase().replace(Regex("[^a-z0-9一-龥]+"), "_").trim('_')
}
