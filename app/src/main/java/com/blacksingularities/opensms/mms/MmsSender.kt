package com.blacksingularities.opensms.mms

import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.tr

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Telephony
import androidx.core.content.FileProvider
import com.blacksingularities.opensms.data.Attachment
import com.blacksingularities.opensms.data.MessageStore
import com.blacksingularities.opensms.data.Settings
import com.blacksingularities.opensms.data.Sims
import com.blacksingularities.opensms.sms.MessageSender
import com.blacksingularities.opensms.sms.NotSentException
import com.blacksingularities.opensms.notify.Notifier
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Wysyłanie MMS: zdjęcia są zmniejszane do limitu operatora, wiadomość trafia do skrzynki
 * nadawczej, a PDU m-send-req przekazujemy systemowi (SmsManager.sendMultimediaMessage).
 */
object MmsSender {
    const val ACTION_MMS_SENT = "com.blacksingularities.opensms.MMS_SENT"
    const val EXTRA_FILE = "file"

    fun send(
        context: Context,
        recipients: List<String>,
        text: String,
        attachments: List<Attachment>,
        subId: Int,
        subject: String?,
        scheduled: Boolean = false,
    ): Long {
        val settings = Settings.get(context)
        val limit = settings.mmsLimit.bytes
        val parts = buildParts(context, text, attachments, limit)
        val store = MessageStore(context)
        val threadId = store.threadIdFor(recipients)
        val transactionId = "T" + java.lang.Long.toHexString(System.currentTimeMillis()) + (1000..9999).random()
        val mmsUri = MmsPersister.insert(
            context = context,
            box = Telephony.Mms.MESSAGE_BOX_OUTBOX,
            threadId = threadId,
            from = null,
            to = recipients,
            cc = emptyList(),
            subject = subject,
            date = System.currentTimeMillis() / 1000,
            messageId = null,
            transactionId = transactionId,
            messageType = MessageStore.M_SEND_REQ,
            parts = parts,
            read = true,
            subId = subId,
            deliveryReport = settings.deliveryReports,
        ) ?: error(tr(R.string.nie_mozna_zapisac_mms))
        try {
            dispatch(context, mmsUri, transactionId, recipients, subject, parts, subId, scheduled)
        } catch (e: Exception) {
            markFailed(context, mmsUri)
            throw NotSentException(threadId, e)
        }
        return threadId
    }

    /** Kolejna próba z alarmu [MmsRetry]. */
    internal fun resendAutomatically(context: Context, mmsId: Long) {
        val uri = Uri.parse("content://mms/$mmsId")
        val e = runCatching { resend(context, mmsId) }.exceptionOrNull() ?: return
        if (MmsRetry.schedule(context, MmsRetry.SEND, mmsId)) {
            // Błąd zgłoszony od razu oznaczył wiadomość jako nieudaną, a ona wciąż czeka na kolejną próbę.
            val s = Settings.get(context)
            s.failedMms = s.failedMms - mmsId.toString()
        } else {
            markFailed(context, uri)
            Notifier.showFailed(context, uri, e.message ?: tr(R.string.nie_udalo_sie_wyslac))
        }
    }

    /** Ponowna wysyłka MMS zapisanego w bazie (z ręki – licznik prób zaczyna się od nowa). */
    fun retry(context: Context, mmsId: Long) {
        MmsRetry.clear(context, MmsRetry.SEND, mmsId)
        resend(context, mmsId)
    }

