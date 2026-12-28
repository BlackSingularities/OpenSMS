package com.blacksingularities.opensms.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.blacksingularities.opensms.data.Contacts
import com.blacksingularities.opensms.data.ScheduledMessage
import com.blacksingularities.opensms.data.Settings
import com.blacksingularities.opensms.mms.MmsDownloader
import com.blacksingularities.opensms.mms.MmsRetry
import com.blacksingularities.opensms.mms.MmsSender
import com.blacksingularities.opensms.notify.Notifier
import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.tr
import com.blacksingularities.opensms.sms.MessageSender
import com.blacksingularities.opensms.sms.NotSentException
import com.blacksingularities.opensms.sms.async

/** Wiadomości zaplanowane: dokładny alarm (gdy system pozwala) i wysyłka o czasie. */
object Scheduler {
    private const val EXTRA_ID = "id"
    private const val LATE_MS = 15 * 60_000L
    const val ACTION_SEND = "com.blacksingularities.opensms.SCHEDULED_SEND"
    const val ACTION_SKIP = "com.blacksingularities.opensms.SCHEDULED_SKIP"

    fun add(context: Context, message: ScheduledMessage) {
        val s = Settings.get(context)
        s.saveScheduled(s.scheduled.filter { it.id != message.id } + message)
        arm(context, message)
    }

    /** [keepFiles] – edycja: załączniki wracają do pola pisania, więc pliki jeszcze się przydadzą. */
    fun cancel(context: Context, id: Long, keepFiles: Boolean = false) {
        val s = Settings.get(context)
        s.saveScheduled(s.scheduled.filter { it.id != id })
        if (!keepFiles) MmsSender.dropPrepared(context, id)
        context.getSystemService(AlarmManager::class.java)?.cancel(pending(context, id))
        Notifier.cancelScheduledConfirm(context, id)
    }

    /** Po restarcie telefonu i zmianie uprawnień alarmy trzeba ustawić od nowa. */
    fun rearmAll(context: Context) {
        Settings.get(context).reloadScheduled().forEach { arm(context, it) }
    }

    /**
     * Start aplikacji: „Wymuś zatrzymanie” kasuje alarmy bez śladu. Przyszłe ustawiamy od nowa,
     * a o wyraźnie spóźnione pytamy – wysyłka po czasie bez uprzedzenia mogłaby zaskoczyć.
     */
    @Synchronized
    fun rearmOnStart(context: Context) {
        val s = Settings.get(context)
        val now = System.currentTimeMillis()
        MmsRetry.rearmAll(context)
        s.reloadScheduled().forEach { m ->
            when {
                m.time > now -> arm(context, m)
                !m.confirm && now - m.time > LATE_MS -> askAgain(context, m, null)
                // Spóźniona tylko trochę: alarm odpala od razu (podwójnej wysyłki pilnuje sendNow).
                !m.confirm -> arm(context, m)
            }
        }
    }

    /** Zostawia wiadomość na liście jako „czeka na decyzję” i pokazuje pytanie w powiadomieniu. */
    private fun askAgain(context: Context, m: ScheduledMessage, failure: String?) {
        val s = Settings.get(context)
        val waiting = m.copy(confirm = true)
        s.saveScheduled(s.scheduled.map { if (it.id == m.id) waiting else it })
        Notifier.showScheduledConfirm(context, waiting, Contacts.title(context, m.addresses), failure)
    }

    fun canExact(context: Context): Boolean {
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    }

    private fun arm(context: Context, m: ScheduledMessage) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(context, m.id)
        val at = m.time.coerceAtLeast(System.currentTimeMillis() + 1000)
        if (canExact(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun pending(context: Context, id: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            id.toInt(),
            Intent(context, ScheduledSendReceiver::class.java).putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Alarm o czasie: albo wysyła od razu, albo (z potwierdzeniem) pyta w powiadomieniu. */
    internal fun fire(context: Context, id: Long) {
        val m = Settings.get(context).reloadScheduled().firstOrNull { it.id == id } ?: return
        if (m.confirm) {
            Notifier.showScheduledConfirm(context, m, Contacts.title(context, m.addresses))
            return
        }
        sendNow(context, id)
    }

    /**
     * Wysyłka teraz – z alarmu, z listy albo po „Wyślij” w powiadomieniu. Wpis znika z listy dopiero,
     * gdy wiadomość jest zapisana w rozmowie; „Wysłano” pojawia się po potwierdzeniu z sieci.
     */
    @Synchronized
    internal fun sendNow(context: Context, id: Long) {
        Notifier.cancelScheduledConfirm(context, id)
        val s = Settings.get(context)
        val m = s.reloadScheduled().firstOrNull { it.id == id } ?: return
        try {
            MessageSender.send(context, m.addresses, m.text, m.attachments, subId = m.subId, scheduled = true)
            s.saveScheduled(s.scheduled.filter { it.id != id })
            MmsSender.dropPrepared(context, id)
        } catch (e: NotSentException) {
            // Wiadomość czeka w rozmowie jako nieudana – tam jest „Wyślij ponownie”.
            s.saveScheduled(s.scheduled.filter { it.id != id })
            MmsSender.dropPrepared(context, id)
            Notifier.showFailed(context, e.threadId, e.message ?: tr(R.string.nie_udalo_sie_wyslac), force = true)
        } catch (e: Exception) {
            askAgain(context, m, e.message ?: tr(R.string.nie_udalo_sie_wyslac))
        }
    }
}

class ScheduledSendReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("id", -1)
        if (id < 0) return
        when (intent.action) {
            Scheduler.ACTION_SEND -> async { Scheduler.sendNow(context, id) }
            Scheduler.ACTION_SKIP -> async {
                Notifier.cancelScheduledConfirm(context, id)
                Scheduler.cancel(context, id)
            }
            else -> async { Scheduler.fire(context, id) }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        async {
            Scheduler.rearmAll(context)
            MmsRetry.rearmAll(context)
            MmsDownloader.cleanup(context)
        }
    }
}
