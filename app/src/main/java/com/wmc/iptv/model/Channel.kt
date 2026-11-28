package com.wmc.iptv.model

data class Channel(
    val id: String,
    val name: String,
    val group: String,
    val logo: String?,
    val url: String,
    val source: String
)
