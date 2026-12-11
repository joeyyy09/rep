package app.rep.ui.session

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import app.rep.ui.OutlineButton
import app.rep.ui.VSpace
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

/**
 * The ONE YouTube player for the whole session, hoisted above the exercise pager. Swiping calls
 * [show], which cues the next video; pages never create their own player.
 */
class VideoController {
    var player: YouTubePlayer? = null
        private set
    var videoId by mutableStateOf<String?>(null); private set
    var loopStart by mutableStateOf(0); private set
    var loopEnd by mutableStateOf(0); private set
    var muted by mutableStateOf(true)
    var error by mutableStateOf<PlayerConstants.PlayerError?>(null); private set
    var second by mutableFloatStateOf(0f); private set
    var duration by mutableFloatStateOf(0f); private set
    var playing by mutableStateOf(false); private set
    private var autoplay = false

    fun show(id: String, start: Int, end: Int, play: Boolean) {
        val changed = id != videoId
        videoId = id; loopStart = start; loopEnd = end; autoplay = play
        if (changed) { error = null; second = start.toFloat(); duration = 0f }
        val p = player ?: return
        if (play) p.loadVideo(id, start.toFloat()) else p.cueVideo(id, start.toFloat())
        if (muted) p.mute() else p.unMute()
    }

    fun pause() = player?.pause()

    fun toggleMute() {
        muted = !muted
        player?.let { if (muted) it.mute() else it.unMute() }
    }

    internal val listener = object : AbstractYouTubePlayerListener() {
        override fun onReady(youTubePlayer: YouTubePlayer) {
            player = youTubePlayer
            youTubePlayer.mute()
            videoId?.let { show(it, loopStart, loopEnd, autoplay) }
        }

        override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
            this@VideoController.second = second
            // Loop only the demo part.
            if (loopEnd > 0 && second >= loopEnd) youTubePlayer.seekTo(loopStart.toFloat())
        }

        override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) { this@VideoController.duration = duration }

        override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
            playing = state == PlayerConstants.PlayerState.PLAYING
            // Whole-video loop when no end is set.
            if (state == PlayerConstants.PlayerState.ENDED) youTubePlayer.seekTo(loopStart.toFloat())
        }

        override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) { this@VideoController.error = error }
    }
}

@Composable
fun YouTubeBox(controller: VideoController, modifier: Modifier) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val view = remember {
        YouTubePlayerView(context).apply {
            enableAutomaticInitialization = false
            // The WebView loads with the app's package URL as origin/base URL; without it embeds fail with error 153.
            val options = IFramePlayerOptions.Builder(context)
                .controls(0).rel(0).ivLoadPolicy(3).fullscreen(0).mute(1)
                .origin("https://${context.packageName}")
                .build()
            initialize(controller.listener, true, options)
        }
    }
    // Pauses when the screen locks or the app goes to the background.
    DisposableEffect(lifecycle) {
        lifecycle.addObserver(view)
        onDispose { lifecycle.removeObserver(view) }
    }
    DisposableEffect(Unit) { onDispose { view.release() } }
    AndroidView({ view }, modifier.background(RepColors.Surface))
}

/** His own clip at his gym: Media3, muted, looping, offline. Wins over YouTube. */
@Composable
fun OwnClipBox(uri: String, modifier: Modifier) {
    val context = LocalContext.current
    val exo = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.parse(uri)))
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(exo) { onDispose { exo.release() } }
    AndroidView({ PlayerView(it).apply { player = exo; useController = false } }, modifier.background(RepColors.Surface))
}

@Composable
fun VideoMessage(title: String, body: String, action: String?, modifier: Modifier, onAction: () -> Unit = {}) {
    Box(modifier.background(RepColors.Surface).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = RepType.Heading, color = RepColors.Ink)
            VSpace(6.dp)
            Text(body, style = RepType.Small, color = RepColors.Muted)
            if (action != null) { VSpace(12.dp); OutlineButton(action, onClick = onAction) }
        }
    }
}

fun canStreamVideo(context: Context, onData: Boolean): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
    return onData || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
}

/** Accepts a YouTube link or a bare id. */
fun parseYouTubeId(text: String): String? {
    val t = text.trim()
    if (Regex("^[A-Za-z0-9_-]{11}$").matches(t)) return t
    return Regex("""(?:v=|youtu\.be/|shorts/|embed/)([A-Za-z0-9_-]{11})""").find(t)?.groupValues?.get(1)
}

fun Modifier.fill() = this.fillMaxSize()
