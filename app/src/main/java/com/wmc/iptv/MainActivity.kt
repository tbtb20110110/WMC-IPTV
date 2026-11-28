package com.wmc.iptv

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.wmc.iptv.data.ChannelRepository
import com.wmc.iptv.data.EpgRepository
import com.wmc.iptv.model.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var list: ListView
    private lateinit var status: TextView
    private lateinit var adapter: ArrayAdapter<String>
    private val channels = mutableListOf<Channel>()
    private var selected = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
        buildUi()
        player = ExoPlayer.Builder(this).build().also { exo ->
            playerView.player = exo
            exo.addListener(object : Player.Listener {
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    status.text = "线路播放失败，请尝试其他频道或稍后刷新"
                }
            })
        }
        refresh()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.rgb(7, 24, 46))
            setPadding(24, 18, 24, 18)
        }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val header = TextView(this).apply {
            text = "WMC IPTV   /   电视直播"
            textSize = 24f
            setTextColor(Color.WHITE)
            setPadding(12, 8, 8, 14)
        }
        status = TextView(this).apply {
            text = "正在连接频道源…"
            textSize = 14f
            setTextColor(Color.rgb(153, 190, 224))
            setPadding(12, 4, 8, 10)
        }
        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_activated_1, mutableListOf())
        list = ListView(this).apply {
            adapter = this@MainActivity.adapter
            choiceMode = ListView.CHOICE_MODE_SINGLE
            setBackgroundColor(Color.rgb(12, 38, 68))
            setSelector(android.R.color.darker_gray)
            setOnItemClickListener { _, _, position, _ -> play(position) }
        }
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(Button(this).apply {
            text = "刷新频道"
            isFocusable = true
            setOnClickListener { refresh() }
        })
        left.addView(header)
        left.addView(status)
        left.addView(list, LinearLayout.LayoutParams(420, 0, 1f))
        left.addView(controls)
        playerView = PlayerView(this).apply {
            useController = true
            setBackgroundColor(Color.BLACK)
            isFocusable = true
        }
        root.addView(left, LinearLayout.LayoutParams(450, LinearLayout.LayoutParams.MATCH_PARENT))
        root.addView(playerView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        setContentView(root)
    }

    private fun refresh() {
        status.text = "正在下载并整理公开频道源…"
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { ChannelRepository.load() }.getOrDefault(emptyList())
            }
            channels.clear()
            channels.addAll(loaded)
            adapter.clear()
            adapter.addAll(loaded.map { "【" + it.group + "】  " + it.name })
            adapter.notifyDataSetChanged()
            status.text = if (loaded.isEmpty()) "暂未取得频道。请检查网络后刷新。" else "已载入 " + loaded.size + " 个频道"
            if (loaded.isNotEmpty() && selected < 0) {
                list.requestFocus()
                list.setSelection(0)
            }
        }
    }

    private fun play(position: Int) {
        val channel = channels.getOrNull(position) ?: return
        selected = position
        status.text = "正在播放：" + channel.name + "  ·  正在查询节目单…"
        player?.setMediaItem(MediaItem.fromUri(channel.url))
        player?.prepare()
        player?.playWhenReady = true
        scope.launch {
            val programme = EpgRepository.currentProgramme(channel.name)
            if (selected == position && !programme.isNullOrBlank()) {
                status.text = "正在播放：" + channel.name + "  |  当前节目：" + programme
            } else if (selected == position) {
                status.text = "正在播放：" + channel.name + "  |  暂无节目单"
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && player?.isPlaying == true) {
            player?.pause()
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
