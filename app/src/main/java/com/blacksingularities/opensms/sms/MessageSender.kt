package com.blacksingularities.opensms.sms

import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.tr

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsMessage
import com.blacksingularities.opensms.data.Attachment
import com.blacksingularities.opensms.data.MessageStore
import com.blacksingularities.opensms.data.Settings
import com.blacksingularities.opensms.data.Sims
import com.blacksingularities.opensms.mms.MmsSender
import java.text.Normalizer

/** Wynik wysyłki: id rozmowy, do której trafiła wiadomość; [separate] – osobne SMS-y, każdy w rozmowie swojego odbiorcy. */
data class SendResult(val threadId: Long, val asMms: Boolean, val separate: Boolean = false)

/** Wysyłka się nie udała, ale wiadomość jest już zapisana w rozmowie jako nieudana (można ją ponowić). */
class NotSentException(val threadId: Long, cause: Throwable, val separate: Boolean = false) : Exception(cause.message, cause)

/**
 * Wysyłanie: decyduje, czy wiadomość idzie jako SMS czy MMS (załączniki, rozmowa grupowa,
 * bardzo długi tekst), zapisuje ją w bazie i śledzi status wysłania i doręczenia.
 */
object MessageSender {
    const val ACTION_SENT = "com.blacksingularities.opensms.SMS_SENT"
    const val ACTION_DELIVERED = "com.blacksingularities.opensms.SMS_DELIVERED"
    const val EXTRA_SCHEDULED = "scheduled"

    fun send(
        context: Context,
        recipients: List<String>,
        text: String,
        attachments: List<Attachment> = emptyList(),
        subId: Int = -1,
        subject: String? = null,
        /** Po potwierdzeniu wysłania pokaż powiadomienie „Wysłano zaplanowaną wiadomość”. */
        scheduled: Boolean = false,
        /** Treść bez podpisu i bez usuwania polskich znaków – reakcja musi zostać rozpoznana u odbiorcy. */
        verbatim: Boolean = false,
    ): SendResult {
        require(recipients.isNotEmpty()) { tr(R.string.brak_odbiorcy) }
        val settings = Settings.get(context)
        var body = text.trim()
        if (!verbatim && settings.signature.isNotBlank() && body.isNotEmpty()) body += "\n" + settings.signature.trim()
        if (!verbatim && settings.stripAccents && attachments.isEmpty()) body = stripAccents(body)
        val sub = if (subId >= 0) subId else settings.defaultSubId.takeIf { it >= 0 } ?: Sims.defaultSmsSubId()

        val segments = if (body.isEmpty()) 0 else SmsMessage.calculateLength(body, false)[0]
        val mms = attachments.isNotEmpty() ||
            !subject.isNullOrBlank() ||
            (recipients.size > 1 && settings.groupAsMms) ||
            (settings.longAsMms && segments > settings.longAsMmsSegments)

        if (mms) {
            val threadId = MmsSender.send(context, recipients, body, attachments, sub, subject, scheduled)
            unarchive(settings, threadId)
            return SendResult(threadId, true)
        }
        val separate = recipients.size > 1
        var threadId = -1L
        // Błąd przy jednej osobie nie może zatrzymać wysyłki do pozostałych.
        var failure: Exception? = null
        for (r in recipients) {
            try {
                threadId = sendSms(context, r, body, sub, scheduled)
                unarchive(settings, threadId)
            } catch (e: NotSentException) {
                threadId = e.threadId
                if (failure == null) failure = e
            } catch (e: Exception) {
                if (failure == null) failure = e
            }
        }
        failure?.let {
            // Nic nie zostało zapisane – treść może wrócić do pola. W innym razie ponowienie całości dałoby duplikaty.
            throw if (threadId < 0) it else NotSentException((it as? NotSentException)?.threadId ?: threadId, it, separate)
        }
        return SendResult(threadId, false, separate)
    }

    /** Odpowiedź w zarchiwizowanej rozmowie wyciąga ją z archiwum. */
    private fun unarchive(settings: Settings, threadId: Long) {
        if (threadId > 0 && settings.isArchived(threadId)) settings.toggleArchived(listOf(threadId), false)
    }

    /** Wysyła jeden SMS (dzielony na części) i zapisuje go w skrzynce nadawczej. */
    fun sendSms(context: Context, address: String, body: String, subId: Int, scheduled: Boolean = false): Long {
        val settings = Settings.get(context)
        val store = MessageStore(context)
        val threadId = store.threadIdFor(listOf(address))
        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, address)
            put(Telephony.Sms.BODY, body)
            put(Telephony.Sms.DATE, System.currentTimeMillis())
            put(Telephony.Sms.READ, 1)
            put(Telephony.Sms.SEEN, 1)
            put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_OUTBOX)
            put(Telephony.Sms.THREAD_ID, threadId)
            put(Telephony.Sms.SUBSCRIPTION_ID, subId)
            put(Telephony.Sms.STATUS, if (settings.deliveryReports) Telephony.Sms.STATUS_PENDING else Telephony.Sms.STATUS_NONE)
        }
        val uri = context.contentResolver.insert(Telephony.Sms.CONTENT_URI, values) ?: error(tr(R.string.nie_mozna_zapisac_wiadomosci))
        try {
            transmit(context, uri, address, body, subId, settings.deliveryReports, scheduled)
        } catch (e: Exception) {
            throw NotSentException(threadId, e)
        }
        return threadId
    }

    /** Ponowna wysyłka nieudanego SMS (ten sam wpis w bazie). */
    fun retrySms(context: Context, uri: Uri, address: String, body: String, subId: Int) {
        MessageStore(context).setSmsType(uri, Telephony.Sms.MESSAGE_TYPE_OUTBOX)
        transmit(context, uri, address, body, subId, Settings.get(context).deliveryReports)
    }

    private fun transmit(context: Context, uri: Uri, address: String, body: String, subId: Int, delivery: Boolean, scheduled: Boolean = false) {
        try {
            val manager = Sims.smsManager(context, subId)
            val parts = manager.divideMessage(body)
            val sent = ArrayList<PendingIntent>()
            val delivered = ArrayList<PendingIntent>()
            parts.indices.forEach { i ->
                sent += statusIntent(context, ACTION_SENT, uri, i, parts.size, scheduled)
                if (delivery) delivered += statusIntent(context, ACTION_DELIVERED, uri, i, parts.size, scheduled)
            }
            if (parts.size == 1) {
                manager.sendTextMessage(address, null, body, sent[0], delivered.firstOrNull())
            } else {
                manager.sendMultipartTextMessage(address, null, parts, sent, if (delivery) delivered else null)
            }
        } catch (e: Exception) {
            MessageStore(context).setSmsType(uri, Telephony.Sms.MESSAGE_TYPE_FAILED)
            throw e
        }
    }

    private fun statusIntent(context: Context, action: String, uri: Uri, part: Int, total: Int, scheduled: Boolean): PendingIntent {
        val intent = Intent(context, SmsStatusReceiver::class.java)
            .setAction(action)
            .setData(uri)
            .putExtra(SmsStatusReceiver.EXTRA_PART, part)
            .putExtra(SmsStatusReceiver.EXTRA_PARTS, total)
            .putExtra(EXTRA_SCHEDULED, scheduled)
        return PendingIntent.getBroadcast(context, part, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
    }

    /** „Zażółć” → „Zazolc”: SMS bez polskich znaków mieści 160 zamiast 70 znaków. */
    fun stripAccents(text: String): String {
        val replaced = text.replace('ł', 'l').replace('Ł', 'L')
        return Normalizer.normalize(replaced, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
    }
}