    private fun resend(context: Context, mmsId: Long) {
        val s = Settings.get(context)
        s.failedMms = s.failedMms - mmsId.toString()
        val uri = Uri.parse("content://mms/$mmsId")
        val cr = context.contentResolver
        var subject: String? = null
        var subId = -1
        var savedTid: String? = null
        cr.query(uri, arrayOf("sub", "sub_cs", "sub_id", "tr_id"), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                subject = MessageStore.decodeMmsText(c.getString(0), c.getInt(1)).takeIf { it.isNotBlank() }
                subId = c.getInt(2)
                savedTid = c.getString(3)
            }
        }
        val to = ArrayList<String>()
        cr.query(Uri.parse("content://mms/$mmsId/addr"), arrayOf("address", "type"), null, null, null)?.use { c ->
            while (c.moveToNext()) if (c.getInt(1) == MessageStore.ADDR_TO) c.getString(0)?.let(to::add)
        }
        val parts = MmsPersister.readParts(context, mmsId)
        cr.update(uri, ContentValues().apply { put("msg_box", Telephony.Mms.MESSAGE_BOX_OUTBOX); put("d_rpt", if (s.deliveryReports) 128 else 129) }, null, null)
        // Ten sam numer transakcji pozwala centrum MMS rozpoznać powtórkę tej samej wiadomości.
        val tid = savedTid?.takeIf { it.isNotBlank() } ?: ("T" + java.lang.Long.toHexString(System.currentTimeMillis()))
        try {
            dispatch(context, uri, tid, to, subject, parts, subId)
        } catch (e: Exception) {
            markFailed(context, uri)
            throw e
        }
    }

    private fun dispatch(
        context: Context,
        mmsUri: Uri,
        transactionId: String,
        to: List<String>,
        subject: String?,
        parts: List<Pdu.Part>,
        subId: Int,
        scheduled: Boolean = false,
    ) {
        val pdu = Pdu.encodeSendReq(transactionId, to, subject, parts, Settings.get(context).deliveryReports)
        val dir = File(context.cacheDir, "mms").apply { mkdirs() }
        val file = File(dir, "send-${mmsUri.lastPathSegment}-${System.currentTimeMillis()}.pdu")
        file.writeBytes(pdu)
        val contentUri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val intent = Intent(context, MmsStatusReceiver::class.java)
            .setAction(ACTION_MMS_SENT)
            .setData(mmsUri)
            .putExtra(EXTRA_FILE, file.absolutePath)
            .putExtra(MessageSender.EXTRA_SCHEDULED, scheduled)
        val pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        try {
            Sims.smsManager(context, subId).sendMultimediaMessage(context, contentUri, null, null, pending)
        } catch (e: Exception) {
            markFailed(context, mmsUri)
            file.delete()
            throw e
        }
    }

    fun markFailed(context: Context, mmsUri: Uri) {
        val id = mmsUri.lastPathSegment ?: return
        val s = Settings.get(context)
        s.failedMms = s.failedMms + id
        // Dotknięcie bazy odświeża listę (obserwatorzy treści).
        runCatching { context.contentResolver.update(mmsUri, ContentValues().apply { put("msg_box", Telephony.Mms.MESSAGE_BOX_OUTBOX) }, null, null) }
    }

    /** Gotowe do wysłania załączniki zaplanowanych wiadomości. */
    private fun scheduledDir(context: Context) = File(context.filesDir, "scheduled")

    /** Kopiuje i zmniejsza załączniki przy planowaniu: dostęp do wybranych plików wygasa, a wysyłka o czasie ma mało czasu. */
    fun prepare(context: Context, id: Long, text: String, attachments: List<Attachment>, limit: Int): List<Attachment> {
        if (attachments.isEmpty()) return emptyList()
        val dir = File(scheduledDir(context), id.toString()).apply { mkdirs() }
        try {
            // Podpis dokleja się dopiero przy wysyłce, a zapas chroni przed ponownym zmniejszaniem o czasie.
            val reserve = Settings.get(context).signature.toByteArray(Charsets.UTF_8).size + 1024
            return fitAttachments(context, text, attachments, limit - reserve).mapIndexed { i, p ->
                val file = File(dir, "$i-${p.name}")
                file.writeBytes(p.data)
                Attachment(Uri.fromFile(file), p.contentType, p.name ?: file.name)
            }
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw e
        }
    }

    fun dropPrepared(context: Context, id: Long) {
        File(scheduledDir(context), id.toString()).deleteRecursively()
    }

    /** Pliki zaplanowanych wiadomości, których już nie ma na liście (np. po przerwanej edycji). */
    fun cleanupPrepared(context: Context, keep: Set<Long>) {
        val limit = System.currentTimeMillis() - 24 * 3600_000L
        scheduledDir(context).listFiles()?.filter { it.name.toLongOrNull() !in keep && it.lastModified() < limit }?.forEach { it.deleteRecursively() }
    }

    private fun isPrepared(context: Context, uri: Uri): Boolean =
        uri.scheme == "file" && uri.path?.let { File(it).canonicalPath.startsWith(scheduledDir(context).canonicalPath + File.separator) } == true

    private fun read(context: Context, uri: Uri): ByteArray =
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error(tr(R.string.nie_mozna_odczytac_zalacznika))

    private fun size(context: Context, uri: Uri): Long =
        runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L

    /** Załączniki zmniejszone tak, żeby razem z tekstem zmieściły się w [limit]. */
    private fun fitAttachments(context: Context, text: String, attachments: List<Attachment>, limit: Int): List<Pdu.Part> {
        // Zapas na nagłówki PDU i SMIL.
        val budget = limit - text.toByteArray(Charsets.UTF_8).size - 4096
        fun isImage(a: Attachment) = a.mime.startsWith("image/") && a.mime != "image/gif"
        fun isVideo(a: Attachment) = a.mime.startsWith("video/")
        fun tooBig(a: Attachment, bytes: Long): Nothing = error(tr(R.string.zalacznik_1_jest_za_duzy, a.name, bytes / 1024))
        // Pliki, których nie da się zmniejszyć, zajmują miejsce jako pierwsze.
        var left = budget
        val fixed = attachments.map { a ->
            if (isImage(a) || isVideo(a)) return@map null
            size(context, a.uri).let { if (it > budget) tooBig(a, it) }
            read(context, a.uri).also { left -= it.size; if (left < 0) tooBig(a, it.size.toLong()) }
        }
        // Resztą dzielą się zdjęcia i filmy; film dostaje czterokrotnie więcej niż zdjęcie.
        var weight = attachments.sumOf { a -> if (isVideo(a)) VIDEO_WEIGHT else if (isImage(a)) 1 else 0 }
        return attachments.mapIndexed { i, a ->
            var name = sanitizeName(a.name, i)
            var mime = a.mime
            val w = if (isVideo(a)) VIDEO_WEIGHT else if (isImage(a)) 1 else 0
            val share = if (w == 0) 0 else (left.toLong() * w / weight).toInt()
            val known = if (w == 0) -1L else size(context, a.uri)
            val data = fixed[i] ?: when {
                // Już zmniejszone przy planowaniu – drugie przekodowanie tylko psułoby jakość.
                isPrepared(context, a.uri) && known in 1..share -> read(context, a.uri)
                isVideo(a) -> if (known in 1..share && a.mime in setOf("video/mp4", "video/3gpp")) {
                    read(context, a.uri)
                } else {
                    mime = "video/mp4"
                    name = name.substringBeforeLast('.') + ".mp4"
                    VideoShrinker.shrink(context, a.uri, share)
                }
                else -> {
                    mime = "image/jpeg"
                    name = name.substringBeforeLast('.') + ".jpg"
                    if (share < MIN_IMAGE) tooBig(a, known.coerceAtLeast(0))
                    compressImage(context, a.uri, share)
                }
            }
            // Niewykorzystane miejsce przechodzi na następne załączniki.
            if (w > 0) {
                left -= data.size
                weight -= w
            }
            Pdu.Part(mime, data, name = name, contentId = name, contentLocation = name)
        }
    }

    private const val VIDEO_WEIGHT = 4
    private const val MIN_IMAGE = 8 * 1024

    /** Części MMS: SMIL, tekst i załączniki (zdjęcia i filmy zmniejszone do limitu). */
    fun buildParts(context: Context, text: String, attachments: List<Attachment>, limit: Int): List<Pdu.Part> {
        val media = fitAttachments(context, text, attachments, limit)
        val textBytes = text.toByteArray(Charsets.UTF_8)
        val out = ArrayList<Pdu.Part>()
        val textPart = if (text.isNotEmpty()) Pdu.Part("text/plain", textBytes, name = "text_0.txt", contentId = "text_0.txt", contentLocation = "text_0.txt", charset = 106) else null
        out += Pdu.Part("application/smil", smil(media, textPart).toByteArray(Charsets.UTF_8), name = "smil.xml", contentId = "smil", contentLocation = "smil.xml")
        out += media
        if (textPart != null) out += textPart
        return out
    }

    private fun sanitizeName(name: String, i: Int): String {
        val clean = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(40)
        return clean.ifBlank { "part_$i" }
    }

    /** Prezentacja SMIL: każdy załącznik na osobnym slajdzie, tekst na ostatnim. */
    private fun smil(media: List<Pdu.Part>, text: Pdu.Part?): String {
        val sb = StringBuilder()
        sb.append("<smil><head><layout><root-layout width=\"100%\" height=\"100%\"/>")
        sb.append("<region id=\"Image\" left=\"0\" top=\"0\" width=\"100%\" height=\"80%\" fit=\"meet\"/>")
        sb.append("<region id=\"Text\" left=\"0\" top=\"80%\" width=\"100%\" height=\"20%\" fit=\"scroll\"/>")
        sb.append("</layout></head><body>")
        media.forEachIndexed { i, p ->
            sb.append("<par dur=\"5000ms\">")
            val tag = when {
                p.contentType.startsWith("image/") -> "img"
                p.contentType.startsWith("video/") -> "video"
                p.contentType.startsWith("audio/") -> "audio"
                else -> "ref"
            }
            val region = if (tag == "img" || tag == "video") " region=\"Image\"" else ""
            sb.append("<$tag src=\"${p.contentLocation}\"$region/>")
            if (i == media.lastIndex && text != null) sb.append("<text src=\"${text.contentLocation}\" region=\"Text\"/>")
            sb.append("</par>")
        }
        if (media.isEmpty() && text != null) sb.append("<par dur=\"5000ms\"><text src=\"${text.contentLocation}\" region=\"Text\"/></par>")
        sb.append("</body></smil>")
        return sb.toString()
    }

    /** JPEG mieszczący się w [maxBytes]: najpierw jakość, potem rozdzielczość. */
    fun compressImage(context: Context, uri: Uri, maxBytes: Int): ByteArray {
        var maxSide = 1600
        while (true) {
            val bitmap = decode(context, uri, maxSide)
            for (q in intArrayOf(88, 80, 70, 60, 50)) {
                val out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, q, out)
                if (out.size() <= maxBytes || (maxSide <= 320 && q == 50)) {
                    bitmap.recycle()
                    return out.toByteArray()
                }
            }
            bitmap.recycle()
            maxSide = (maxSide * 0.75).toInt()
        }
    }

    private fun decode(context: Context, uri: Uri, maxSide: Int): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = maxSide.toFloat() / maxOf(w, h)
            if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
        }
    }

    /** Nazwa i typ pliku wybranego przez użytkownika. */
    fun describe(context: Context, uri: Uri): Attachment {
        val cr = context.contentResolver
        var name = uri.lastPathSegment ?: "plik"
        runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { name = it }
            }
        }
        val mime = cr.getType(uri) ?: guessMime(name)
        return Attachment(uri, mime, name)
    }

    private fun guessMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "mp4" -> "video/mp4"
        "3gp" -> "video/3gpp"
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/mp4"
        "amr" -> "audio/amr"
        "ogg" -> "audio/ogg"
        "vcf" -> "text/x-vcard"
        "txt" -> "text/plain"
        else -> "application/octet-stream"
    }
}
