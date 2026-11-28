package com.wmc.iptv

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.wmc.iptv.data.ChannelRepository
import com.wmc.iptv.data.EpgRepository
import com.wmc.iptv.data.Programme
import com.wmc.iptv.model.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs by lazy { getSharedPreferences("wmc_iptv", MODE_PRIVATE) }
    private var player: ExoPlayer? = null
    private lateinit var root: FrameLayout
    private lateinit var playerView: PlayerView
    private lateinit var info: TextView
    private lateinit var channelPopup: PopupWindow
    private lateinit var programmePopup: PopupWindow
    private lateinit var groupList: ListView
    private lateinit var channelList: ListView
    private lateinit var programmeList: ListView
    private lateinit var groupAdapter: ArrayAdapter<String>
    private lateinit var channelAdapter: ArrayAdapter<String>
    private lateinit var programmeAdapter: ArrayAdapter<String>
    private val channels = mutableListOf<Channel>()
    private var visibleChannels = mutableListOf<Channel>()
    private var groups = listOf<String>()
    private var currentGroup = "全部频道"
    private var selected: Channel? = null
    private var sourceUrls = emptyList<String>()
    private var epgUrls = emptyList<String>()
    private var autoRefresh = true
    private var favouriteIds = mutableSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
        sourceUrls = prefs.getString("sources", null)?.lines()?.map { it.trim() }?.filter { it.isNotBlank() }
            ?: ChannelRepository.defaultSources
        epgUrls = prefs.getString("epg_urls", null)?.lines()?.map { it.trim() }?.filter { it.isNotBlank() }
            ?: listOf("https://live.fanmingming.cn/e.xml", "https://raw.githubusercontent.com/fanmingming/live/main/e.xml")
        autoRefresh = prefs.getBoolean("auto_refresh", true)
        favouriteIds = prefs.getStringSet("favourites", emptySet())?.toMutableSet() ?: mutableSetOf()
        EpgRepository.configure(epgUrls)
        buildUi()
        player = ExoPlayer.Builder(this).build().also { exo ->
            playerView.player = exo
            exo.addListener(object : Player.Listener {
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    info.text = "播放失败：${error.errorCodeName}。可打开频道列表切换线路。"
                }
            })
        }
        refreshChannels()
    }

    private fun buildUi() {
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        playerView = PlayerView(this).apply {
            useController = false
            setBackgroundColor(Color.BLACK)
            isFocusable = true
        }
        root.addView(playerView, FrameLayout.LayoutParams(-1, -1))
        info = TextView(this).apply {
            text = "WMC IPTV · 正在初始化"
            textSize = 18f
            setTextColor(Color.WHITE)
            setBackgroundColor(0xB0001428.toInt())
            setPadding(24, 14, 24, 14)
        }
        val infoParams = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)
        root.addView(info, infoParams)
        setContentView(root)
        buildChannelPopup()
        buildProgrammePopup()
    }

    private fun buildChannelPopup() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xF0102035.toInt())
            setPadding(16, 16, 16, 16)
        }
        groupAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_activated_1, mutableListOf())
        groupList = ListView(this).apply {
            adapter = groupAdapter
            choiceMode = ListView.CHOICE_MODE_SINGLE
            setBackgroundColor(0xFF142B45.toInt())
            setOnItemClickListener { _, _, position, _ ->
                currentGroup = groupAdapter.getItem(position) ?: "全部频道"
                updateVisibleChannels()
                channelList.requestFocus()
                channelList.setSelection(0)
            }
        }
        channelAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_activated_1, mutableListOf())
        channelList = ListView(this).apply {
            adapter = channelAdapter
            choiceMode = ListView.CHOICE_MODE_SINGLE
            setBackgroundColor(0xFF0B1A2B.toInt())
            setOnItemClickListener { _, _, position, _ ->
                val channel = visibleChannels.getOrNull(position) ?: return@setOnItemClickListener
                channelPopup.dismiss()
                play(channel)
            }
            setOnItemLongClickListener { _, _, position, _ ->
                visibleChannels.getOrNull(position)?.let { toggleFavourite(it) }
                true
            }
            setOnKeyListener { _, keyCode, event ->
                if (event?.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    visibleChannels.getOrNull(selectedItemPosition)?.let { toggleFavourite(it) }
                    true
                } else false
            }
        }
        panel.addView(groupList, LinearLayout.LayoutParams(280, 560))
        panel.addView(channelList, LinearLayout.LayoutParams(0, 560, 1f))
        channelPopup = PopupWindow(panel, 980, 620, true).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            elevation = 18f
        }
    }

    private fun buildProgrammePopup() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xF0102035.toInt())
            setPadding(24, 20, 24, 20)
        }
        val heading = TextView(this).apply {
            text = "节目单 / EPG"
            textSize = 23f
            setTextColor(Color.WHITE)
            setPadding(8, 4, 8, 16)
        }
        programmeAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        programmeList = ListView(this).apply {
            adapter = programmeAdapter
            setBackgroundColor(0xFF0B1A2B.toInt())
        }
        panel.addView(heading)
        panel.addView(programmeList, LinearLayout.LayoutParams(-1, 520))
        programmePopup = PopupWindow(panel, 760, 620, true).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            elevation = 18f
        }
    }

    private fun refreshChannels() {
        info.text = "正在获取频道源…"
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { ChannelRepository.load(sourceUrls) }.getOrDefault(emptyList())
            }
            channels.clear()
            channels.addAll(loaded)
            groups = loaded.map { it.group }.distinct().sorted()
            updateGroupList()
            info.text = if (loaded.isEmpty()) "没有获取到频道。检查网络或在配置中更换源。" else
                "已载入 ${loaded.size} 个频道 · OK 打开频道 · 左键节目单 · 右键配置"
            if (selected == null && loaded.isNotEmpty()) play(loaded.first())
            if (autoRefresh) refreshEpg(false)
        }
    }

    private fun updateGroupList() {
        groupAdapter.clear()
        groupAdapter.add("我的收藏")
        groupAdapter.add("全部频道")
        groupAdapter.addAll(groups)
        groupAdapter.notifyDataSetChanged()
        val index = (0 until groupAdapter.count).firstOrNull { groupAdapter.getItem(it) == currentGroup } ?: 1
        groupList.setSelection(index)
        updateVisibleChannels()
    }

    private fun updateVisibleChannels() {
        visibleChannels.clear()
        when (currentGroup) {
            "我的收藏" -> visibleChannels.addAll(channels.filter { it.id in favouriteIds })
            "全部频道" -> visibleChannels.addAll(channels)
            else -> visibleChannels.addAll(channels.filter { it.group == currentGroup })
        }
        channelAdapter.clear()
        channelAdapter.addAll(visibleChannels.map {
            val mark = if (it.id in favouriteIds) " ★" else ""
            val number = it.number?.let { n -> "[$n] " } ?: ""
            "$number${it.name}$mark"
        })
        channelAdapter.notifyDataSetChanged()
    }

    private fun toggleFavourite(channel: Channel) {
        if (!favouriteIds.add(channel.id)) favouriteIds.remove(channel.id)
        prefs.edit().putStringSet("favourites", favouriteIds.toSet()).apply()
        updateVisibleChannels()
        info.text = if (channel.id in favouriteIds) "已收藏：${channel.name}" else "已取消收藏：${channel.name}"
    }

    private fun play(channel: Channel) {
        selected = channel
        info.text = "正在播放：${channel.name} · 正在读取节目单…"
        player?.setMediaItem(MediaItem.fromUri(channel.url))
        player?.prepare()
        player?.playWhenReady = true
        scope.launch {
            val programmes = EpgRepository.programmes(channel)
            if (selected?.id == channel.id) {
                val now = System.currentTimeMillis()
                val current = programmes.firstOrNull { it.startTime <= now && it.endTime > now }
                val next = programmes.firstOrNull { it.startTime > now }
                info.text = buildString {
                    append(channel.name)
                    if (current != null) append("  |  正在播：${current.title}")
                    else append("  |  暂无当前节目数据")
                    if (next != null) append("  |  下一档：${next.title}")
                    append("     · OK频道  左键节目单  右键配置")
                }
            }
        }
    }

    private fun showChannels() {
        if (!::channelPopup.isInitialized || channelPopup.isShowing) return
        updateGroupList()
        channelPopup.showAtLocation(root, Gravity.CENTER, 0, 0)
        groupList.requestFocus()
        val index = (0 until groupAdapter.count).firstOrNull { groupAdapter.getItem(it) == currentGroup } ?: 1
        groupList.setSelection(index)
        val selectedIndex = visibleChannels.indexOfFirst { it.id == selected?.id }
        if (selectedIndex >= 0) channelList.setSelection(selectedIndex)
    }

    private fun showProgrammeGuide() {
        val channel = selected ?: return
        programmeAdapter.clear()
        programmeAdapter.add("正在获取 ${channel.name} 的节目单…")
        programmePopup.showAtLocation(root, Gravity.CENTER, 0, 0)
        scope.launch {
            val list = EpgRepository.programmes(channel)
            programmeAdapter.clear()
            val now = System.currentTimeMillis()
            if (list.isEmpty()) {
                programmeAdapter.add("此频道暂无节目表，但不影响直播播放。")
            } else {
                list.forEach { p ->
                    val marker = if (p.startTime <= now && p.endTime > now) "▶ " else "   "
                    programmeAdapter.add("$marker${clock(p.startTime)} - ${clock(p.endTime)}   ${p.title}")
                }
            }
            programmeAdapter.notifyDataSetChanged()
        }
    }

    private fun clock(time: Long): String =
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(time))

    private fun refreshEpg(showResult: Boolean) {
        EpgRepository.configure(epgUrls)
        scope.launch {
            val ok = EpgRepository.refresh()
            if (showResult) info.text = if (ok) "节目单更新完成" else "节目单获取失败：检查 EPG 地址或网络"
            selected?.let { play(it) }
        }
    }

    private fun showSettings() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 18, 28, 4)
        }
        val sourceInput = EditText(this).apply {
            hint = "每行一个 M3U / M3U8 频道源"
            setText(sourceUrls.joinToString("\n"))
            minLines = 3
            textSize = 15f
        }
        val epgInput = EditText(this).apply {
            hint = "每行一个 XMLTV 节目单地址"
            setText(epgUrls.joinToString("\n"))
            minLines = 2
            textSize = 15f
        }
        val auto = CheckBox(this).apply {
            text = "启动时自动更新频道和节目单"
            isChecked = autoRefresh
            setTextColor(Color.WHITE)
        }
        box.addView(TextView(this).apply { text = "频道源（M3U / M3U8）"; setTextColor(Color.WHITE); textSize = 16f })
        box.addView(sourceInput)
        box.addView(TextView(this).apply { text = "节目单源（XMLTV）"; setTextColor(Color.WHITE); textSize = 16f })
        box.addView(epgInput)
        box.addView(auto)
        val scroll = ScrollView(this).apply { addView(box) }
        val dialog = AlertDialog.Builder(this)
            .setTitle("WMC IPTV · 配置")
            .setView(scroll)
            .setPositiveButton("保存并刷新", null)
            .setNeutralButton("仅刷新节目单", null)
            .setNegativeButton("关闭", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                sourceUrls = sourceInput.text.toString().lines().map { it.trim() }
                    .filter { it.startsWith("http://") || it.startsWith("https://") }
                epgUrls = epgInput.text.toString().lines().map { it.trim() }
                    .filter { it.startsWith("http://") || it.startsWith("https://") }
                autoRefresh = auto.isChecked
                prefs.edit()
                    .putString("sources", sourceUrls.joinToString("\n"))
                    .putString("epg_urls", epgUrls.joinToString("\n"))
                    .putBoolean("auto_refresh", autoRefresh)
                    .apply()
                EpgRepository.configure(epgUrls)
                dialog.dismiss()
                refreshChannels()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                epgUrls = epgInput.text.toString().lines().map { it.trim() }
                    .filter { it.startsWith("http://") || it.startsWith("https://") }
                prefs.edit().putString("epg_urls", epgUrls.joinToString("\n")).apply()
                dialog.dismiss()
                refreshEpg(true)
            }
        }
        dialog.show()
        dialog.window?.setBackgroundDrawable(ColorDrawable(0xFF142B45.toInt()))
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            when {
                ::channelPopup.isInitialized && channelPopup.isShowing -> { channelPopup.dismiss(); return true }
                ::programmePopup.isInitialized && programmePopup.isShowing -> { programmePopup.dismiss(); return true }
            }
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            if (!channelPopup.isShowing && !programmePopup.isShowing) {
                showChannels()
                return true
            }
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && !channelPopup.isShowing && !programmePopup.isShowing) {
            showSettings()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && !channelPopup.isShowing && !programmePopup.isShowing) {
            showProgrammeGuide()
            return true
        }
        if ((keyCode == KeyEvent.KEYCODE_DPAD_DOWN || keyCode == KeyEvent.KEYCODE_DPAD_UP) &&
            !channelPopup.isShowing && !programmePopup.isShowing && channels.isNotEmpty()) {
            val index = channels.indexOfFirst { it.id == selected?.id }.let { if (it < 0) 0 else it }
            val next = if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) (index + 1) % channels.size
                else (index - 1 + channels.size) % channels.size
            play(channels[next])
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onDestroy() {
        player?.release()
        player = null
        scope.cancel()
        super.onDestroy()
    }
}
