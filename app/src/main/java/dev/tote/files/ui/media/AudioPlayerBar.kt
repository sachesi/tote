package dev.tote.files.ui.media

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tote.files.R
import dev.tote.files.model.FileItem
import kotlinx.coroutines.delay

@Immutable
data class AudioSession(
    val queue: List<FileItem>,
    val currentIndex: Int,
) {
    val currentItem: FileItem
        get() = queue[currentIndex.coerceIn(0, queue.lastIndex)]

    val hasPrevious: Boolean
        get() = currentIndex > 0

    val hasNext: Boolean
        get() = currentIndex < queue.lastIndex
}

@Stable
class AudioPlayerController(
    private val onPlaybackError: () -> Unit,
    private val onTrackEnded: () -> Unit,
) {
    private var player: MediaPlayer? = null
    var isPlaying by mutableStateOf(false)
        private set
    var positionMs by mutableIntStateOf(0)
        private set
    var durationMs by mutableIntStateOf(0)
        private set

    fun loadAndPlay(path: String) {
        release()
        val mediaPlayer = MediaPlayer()
        try {
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            mediaPlayer.setDataSource(path)
            mediaPlayer.setOnPreparedListener { mp ->
                durationMs = mp.duration.coerceAtLeast(0)
                positionMs = 0
                mp.start()
                isPlaying = true
            }
            mediaPlayer.setOnCompletionListener {
                isPlaying = false
                onTrackEnded()
            }
            mediaPlayer.setOnErrorListener { _, _, _ ->
                isPlaying = false
                onPlaybackError()
                true
            }
            mediaPlayer.prepareAsync()
            player = mediaPlayer
        } catch (_: Exception) {
            runCatching { mediaPlayer.release() }
            isPlaying = false
            onPlaybackError()
        }
    }

    fun togglePlayPause() {
        val mp = player ?: return
        if (mp.isPlaying) {
            mp.pause()
            isPlaying = false
        } else {
            mp.start()
            isPlaying = true
        }
    }

    fun seekTo(targetMs: Int) {
        val mp = player ?: return
        val clamped = targetMs.coerceIn(0, durationMs.coerceAtLeast(0))
        runCatching { mp.seekTo(clamped) }
        positionMs = clamped
    }

    fun pollPosition() {
        val mp = player ?: return
        if (isPlaying) {
            positionMs = runCatching { mp.currentPosition }.getOrDefault(positionMs)
        }
    }

    fun release() {
        val mp = player
        player = null
        isPlaying = false
        positionMs = 0
        durationMs = 0
        if (mp != null) {
            runCatching { mp.stop() }
            runCatching { mp.release() }
        }
    }
}

@Composable
fun AudioMiniPlayerBar(
    session: AudioSession,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    onError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = session.currentItem
    val controller = remember {
        AudioPlayerController(
            onPlaybackError = onError,
            onTrackEnded = {
                if (session.hasNext) {
                    onNext()
                }
            },
        )
    }

    LaunchedEffect(current.path) {
        controller.loadAndPlay(current.path)
    }
    LaunchedEffect(controller.isPlaying) {
        while (controller.isPlaying) {
            controller.pollPosition()
            delay(400L)
        }
    }
    DisposableEffect(Unit) {
        onDispose { controller.release() }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_audio),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = current.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp),
                )
                IconButton(onClick = onPrevious, enabled = session.hasPrevious) {
                    Icon(
                        painter = painterResource(R.drawable.ic_skip_previous),
                        contentDescription = stringResource(R.string.audio_previous),
                    )
                }
                IconButton(onClick = controller::togglePlayPause) {
                    Icon(
                        painter = painterResource(
                            if (controller.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow,
                        ),
                        contentDescription = stringResource(
                            if (controller.isPlaying) R.string.audio_pause else R.string.audio_play,
                        ),
                    )
                }
                IconButton(onClick = onNext, enabled = session.hasNext) {
                    Icon(
                        painter = painterResource(R.drawable.ic_skip_next),
                        contentDescription = stringResource(R.string.audio_next),
                    )
                }
                IconButton(
                    onClick = {
                        controller.release()
                        onClose()
                    },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.action_close),
                    )
                }
            }
            if (controller.durationMs > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = formatDurationMs(controller.positionMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = controller.positionMs.toFloat(),
                        onValueChange = { controller.seekTo(it.toInt()) },
                        valueRange = 0f..controller.durationMs.toFloat().coerceAtLeast(1f),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formatDurationMs(controller.durationMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun formatDurationMs(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val mins = totalSec / 60
    val secs = totalSec % 60
    return "%d:%02d".format(mins, secs)
}
