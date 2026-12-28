package com.blacksingularities.opensms.sms

import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.tr

import android.app.Activity
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SmsMessage
import com.blacksingularities.opensms.data.BlockedLogEntry
import com.blacksingularities.opensms.data.Contacts
import com.blacksingularities.opensms.data.MessageStore
import com.blacksingularities.opensms.data.Settings
import com.blacksingularities.opensms.notify.Notifier
import com.blacksingularities.opensms.util.SpamFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Zakres dla krótkich zadań odbiorników (zapis do bazy, powiadomienie). */
internal val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Uruchamia [block] w tle, utrzymując odbiornik przy życiu do końca pracy. */
internal fun BroadcastReceiver.async(block: suspend () -> Unit) {
    val pending = goAsync()
    receiverScope.launch {
        try {
            block()
        } finally {
            pending.finish()
        }
    }
}

/** Powód zatrzymania; [spam] – tylko podejrzenie filtra, a nie wybór użytkownika. */
internal data class BlockVerdict(val reason: String, val spam: Boolean = false)

/** Filtr: zwraca powód blokady albo null. [checkSpam] = false dla MMS, których po zatrzymaniu nie da się odzyskać. */
internal fun blockReason(context: Context, address: String, body: String, checkSpam: Boolean = true): BlockVerdict? {
    val s = Settings.get(context)
    if (s.isBlockedNumber(address)) return BlockVerdict(tr(R.string.zablokowany_numer))
    s.blockedKeywordIn(body)?.let { return BlockVerdict(tr(R.string.slowo_kluczowe_1, it)) }
    val known = Contacts.isKnown(context, address)
    // Bez dostępu do kontaktów każdy byłby „nieznany” – wtedy ta blokada nie działa.
    if (s.blockUnknown && !known && Contacts.hasPermission(context)) return BlockVerdict(tr(R.string.nieznany_nadawca))
    val systemBlocked = runCatching {
        android.provider.BlockedNumberContract.isBlocked(context, address)
    }.getOrDefault(false)
    if (systemBlocked) return BlockVerdict(tr(R.string.zablokowany_w_systemie))
    if (checkSpam && s.spamFilter && !known && SpamFilter.isSpam(body) && !s.isTrusted(address) && !MessageStore(context).hasSentTo(address)) {
        return BlockVerdict(tr(R.string.podejrzenie_spamu), spam = true)
    }
    return null
}

/** Odbiór SMS – tylko domyślna aplikacja SMS dostaje SMS_DELIVER i sama zapisuje wiadomość. */
class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val parts = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }.getOrNull()?.filterNotNull().orEmpty()
        if (parts.isEmpty()) return
        val subId = intent.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX", intent.getIntExtra("subscription", -1))
        async {
            // Jedno doręczenie może zawierać części wiadomości od różnych nadawców – grupujemy.
            parts.groupBy { it.displayOriginatingAddress ?: it.originatingAddress ?: "" }.forEach { (address, list) ->
                val body = list.joinToString("") { it.displayMessageBody ?: it.messageBody ?: "" }
                val sent = list.first().timestampMillis
                val reason = blockReason(context, address, body)
                if (reason != null) {
                    Settings.get(context).addBlockedLog(BlockedLogEntry(address, body, System.currentTimeMillis(), reason.reason, reason.spam))
                    if (reason.spam) Notifier.showSpamStopped(context, address)
                    return@forEach
                }
                // Wiadomość klasy 0 („flash”) – zapisujemy jak zwykłą, ale powiadomienie też się pojawi.
                val uri = MessageStore(context).insertIncomingSms(address, body, sent, subId) ?: return@forEach
                val threadId = runCatching {
                    context.contentResolver.query(uri, arrayOf("thread_id"), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
                }.getOrNull() ?: return@forEach
                // Nowa wiadomość od razu wyciąga rozmowę z kosza, zanim zadziała jego czyszczenie.
                Settings.get(context).toggleTrashed(listOf(threadId), false)
                Notifier.showIncoming(context, threadId)
            }
        }
    }
}

