package com.wmc.iptv.model

data class Channel(
    val id: String,
    val name: String,
    val group: String,
    val logo: String?,
    val url: String,
    val source: String,
    val tvgId: String? = null,
    val tvgName: String? = null,
    val number: String? = null,
    val urls: List<String> = listOf(url),
    val headers: Map<String, String> = emptyMap()
)
