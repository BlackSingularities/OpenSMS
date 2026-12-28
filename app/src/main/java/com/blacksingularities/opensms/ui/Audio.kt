package com.blacksingularities.opensms.ui

import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.data.Attachment
import com.blacksingularities.opensms.tr
import com.blacksingularities.opensms.ui.theme.Palette

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

/** „0:07”, „12:30”. */
fun formatClock(ms: Long): String = String.format(Locale.US, "%d:%02d", ms / 60_000, ms / 1000 % 60)

/** Odtwarzacz nagrań: gra najwyżej jedno naraz. Używać na głównym wątku. */
object AudioPlayer {
    var uri by mutableStateOf<Uri?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var duration by mutableIntStateOf(0)
        private set
    private var player: MediaPlayer? = null
    private var audio: AudioManager? = null
    private var focus: AudioFocusRequest? = null

    val position: Int get() = if (duration > 0) runCatching { player?.currentPosition ?: 0 }.getOrDefault(0) else 0

    fun toggle(context: Context, source: Uri, onError: () -> Unit) {
        val p = player
        if (p != null && source == uri) {
            if (duration == 0) return
            if (playing) pause() else resume()
            return
        }
        stop()
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        audio = context.applicationContext.getSystemService(AudioManager::class.java)
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { if (it < 0) pause() }.build()
        val next = MediaPlayer()
        player = next
        uri = source
        fun failed() {
            if (player === next) stop()
            onError()
        }
        try {
            next.setAudioAttributes(attributes)
            next.setDataSource(context, source)
            next.setOnPreparedListener {
                if (player !== next) return@setOnPreparedListener
                duration = it.duration.coerceAtLeast(1)
                resume()
            }
            next.setOnCompletionListener {
                playing = false
                it.seekTo(0)
                focus?.let { f -> audio?.abandonAudioFocusRequest(f) }
            }
            next.setOnErrorListener { _, _, _ -> failed(); true }
            next.prepareAsync()
        } catch (_: Exception) {
            failed()
        }
    }

    private fun resume() {
        focus?.let { audio?.requestAudioFocus(it) }
        runCatching { player?.start() }.onSuccess { playing = true }
    }

    fun pause() {
        if (playing) runCatching { player?.pause() }
        playing = false
    }

    fun seek(fraction: Float) {
        if (duration > 0) runCatching { player?.seekTo((duration * fraction.coerceIn(0f, 1f)).toInt()) }
    }

    fun stop() {
        focus?.let { audio?.abandonAudioFocusRequest(it) }
        focus = null
        player?.release()
        player = null
        uri = null
        playing = false
        duration = 0
    }
}

/** Nagranie w dymku: odtwarzanie na miejscu, z paskiem postępu do przewijania dotknięciem. */
@Composable
fun AudioBar(uri: Uri, ink: Color, modifier: Modifier = Modifier, context: Context, onError: () -> Unit) {
    val current = AudioPlayer.uri == uri
    val playing = current && AudioPlayer.playing
    var position by remember(uri) { mutableIntStateOf(0) }
    LaunchedEffect(current, playing) {
        position = if (current) AudioPlayer.position else 0
        while (playing) {
            position = AudioPlayer.position
            delay(100)
        }
    }
    val duration = if (current) AudioPlayer.duration else 0
    Row(
        modifier.padding(6.dp).clip(RoundedCornerShape(14.dp)).background(ink.copy(alpha = 0.08f)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(ink.copy(alpha = 0.14f)).clickable { AudioPlayer.toggle(context, uri, onError) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) tr(R.string.pauza) else tr(R.string.odtworz), tint = ink)
        }
        Column(Modifier.padding(start = 10.dp).width(150.dp)) {
            Text(tr(R.string.nagranie), color = ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Box(
                Modifier.fillMaxWidth().height(18.dp).pointerInput(uri, current) {
                    if (current) detectTapGestures {
                        AudioPlayer.seek(it.x / size.width)
                        position = AudioPlayer.position
                    }
                },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(ink.copy(alpha = 0.2f)))
                if (duration > 0) Box(Modifier.fillMaxWidth((position.toFloat() / duration).coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(ink))
            }
            Text(
                if (duration > 0) formatClock(position.toLong()) + " / " + formatClock(duration.toLong()) else tr(R.string.dotknij_aby_odsluchac),
                color = ink.copy(alpha = 0.65f),
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
    }
}

/**
 * Nagrywanie głosu do MMS w formacie AMR – jedynym dźwięku, który norma MMS każe obsługiwać każdemu telefonowi.
 * Minuta zajmuje ok. 95 KB, więc nagranie samo kończy się przy limicie rozmiaru.
 */
class VoiceRecorder(private val context: Context) {
    var startedAt by mutableStateOf<Long?>(null)
        private set
    private var recorder: MediaRecorder? = null
    private var file: File? = null

    fun start(maxBytes: Int, onLimit: () -> Unit) {
        cancel()
        val out = File(File(context.cacheDir, "voice").apply { mkdirs() }, "voice-${System.currentTimeMillis()}.amr")
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.AMR_NB)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB)
            r.setAudioEncodingBitRate(12_200)
            r.setMaxFileSize(maxBytes.toLong())
            r.setOutputFile(out)
            r.setOnInfoListener { _, what, _ -> if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) onLimit() }
            r.prepare()
            r.start()
        } catch (e: Exception) {
            r.release()
            out.delete()
            throw e
        }
        recorder = r
        file = out
        startedAt = SystemClock.elapsedRealtime()
    }

    /** Kończy nagranie; null, gdy było zbyt krótkie. */
    fun finish(): Attachment? {
        val r = recorder ?: return null
        val f = file
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        recorder = null
        file = null
        startedAt = null
        if (f == null || !ok || f.length() < 200) {
            f?.delete()
            return null
        }
        return Attachment(Uri.fromFile(f), "audio/amr", f.name)
    }

    fun cancel() {
        val a = finish() ?: return
        a.uri.path?.let { File(it).delete() }
    }
}

/** Pasek nagrywania w miejscu pola pisania: kosz, czas i zakończenie. */
@Composable
fun RecordingBar(startedAt: Long, onCancel: () -> Unit, onDone: () -> Unit) {
    var elapsed by remember(startedAt) { mutableLongStateOf(0L) }
    LaunchedEffect(startedAt) {
        while (true) {
            elapsed = SystemClock.elapsedRealtime() - startedAt
            delay(200)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Palette.PanelHigh).clickable(onClick = onCancel), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Delete, tr(R.string.odrzuc_nagranie), tint = Palette.Fg)
        }
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp)).background(Palette.PanelHigh).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (elapsed / 500 % 2 == 0L) Palette.Record else Palette.Record.copy(alpha = 0.35f)))
            Text(tr(R.string.nagrywanie_1, formatClock(elapsed)), color = Palette.Fg, fontSize = 15.sp, modifier = Modifier.padding(start = 10.dp))
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(44.dp).clip(CircleShape).background(Palette.Accent).clickable(onClick = onDone), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Check, tr(R.string.zakoncz_nagranie), tint = Palette.Ink)
        }
    }
}
