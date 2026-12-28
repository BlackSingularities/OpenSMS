package com.blacksingularities.opensms.notify

import com.blacksingularities.opensms.tr

import com.blacksingularities.opensms.schedule.ScheduledSendReceiver
import com.blacksingularities.opensms.schedule.Scheduler
import com.blacksingularities.opensms.data.ScheduledMessage
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.LocusIdCompat
import com.blacksingularities.opensms.MainActivity
import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.data.Contacts
import com.blacksingularities.opensms.data.canReplyTo
import com.blacksingularities.opensms.data.Message
import com.blacksingularities.opensms.data.MessageStore
import com.blacksingularities.opensms.data.Settings
import com.blacksingularities.opensms.sms.MessageSender
import com.blacksingularities.opensms.sms.NotSentException
import com.blacksingularities.opensms.sms.async
import com.blacksingularities.opensms.ui.CopyActivity
import com.blacksingularities.opensms.util.NotificationText
import com.blacksingularities.opensms.util.OneTimeCode

/**
 * Powiadomienia o wiadomościach: styl rozmowy (MessagingStyle), odpowiedź bez otwierania
 * aplikacji, „Przeczytane” i kopiowanie kodu jednorazowego jednym dotknięciem.
 */
object Notifier {
    const val CHANNEL_MESSAGES = "messages"
    const val CHANNEL_ALERTS = "alerts"
    const val CHANNEL_UPDATES = "updates"
    const val CHANNEL_BLOCKED = "blocked"
    const val EXTRA_THREAD = "thread_id"
    const val EXTRA_BLOCKED_LOG = "blocked_log"