/** Wynik wysłania i raport doręczenia dla każdej części SMS. */
class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val uri = intent.data ?: return
        val part = intent.getIntExtra(EXTRA_PART, 0)
        val total = intent.getIntExtra(EXTRA_PARTS, 1)
        val code = resultCode
        val scheduled = intent.getBooleanExtra(MessageSender.EXTRA_SCHEDULED, false)
        async {
            val store = MessageStore(context)
            when (intent.action) {
                MessageSender.ACTION_SENT -> {
                    if (code == Activity.RESULT_OK) {
                        if (part == total - 1 && currentType(context, uri) != Telephony.Sms.MESSAGE_TYPE_FAILED) {
                            store.setSmsType(uri, Telephony.Sms.MESSAGE_TYPE_SENT)
                            if (scheduled) Notifier.threadOf(context, uri)?.let { id ->
                                Notifier.showScheduledSent(context, id, Contacts.title(context, store.threadAddresses(id)))
                            }
                        }
                    } else {
                        // Zawieść może dowolna część; powiadomienie wystarczy jedno.
                        val already = currentType(context, uri) == Telephony.Sms.MESSAGE_TYPE_FAILED
                        store.setSmsType(uri, Telephony.Sms.MESSAGE_TYPE_FAILED)
                        if (!already) Notifier.showFailed(context, uri, errorText(code), force = scheduled)
                    }
                }
                MessageSender.ACTION_DELIVERED -> {
                    val pdu = intent.getByteArrayExtra("pdu") ?: return@async
                    val format = intent.getStringExtra("format")
                    val status = runCatching { SmsMessage.createFromPdu(pdu, format).status }.getOrDefault(0)
                    val value = when {
                        status == Telephony.Sms.STATUS_NONE -> return@async
                        status >= Telephony.Sms.STATUS_FAILED -> Telephony.Sms.STATUS_FAILED
                        status >= Telephony.Sms.STATUS_PENDING -> Telephony.Sms.STATUS_PENDING
                        else -> Telephony.Sms.STATUS_COMPLETE
                    }
                    // Wieloczęściowa: doręczona, gdy dotrze ostatnia część.
                    if (value == Telephony.Sms.STATUS_COMPLETE && part != total - 1) return@async
                    runCatching { context.contentResolver.update(uri, ContentValues().apply { put(Telephony.Sms.STATUS, value) }, null, null) }
                }
            }
        }
    }

    private fun currentType(context: Context, uri: android.net.Uri): Int? = runCatching {
        context.contentResolver.query(uri, arrayOf(Telephony.Sms.TYPE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getInt(0) else null }
    }.getOrNull()

    companion object {
        const val EXTRA_PART = "part"
        const val EXTRA_PARTS = "parts"

        fun errorText(code: Int): String = when (code) {
            SmsManager.RESULT_ERROR_NO_SERVICE -> tr(R.string.brak_zasiegu)
            SmsManager.RESULT_ERROR_RADIO_OFF -> tr(R.string.tryb_samolotowy_lub_wylaczone_radio)
            SmsManager.RESULT_ERROR_NULL_PDU -> tr(R.string.blad_wiadomosci)
            SmsManager.RESULT_ERROR_LIMIT_EXCEEDED -> tr(R.string.przekroczono_limit_wysylania)
            SmsManager.RESULT_ERROR_SHORT_CODE_NOT_ALLOWED, SmsManager.RESULT_ERROR_SHORT_CODE_NEVER_ALLOWED -> tr(R.string.numer_skrocony_zablokowany)
            SmsManager.RESULT_ERROR_FDN_CHECK_FAILURE -> tr(R.string.numer_spoza_listy_wybierania_ustalonego)
            else -> tr(R.string.blad_wysylania_kod_1, code)
        }
    }
}

/** Szybka odpowiedź „wyślij SMS” z ekranu połączenia przychodzącego. */
class HeadlessSmsSendService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val text = intent?.getStringExtra(Intent.EXTRA_TEXT)
        val recipients = intent?.data?.schemeSpecificPart?.substringBefore('?')?.split(',', ';')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        if (!text.isNullOrBlank() && recipients.isNotEmpty()) {
            receiverScope.launch {
                runCatching { MessageSender.send(applicationContext, recipients, text) }.onFailure { e ->
                    if (e is NotSentException) Notifier.showFailed(applicationContext, e.threadId, e.message ?: tr(R.string.nie_udalo_sie_wyslac), force = true)
                }
                stopSelf(startId)
            }
        } else {
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }
}
