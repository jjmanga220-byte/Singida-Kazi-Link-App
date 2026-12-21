package com.kazilink.singida

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.*
import java.io.File

@Composable
fun Record(inbox: Inbox, other: String) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        inbox.error = if (it) "Hold again to record." else "Microphone permission required."
    }
    var recording by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        active = true
        onPauseOrDispose { active = false }
    }
    Text(if (recording) "Release to send" else "Hold to record",
        Modifier.pointerInput(active, other) {
            detectTapGestures(onPress = {
                if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    permission.launch(Manifest.permission.RECORD_AUDIO)
                    return@detectTapGestures
                }
                val file = File.createTempFile("voice", ".m4a", context.filesDir)
                @Suppress("DEPRECATION")
                val recorder = MediaRecorder()
                var sent = false
                try {
                    recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
                    recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    recorder.setAudioSamplingRate(44100)
                    recorder.setAudioEncodingBitRate(64000)
                    recorder.setMaxDuration(120000)
                    recorder.setOutputFile(file.absolutePath)
                    recorder.prepare()
                    recorder.start()
                    recording = true
                    val start = SystemClock.elapsedRealtime()
                    val released = withTimeoutOrNull(119500) { tryAwaitRelease() } ?: true
                    recorder.stop()
                    val duration = (SystemClock.elapsedRealtime() - start).coerceAtMost(120000)
                    if (released && duration >= 300) {
                        inbox.send(other, "", "voice", file.absolutePath, duration)
                        sent = true
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { inbox.error = "Unable to record. Hold a little longer." }
                finally {
                    recording = false
                    recorder.release()
                    if (!sent) file.delete()
                }
            })
        }.padding(14.dp))
}

@Composable
fun Voice(message: MessageEntity) {
    val context = LocalContext.current
    var player by remember(message.url) { mutableStateOf<ExoPlayer?>(null) }
    var position by remember { mutableLongStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleStartEffect(message.url) {
        onStopOrDispose { player?.release(); player = null; playing = false }
    }
    LaunchedEffect(player, playing) {
        val current = player ?: return@LaunchedEffect
        while (isActive) {
            position = current.currentPosition
            playing = current.playWhenReady && current.playbackState != Player.STATE_ENDED
            if (!playing) break
            delay(200)
        }
    }
    TextButton(onClick = {
        val current = player
        if (current == null) {
            player = ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(message.url))
                prepare()
                play()
            }
            playing = true
        } else if (playing) {
            current.pause()
            playing = false
        } else {
            if (current.playbackState == Player.STATE_ENDED) current.seekTo(0)
            current.play()
            playing = true
        }
    }) { Text((if (playing) "Pause" else "Play") + "  ${position / 1000} / ${message.duration / 1000}s") }
    LinearProgressIndicator(progress = { position.toFloat() / message.duration.coerceAtLeast(1) },
        modifier = Modifier.width(170.dp))
}