    /** Rozmowa otwarta na ekranie – nie pokazujemy dla niej powiadomień. */
    @Volatile
    var activeThread: Long = -1

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_MESSAGES, tr(R.string.wiadomosci), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = tr(R.string.nowe_sms_i_mms)
                    enableVibration(true)
                },
                NotificationChannel(CHANNEL_ALERTS, tr(R.string.bledy_i_zaplanowane), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = tr(R.string.nieudane_wysylanie_mms_do_pobrania)
                },
                NotificationChannel(CHANNEL_BLOCKED, tr(R.string.zatrzymane_wiadomosci), NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_UPDATES, tr(R.string.aktualizacje), NotificationManager.IMPORTANCE_LOW),
            ),
        )
    }

    private fun soundChannelId(threadId: Long) = "thread_$threadId"

    /**
     * Osobny kanał rozmowy (własny dźwięk i wibracja), o ile istnieje. Od Androida 11 to ten sam kanał, który
     * użytkownik może utworzyć, przytrzymując powiadomienie rozmowy.
     */
    fun soundChannel(context: Context, threadId: Long): NotificationChannel? {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return null
        if (Build.VERSION.SDK_INT < 30) return nm.getNotificationChannel(soundChannelId(threadId))
        // Gdy kanału rozmowy nie ma, system oddaje kanał nadrzędny.
        return nm.getNotificationChannel(CHANNEL_MESSAGES, ConversationShortcuts.id(threadId))?.takeIf { it.conversationId != null }
    }

    /** Tworzy kanał rozmowy; dźwięk wybiera się potem w ustawieniach systemu. */
    fun createSoundChannel(context: Context, threadId: Long, title: String): NotificationChannel? {
        soundChannel(context, threadId)?.let { return it }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return null
        val base = nm.getNotificationChannel(CHANNEL_MESSAGES)
        val channel = NotificationChannel(soundChannelId(threadId), title, NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(base?.shouldVibrate() ?: true)
            if (base != null) setSound(base.sound, base.audioAttributes)
            if (Build.VERSION.SDK_INT >= 30) setConversationId(CHANNEL_MESSAGES, ConversationShortcuts.id(threadId))
        }
        nm.createNotificationChannel(channel)
        return soundChannel(context, threadId)
    }

    fun dropSoundChannel(context: Context, threadId: Long) {
        val id = soundChannel(context, threadId)?.id ?: return
        runCatching { context.getSystemService(NotificationManager::class.java)?.deleteNotificationChannel(id) }
    }

    private fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun openThreadIntent(context: Context, threadId: Long): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(EXTRA_THREAD, threadId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, threadId.toInt(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun showIncoming(context: Context, threadId: Long) {
        val s = Settings.get(context)
        if (!s.notifications || s.isMuted(threadId) || threadId == activeThread || !canNotify(context)) return
        val store = MessageStore(context)
        val unread = store.unreadIn(threadId)
        if (unread.isEmpty()) {
            cancel(context, threadId)
            return
        }
        val addresses = store.threadAddresses(threadId).ifEmpty { listOf(unread.last().address) }
        val title = Contacts.title(context, addresses)
        val group = addresses.size > 1
        val me = Person.Builder().setName(tr(R.string.ty)).setKey("me").build()
        val style = NotificationCompat.MessagingStyle(me)
        if (group) style.setConversationTitle(title).setGroupConversation(true)
        // Każdy nadawca ma swój awatar (zdjęcie albo inicjały) – Android pokazuje go zamiast ikony aplikacji.
        val people = HashMap<String, Person>()
        fun person(address: String): Person = people.getOrPut(address) {
            val face = NotificationAvatars.face(context, address)
            val contact = Contacts.lookup(context, address)
            Person.Builder()
                .setName(face.name)
                .setKey(address)
                .setIcon(runCatching { NotificationAvatars.icon(context, face) }.getOrNull())
                .apply {
                    // Powiązanie z kontaktem: tryb „Nie przeszkadzać” rozpoznaje wtedy ważne osoby.
                    val key = contact?.lookupKey
                    if (contact != null && key != null) {
                        setUri(ContactsContract.Contacts.getLookupUri(contact.contactId, key).toString())
                    }
                }
                .build()
        }
        val texts = unread.map { m -> previewText(s.notificationPreview, m) }
        unread.forEachIndexed { i, m -> style.addMessage(texts[i], m.date, person(m.address)) }
        val last = unread.last()
        val n = NotificationCompat.Builder(context, soundChannel(context, threadId)?.id ?: CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF000000.toInt())
            .setStyle(style)
            .setContentTitle(title)
            .setContentText(texts.last())
            .setLargeIcon(NotificationAvatars.largeIcon(context, addresses))
            .setWhen(last.date)
            .setShowWhen(true)
            .setContentIntent(openThreadIntent(context, threadId))
            .setDeleteIntent(action(context, NotificationActionReceiver.ACTION_DISMISS, threadId))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setNumber(unread.size)
            .setVisibility(
                if (s.lockScreenContent && s.notificationPreview) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE,
            )
            .setPublicVersion(
                NotificationCompat.Builder(context, CHANNEL_MESSAGES)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(0xFF000000.toInt())
                    .setWhen(last.date)
                    .setContentTitle("OpenSMS")
                    .setContentText(if (unread.size == 1) tr(R.string.nowa_wiadomosc) else tr(R.string.nowe_wiadomosci_1, unread.size))
                    .build(),
            )

        // Skrót rozmowy: powiadomienie trafia do sekcji „Rozmowy” i da się je oznaczyć jako priorytetowe.
        ConversationShortcuts.push(context, threadId, addresses)?.let { id ->
            n.setShortcutId(id).setLocusId(LocusIdCompat(id))
        }

        // Najwyżej trzy przyciski z krótkimi podpisami – więcej system ucina. Kolejność: kod, odpowiedź, kopiowanie, przeczytane.
        // Nadawcy alfanumeryczni nie przyjmują wiadomości – odpowiedź z powiadomienia byłaby ślepym zaułkiem.
        val canReply = addresses.any { canReplyTo(it) }
        // Przy ukrytej treści przycisk „Kopiuj 123456” zdradzałby kod.
        // Kod kopiujemy tylko z wiadomości przychodzącej – tak samo jak znaczek w dymku rozmowy.
        val codes = if (s.copyCodeAction && s.notificationPreview && last.incoming) OneTimeCode.findAll(last.body).map { it.code } else emptyList()
        val copyable = if (s.notificationPreview) unread.filter { it.body.isNotBlank() }.map { it.body.trim().take(MAX_COPY) } else emptyList()
        codes.take(2).forEachIndexed { i, code -> n.addAction(copyCodeAction(context, threadId, code, i, keep = codes.size > 1)) }
        val copyText = copyable.isNotEmpty()
        // Dwa przyciski kodów zostawiają jedno miejsce: przy trzech i więcej kodach bierze je „Kopiuj…” z całą listą.
        val reply = canReply && (codes.size < 3 || !copyText)
        if (reply) n.addAction(replyAction(context, threadId))
        val used = minOf(codes.size, 2) + if (reply) 1 else 0
        if (copyText && used < 3) n.addAction(copyTextAction(context, threadId, title, addresses, copyable))
        // Przy komplecie przycisków „Przeczytane” ustępuje miejsca: kopiowanie kodu i odpowiedź też oznaczają rozmowę.
        if (used + (if (copyText) 1 else 0) < 3) {
            n.addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_action_read, tr(R.string.przeczytane), action(context, NotificationActionReceiver.ACTION_READ, threadId))
                    .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
                    .setShowsUserInterface(false)
                    .build(),
            )
        }
        runCatching { NotificationManagerCompat.from(context).notify(threadId.toInt(), n.build()) }
    }

    private fun copyCodeAction(context: Context, threadId: Long, code: String, index: Int, keep: Boolean): NotificationCompat.Action {
        val copy = Intent(context, NotificationActionReceiver::class.java)
            .setAction(NotificationActionReceiver.ACTION_COPY)
            .putExtra(EXTRA_THREAD, threadId)
            // Adres odróżnia przyciski kolejnych kodów – same dodatki nie rozróżniają PendingIntentów.
            .setData(Uri.parse("opensms:code/$threadId/$index"))
            .putExtra(NotificationActionReceiver.EXTRA_CODE, code)
            .putExtra(NotificationActionReceiver.EXTRA_KEEP, keep)
        val pending = PendingIntent.getBroadcast(context, threadId.toInt() + 7, copy, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Action.Builder(R.drawable.ic_action_copy, tr(R.string.kopiuj_1, code), pending)
            .setShowsUserInterface(false)
            .build()
    }

    private fun replyAction(context: Context, threadId: Long): NotificationCompat.Action {
        val reply = RemoteInput.Builder(NotificationActionReceiver.KEY_REPLY).setLabel(tr(R.string.odpowiedz)).build()
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(NotificationActionReceiver.ACTION_REPLY)
            .putExtra(EXTRA_THREAD, threadId)
        val pending = PendingIntent.getBroadcast(context, threadId.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        return NotificationCompat.Action.Builder(R.drawable.ic_action_reply, tr(R.string.odpowiedz_2), pending)
            .addRemoteInput(reply)
            .setAllowGeneratedReplies(true)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .build()
    }

    /** „Kopiuj…”: okno z pełną treścią (powiadomienie potrafi ją uciąć) i fragmentami do skopiowania. */
    private fun copyTextAction(context: Context, threadId: Long, title: String, addresses: List<String>, texts: List<String>): NotificationCompat.Action {
        val sender = addresses.singleOrNull()?.takeIf { canReplyTo(it) }
        val intent = Intent(context, CopyActivity::class.java)
            .putExtra(CopyActivity.EXTRA_TITLE, title)
            .putExtra(CopyActivity.EXTRA_SENDER, sender)
            .putStringArrayListExtra(CopyActivity.EXTRA_TEXTS, ArrayList(texts))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val pending = PendingIntent.getActivity(context, threadId.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Action.Builder(R.drawable.ic_action_copy, tr(R.string.kopiuj_wiecej), pending)
            .setShowsUserInterface(true)
            .build()
    }

    fun cancel(context: Context, threadId: Long) {
        runCatching { NotificationManagerCompat.from(context).cancel(threadId.toInt()) }
    }

    /** Filtr spamu może się mylić, więc każde zatrzymanie jest widoczne (po cichu, bez dźwięku i bez treści). */
    fun showSpamStopped(context: Context, address: String) {
        if (!Settings.get(context).notifications || !canNotify(context)) return
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(EXTRA_BLOCKED_LOG, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val open = PendingIntent.getActivity(context, SPAM_ID, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL_BLOCKED)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF000000.toInt())
            .setContentTitle(tr(R.string.zatrzymano_podejrzana))
            .setContentText(tr(R.string.zatrzymano_podejrzana_od_1, Contacts.displayName(context, address)))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(SPAM_ID, n) }
    }

    fun threadOf(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.query(uri, arrayOf("thread_id"), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
    }.getOrNull()

    fun showFailed(context: Context, uri: Uri, reason: String, force: Boolean = false) {
        showFailed(context, threadOf(context, uri) ?: return, reason, force)
    }

    /** [force] – mimo wyłączonych powiadomień o błędach (wiadomości zaplanowanej nikt nie pilnuje). */
    fun showFailed(context: Context, threadId: Long, reason: String, force: Boolean) {
        if (!(force || Settings.get(context).notifyFailures) || !canNotify(context)) return
        if (threadId == activeThread) return
        val addresses = MessageStore(context).threadAddresses(threadId)
        val title = Contacts.title(context, addresses)
        val n = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF000000.toInt())
            .setLargeIcon(NotificationAvatars.largeIcon(context, addresses))
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setContentTitle(tr(R.string.nie_wyslano_do_1, title))
            .setContentText(tr(R.string.s_1_dotknij_aby_ponowic, reason))
            .setStyle(NotificationCompat.BigTextStyle().bigText(tr(R.string.s_1_dotknij_aby_ponowic, reason)))
            .setContentIntent(openThreadIntent(context, threadId))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(FAILED_BASE + threadId.toInt(), n) }
    }

    fun showMmsDownloadFailed(context: Context, threadId: Long) {
        if (!canNotify(context)) return
        val addresses = MessageStore(context).threadAddresses(threadId)
        val title = Contacts.title(context, addresses)
        val n = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF000000.toInt())
            .setLargeIcon(NotificationAvatars.largeIcon(context, addresses))
            .setContentTitle(tr(R.string.mms_od_1, title))
            .setContentText(tr(R.string.nie_udalo_sie_pobrac_wlacz))
            .setStyle(NotificationCompat.BigTextStyle().bigText(tr(R.string.nie_udalo_sie_pobrac_wlacz)))
            .setContentIntent(openThreadIntent(context, threadId))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(FAILED_BASE + threadId.toInt(), n) }
    }

    fun showScheduledSent(context: Context, threadId: Long, title: String) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF000000.toInt())
            .setLargeIcon(NotificationAvatars.largeIcon(context, MessageStore(context).threadAddresses(threadId)))
            .setContentTitle(tr(R.string.wyslano_zaplanowana_wiadomosc))
            .setContentText(tr(R.string.do_1, title))
            .setContentIntent(openThreadIntent(context, threadId))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(SCHEDULED_BASE + threadId.toInt(), n) }
    }

    /** Pytanie o zaplanowaną wiadomość: „Wyślij” albo „Nie wysyłaj”; bez decyzji nic nie wychodzi. */
    fun showScheduledConfirm(context: Context, m: ScheduledMessage, title: String, failure: String? = null) {
        if (!canNotify(context)) return
        fun act(action: String, code: Int) = PendingIntent.getBroadcast(
            context,
            m.id.toInt() + code,
            Intent(context, ScheduledSendReceiver::class.java).setAction(action).putExtra("id", m.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, m.id.toInt() + 3, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val text = m.text.ifBlank { tr(R.string.zalacznik) }
        val n = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF000000.toInt())
            .setLargeIcon(NotificationAvatars.largeIcon(context, m.addresses))
            .setContentTitle(if (failure == null) tr(R.string.wyslac_zaplanowana_wiadomosc) else tr(R.string.nie_wyslano_ponowic_1, failure))
            .setContentText(tr(R.string.do_tresc_1, title, text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(tr(R.string.do_tresc_nl_1, title, text)))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setAutoCancel(false)
            .apply { open?.let { setContentIntent(it) } }
            .addAction(0, tr(R.string.wyslij), act(Scheduler.ACTION_SEND, 1))
            .addAction(0, tr(R.string.nie_wysylaj), act(Scheduler.ACTION_SKIP, 2))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(confirmId(m.id), n) }
    }

    fun cancelScheduledConfirm(context: Context, id: Long) {
        runCatching { NotificationManagerCompat.from(context).cancel(confirmId(id)) }
    }

    private fun confirmId(id: Long) = CONFIRM_BASE + (id % 1_000_000).toInt()

    private fun action(context: Context, action: String, threadId: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            threadId.toInt(),
            Intent(context, NotificationActionReceiver::class.java).setAction(action).putExtra(EXTRA_THREAD, threadId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Treść jednej wiadomości w powiadomieniu; załączniki opisane słowem, gdy brak tekstu. */
    private fun previewText(preview: Boolean, m: Message): String = when {
        !preview -> tr(R.string.nowa_wiadomosc)
        m.pendingUrl != null -> tr(R.string.mms_do_pobrania)
        m.body.isNotBlank() -> NotificationText.compact(m.body)
        m.media.any { it.isImage } -> tr(R.string.zdjecie)
        m.media.any { it.isVideo } -> "🎬 " + tr(R.string.film)
        m.media.any { it.isAudio } -> "🎵 " + tr(R.string.nagranie)
        else -> tr(R.string.zalacznik)
    }

    /** Najdłuższa treść przekazywana do okna kopiowania (limit rozmiaru intencji). */
    private const val MAX_COPY = 4000
    private const val FAILED_BASE = 1_000_000
    private const val SCHEDULED_BASE = 2_000_000
    private const val CONFIRM_BASE = 3_000_000
    private const val SPAM_ID = 4_000_001
}

/** Akcje z powiadomienia: odpowiedź, przeczytane, kopiowanie kodu. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val threadId = intent.getLongExtra(Notifier.EXTRA_THREAD, -1)
        if (threadId < 0) return
        when (intent.action) {
            ACTION_COPY -> {
                val code = intent.getStringExtra(EXTRA_CODE) ?: return
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(tr(R.string.kod), code))
                if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, tr(R.string.skopiowano_kod_1, code), Toast.LENGTH_SHORT).show()
                // Przy kilku kodach powiadomienie zostaje, żeby dało się skopiować następny.
                if (!intent.getBooleanExtra(EXTRA_KEEP, false)) async {
                    MessageStore(context).markRead(threadId)
                    Notifier.cancel(context, threadId)
                }
            }
            ACTION_READ -> async {
                MessageStore(context).markRead(threadId)
                Notifier.cancel(context, threadId)
            }
            ACTION_DISMISS -> Unit
            ACTION_REPLY -> {
                val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_REPLY)?.toString()?.trim()
                if (text.isNullOrEmpty()) return
                async {
                    val store = MessageStore(context)
                    val addresses = store.threadAddresses(threadId)
                    val sub = store.messages(threadId, 1).lastOrNull()?.subId ?: -1
                    val result = runCatching { MessageSender.send(context, addresses, text, subId = sub) }
                    if (result.isSuccess && Settings.get(context).markReadOnReply) store.markRead(threadId)
                    Notifier.cancel(context, threadId)
                    result.exceptionOrNull()?.let { e ->
                        // Niezapisana odpowiedź zostaje jako szkic; zapisana czeka w rozmowie z „ponów”.
                        val s = Settings.get(context)
                        if (e !is NotSentException && s.drafts[threadId].isNullOrBlank()) s.saveDraft(threadId, text)
                        Notifier.showFailed(context, (e as? NotSentException)?.threadId ?: threadId, e.message ?: tr(R.string.nie_udalo_sie_wyslac), force = true)
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_REPLY = "com.blacksingularities.opensms.REPLY"
        const val ACTION_READ = "com.blacksingularities.opensms.READ"
        const val ACTION_COPY = "com.blacksingularities.opensms.COPY_CODE"
        const val ACTION_DISMISS = "com.blacksingularities.opensms.DISMISS"
        const val KEY_REPLY = "reply"
        const val EXTRA_CODE = "code"
        const val EXTRA_KEEP = "keep"
    }
}
