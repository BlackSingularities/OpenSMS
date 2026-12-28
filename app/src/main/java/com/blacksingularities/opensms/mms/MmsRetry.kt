package com.blacksingularities.opensms.mms

import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.SmsManager
import com.blacksingularities.opensms.data.Settings

/**
 * Ponawianie MMS po chwilowym błędzie: po 1, 5, 20 i 60 minutach. Stan („s|id|próba|czas” dla wysyłki,
 * „d|id|próba|czas” dla pobierania) jest w ustawieniach, więc przetrwa restart telefonu.
 */
object MmsRetry {
    const val ACTION = "com.blacksingularities.opensms.MMS_RETRY"
    const val SEND = "s"
    const val DOWNLOAD = "d"
    private const val EXTRA_KIND = "kind"
    private val DELAYS_MIN = longArrayOf(1, 5, 20, 60)

    data class Entry(val kind: String, val id: Long, val attempt: Int, val at: Long) {
        override fun toString() = "$kind|$id|$attempt|$at"
    }

    fun parse(s: String): Entry? {
        val p = s.split('|').takeIf { it.size == 4 } ?: return null
        return Entry(p[0], p[1].toLongOrNull() ?: return null, p[2].toIntOrNull() ?: return null, p[3].toLongOrNull() ?: return null)
    }

    /** Odstęp przed kolejną próbą; null – próby się skończyły. */
    fun delayFor(attempt: Int): Long? = DELAYS_MIN.getOrNull(attempt)?.times(60_000L)

    /**
     * Czy wysyłkę wolno powtórzyć samodzielnie: tylko gdy wiadomość na pewno nie dotarła do centrum MMS (brak sieci)
     * albo centrum zgłosiło błąd chwilowy. Przerwane połączenie mogło ją już dostarczyć – powtórka dałaby duplikat.
     */
    fun canResend(resultCode: Int, responseStatus: Int?): Boolean = when (resultCode) {
        Activity.RESULT_OK -> responseStatus != null && responseStatus in 0xC0..0xDF
        SmsManager.MMS_ERROR_UNABLE_CONNECT_MMS, SmsManager.MMS_ERROR_RETRY, SmsManager.MMS_ERROR_NO_DATA_NETWORK -> true
        else -> false
    }

    fun pending(context: Context, kind: String, id: Long): Entry? =
        Settings.get(context).mmsRetries.firstNotNullOfOrNull { s -> parse(s)?.takeIf { it.kind == kind && it.id == id } }

    /** Ustawia kolejną próbę; false, gdy ponawianie jest wyłączone albo próby się skończyły. */
    @Synchronized
    fun schedule(context: Context, kind: String, id: Long): Boolean {
        val s = Settings.get(context)
        val before = pending(context, kind, id)
        val attempt = before?.attempt ?: 0
        val delay = delayFor(attempt)
        if (!s.autoRetryMms || delay == null) {
            clear(context, kind, id)
            return false
        }
        val next = Entry(kind, id, attempt + 1, System.currentTimeMillis() + delay)
        s.mmsRetries = s.mmsRetries.filterNot { it == before?.toString() }.toSet() + next.toString()
        arm(context, next)
        return true
    }

    @Synchronized
    fun clear(context: Context, kind: String, id: Long) {
        val s = Settings.get(context)
        val e = pending(context, kind, id) ?: return
        s.mmsRetries = s.mmsRetries - e.toString()
        context.getSystemService(AlarmManager::class.java)?.cancel(intent(context, e))
    }

    /** Alarmy po restarcie. Próba w toku (czas 0) zostaje w spokoju – drugi alarm wysłałby wiadomość podwójnie. */
    fun rearmAll(context: Context) {
        Settings.get(context).mmsRetries.mapNotNull(::parse).filter { it.at > 0 }.forEach { arm(context, it) }
    }

    private fun arm(context: Context, e: Entry) {
        val at = e.at.coerceAtLeast(System.currentTimeMillis() + 1000)
        context.getSystemService(AlarmManager::class.java)?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(context, e))
    }

    private fun intent(context: Context, e: Entry): PendingIntent = PendingIntent.getBroadcast(
        context,
        if (e.kind == SEND) 2 else 3,
        Intent(context, MmsStatusReceiver::class.java).setAction(ACTION).setData(Uri.parse("content://mms/${e.id}")).putExtra(EXTRA_KIND, e.kind),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Alarm: następna próba. Wpis zostaje, bo trzyma licznik prób. */
    internal fun fire(context: Context, intent: Intent) {
        val id = intent.data?.lastPathSegment?.toLongOrNull() ?: return
        val kind = intent.getStringExtra(EXTRA_KIND) ?: return
        val entry = pending(context, kind, id) ?: return
        // Wiadomość mogła w międzyczasie zniknąć (usunięta, wysłana ręcznie).
        val exists = runCatching {
            context.contentResolver.query(Uri.parse("content://mms/$id"), arrayOf("_id"), null, null, null)?.use { it.count > 0 }
        }.getOrNull() ?: false
        if (!exists) return clear(context, kind, id)
        // Znacznik „trwa próba”: czas miniony, więc rozmowa nie pokazuje już zapowiedzi.
        synchronized(this) {
            val s = Settings.get(context)
            s.mmsRetries = s.mmsRetries - entry.toString() + entry.copy(at = 0).toString()
        }
        if (kind == SEND) MmsSender.resendAutomatically(context, id) else MmsDownloader.downloadAutomatically(context, id)
    }
}
