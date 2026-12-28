package com.blacksingularities.opensms.mms

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.tr
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** Parametry zmniejszonego filmu; [height] – krótszy bok obrazu. */
data class VideoPlan(val videoBitrate: Int, val audioBitrate: Int, val height: Int, val fps: Float)

/** Najniższa jakość, przy której film jeszcze coś pokazuje. */
private const val MIN_VIDEO = 48_000
private const val CONTAINER = 0.92f

private fun audioFor(total: Long) = if (total < 160_000) 16_000 else 32_000

/** Dobiera jakość filmu do limitu; null, gdy film jest za długi, żeby zmieścić się w czytelnej postaci. */
fun planVideo(durationMs: Long, maxBytes: Int, hasAudio: Boolean): VideoPlan? {
    if (durationMs <= 0 || maxBytes <= 0) return null
    val total = (maxBytes * 8000L * CONTAINER / durationMs).toLong()
    val audio = if (hasAudio) audioFor(total) else 0
    val video = total - audio
    if (video < MIN_VIDEO) return null
    return VideoPlan(
        videoBitrate = video.coerceAtMost(2_000_000).toInt(),
        audioBitrate = audio,
        height = when {
            video >= 900_000 -> 480
            video >= 350_000 -> 360
            video >= 130_000 -> 240
            else -> 144
        },
        fps = if (video >= 350_000) 24f else 15f,
    )
}

/** Najdłuższy film (w sekundach), który zmieści się w limicie. */
fun maxVideoSeconds(maxBytes: Int): Long = (maxBytes * 8L * CONTAINER / (MIN_VIDEO + 16_000)).toLong()

/** Zmniejszanie filmów do limitu MMS sprzętowym koderem telefonu (H.264 + AAC w MP4). */
@OptIn(UnstableApi::class)
object VideoShrinker {
    private const val TIMEOUT_MIN = 5L

    /** Wywoływać poza głównym wątkiem. Zwraca plik MP4 nie większy niż [maxBytes]. */
    fun shrink(context: Context, uri: Uri, maxBytes: Int): ByteArray {
        val (duration, audio, side) = MediaMetadataRetriever().use { r ->
            r.setDataSource(context, uri)
            fun int(key: Int) = r.extractMetadata(key)?.toIntOrNull() ?: Int.MAX_VALUE
            Triple(
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes",
                minOf(int(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH), int(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)),
            )
        }
        if (duration <= 0) error(tr(R.string.nie_mozna_odczytac_zalacznika))
        val dir = File(context.cacheDir, "mms").apply { mkdirs() }
        val file = File(dir, "video-${System.nanoTime()}.mp4")
        try {
            // Koder nie trafia dokładnie w zadany rozmiar – przy przekroczeniu druga i trzecia próba celują niżej.
            var target = maxBytes
            repeat(3) {
                val plan = planVideo(duration, target, audio) ?: error(tr(R.string.film_za_dlugi_1, maxVideoSeconds(maxBytes)))
                encode(context, uri, file, plan.copy(height = minOf(plan.height, side)))
                if (file.length() in 1..maxBytes) return file.readBytes()
                target = (target.toDouble() * maxBytes / file.length().coerceAtLeast(1) * 0.92).toInt()
            }
            error(tr(R.string.film_za_dlugi_1, maxVideoSeconds(maxBytes)))
        } finally {
            file.delete()
        }
    }

    private fun encode(context: Context, uri: Uri, file: File, plan: VideoPlan) {
        val done = CompletableFuture<Unit>()
        val main = Handler(Looper.getMainLooper())
        var transformer: Transformer? = null
        main.post {
            try {
                val encoders = DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(plan.videoBitrate).build())
                    .apply { if (plan.audioBitrate > 0) setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(plan.audioBitrate).build()) }
                    .setEnableFallback(true)
                    .build()
                val item = EditedMediaItem.Builder(MediaItem.fromUri(uri))
                    .setEffects(
                        Effects(
                            emptyList(),
                            listOf(FrameDropEffect.createDefaultFrameDropEffect(plan.fps), Presentation.createForShortSide(plan.height)),
                        ),
                    )
                    .build()
                transformer = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .setEncoderFactory(encoders)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, result: ExportResult) {
                            done.complete(Unit)
                        }

                        override fun onError(composition: Composition, result: ExportResult, exception: ExportException) {
                            done.completeExceptionally(exception)
                        }
                    })
                    .build()
                    .also { it.start(item, file.absolutePath) }
            } catch (e: Exception) {
                done.completeExceptionally(e)
            }
        }
        try {
            done.get(TIMEOUT_MIN, TimeUnit.MINUTES)
        } catch (e: Exception) {
            main.post { runCatching { transformer?.cancel() } }
            throw IllegalStateException(tr(R.string.nie_mozna_zmniejszyc_filmu), e)
        }
    }
}
