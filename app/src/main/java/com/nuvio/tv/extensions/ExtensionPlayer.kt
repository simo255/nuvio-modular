package com.nuvio.tv.extensions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.nuvio.extensions.origin
import com.nuvio.extensions.publicUrl
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import com.nuvio.tv.ui.screens.player.PlayerMediaSourceFactory

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun ExtensionPlayer(host: ExtensionHost, access: ExtensionAccess, media: ExtensionMedia, close: () -> Unit) {
    var position by remember(media) { mutableIntStateOf(media.index) }
    val count = media.queue.size
    fun step(delta: Int) {
        if (count > 1 && host.canUse(access)) position = (position + delta + count) % count
    }
    val selected = media.queue.getOrNull(position)
    key(media, position) {
        CurrentMedia(host, access, selected?.let { ExtensionMedia(it.url, it.title, it.format) } ?: media,
            selected != null, count, position, ::step, close)
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun CurrentMedia(host: ExtensionHost, access: ExtensionAccess, media: ExtensionMedia,
    privateItem: Boolean, count: Int, position: Int, step: (Int) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val focus = remember { FocusRequester() }
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    DisposableEffect(host, access, media, lifecycle) {
        val origins = if (privateItem) setOf(publicUrl(media.url).origin())
            else access.extension.manifest.network.allowedOrigins.toSet()
        val client = host.network.playbackClient(origins) {
            host.canUse(access)
        }
        val exo = ExoPlayer.Builder(context).build()
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { failed = true }
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) exo.pause()
        }
        exo.addListener(listener)
        lifecycle.addObserver(observer)
        player = exo
        exo.setMediaSource(PlayerMediaSourceFactory(context.applicationContext)
            .createExtensionMediaSource(media.url, media.title, media.format == "hls", client))
        exo.prepare()
        exo.playWhenReady = true
        onDispose {
            lifecycle.removeObserver(observer)
            exo.removeListener(listener)
            exo.release()
        }
    }
    BackHandler(onBack = close)
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxSize().padding(24.dp).onPreviewKeyEvent { event ->
        val native = event.nativeKeyEvent
        val delta = when (native.keyCode) {
            android.view.KeyEvent.KEYCODE_CHANNEL_UP -> 1
            android.view.KeyEvent.KEYCODE_CHANNEL_DOWN -> -1
            else -> 0
        }
        if (delta == 0 || count < 2) false else {
            if (native.action == android.view.KeyEvent.ACTION_DOWN && native.repeatCount == 0) step(delta)
            true
        }
    }) {
        Text(if (count > 1) "${position + 1} / $count · ${media.title}" else media.title)
        if (failed) Text("Playback failed. Check the stream and approved origins.")
        AndroidView(
            factory = { PlayerView(it).apply { useController = false; isFocusable = false } },
            update = { it.player = player },
            onRelease = { it.player = null },
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = close, modifier = Modifier.focusRequester(focus)) { Text("Close player") }
            if (count > 1) {
                Button(onClick = { step(-1) }) { Text("Previous") }
                Button(onClick = { step(1) }) { Text("Next") }
            }
            Button(onClick = { player?.let { if (playing) it.pause() else it.play() } }, enabled = !failed) {
                Text(if (playing) "Pause" else "Play")
            }
            Button(onClick = { player?.seekBack() }, enabled = !failed) { Text("Back 5s") }
            Button(onClick = { player?.seekForward() }, enabled = !failed) { Text("Forward 15s") }
        }
    }
}
