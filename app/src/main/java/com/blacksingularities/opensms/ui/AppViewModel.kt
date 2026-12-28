package com.blacksingularities.opensms.ui

import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.tr

import android.app.Application
import android.app.role.RoleManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Telephony
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.blacksingularities.opensms.data.Attachment
import com.blacksingularities.opensms.data.Backup
import com.blacksingularities.opensms.data.BackupLockedException
import com.blacksingularities.opensms.data.Box
import com.blacksingularities.opensms.data.Contact
import com.blacksingularities.opensms.data.Contacts
import com.blacksingularities.opensms.data.Conversation
import com.blacksingularities.opensms.data.Message
import com.blacksingularities.opensms.data.MessageStore
import com.blacksingularities.opensms.data.ScheduledMessage
import com.blacksingularities.opensms.data.Settings
import com.blacksingularities.opensms.data.SimCard
import com.blacksingularities.opensms.data.Sims
import com.blacksingularities.opensms.mms.MmsDownloader
import com.blacksingularities.opensms.mms.MmsRetry
import com.blacksingularities.opensms.mms.MmsSender
import com.blacksingularities.opensms.notify.ConversationShortcuts
import com.blacksingularities.opensms.notify.Notifier
import com.blacksingularities.opensms.schedule.Scheduler
import com.blacksingularities.opensms.sms.MessageSender
import com.blacksingularities.opensms.sms.NotSentException
import com.blacksingularities.opensms.sms.receiverScope
import com.blacksingularities.opensms.data.expiredThreads
import com.blacksingularities.opensms.data.revivedThreads
import com.blacksingularities.opensms.update.UpdateManager
import com.blacksingularities.opensms.update.UpdateState
import com.blacksingularities.opensms.update.isNewer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen

    /** Rozmowa; [threadId] = null – nowa, jeszcze bez wiadomości. */
    data class Thread(
        val threadId: Long?,
        val addresses: List<String>,
        val text: String = "",
        val attachments: List<Attachment> = emptyList(),
        val highlight: String? = null,
        /** Wiadomość z wyszukiwania (klucz) i ile wiadomości wczytać, żeby się na liście znalazła. */
        val focus: String? = null,
        val limit: Int = 0,
    ) : Screen

    data class Compose(val text: String = "", val attachments: List<Attachment> = emptyList()) : Screen
    data class SettingsScreen(val page: SettingsPage = SettingsPage.MAIN) : Screen
    data class Media(val uri: Uri, val mime: String, val name: String?) : Screen
}

enum class SettingsPage { MAIN, BLOCKED, BLOCKED_LOG, TEMPLATES, SCHEDULED, STATS }

enum class Filter(private val labelRes: Int) {
    ALL(R.string.wszystkie), UNREAD(R.string.nieprzeczytane), PINNED(R.string.przypiete), ARCHIVED(R.string.archiwum), TRASH(R.string.kosz);

    val label: String get() = tr(labelRes)
}

/** Rozmowa z gotowymi danymi do wyświetlenia. */
data class ConversationItem(
    val conv: Conversation,
    val title: String,
    val photo: Uri?,
    val known: Boolean,
    val pinned: Boolean,
    val archived: Boolean,
    val trashed: Boolean,
    val muted: Boolean,
)

data class Stats(
    val smsIn: Int,
    val smsOut: Int,
    val mmsIn: Int,
    val mmsOut: Int,
    val threads: Int,
    val top: List<Pair<String, Int>>,
    val busiestHour: Int,
    val avgLength: Int,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val store = MessageStore(ctx)
    val settings = Settings.get(ctx)

    var stack by mutableStateOf(listOf<Screen>(Screen.Home))
        private set
    val screen: Screen get() = stack.last()

    var isDefault by mutableStateOf(false)

    /** Blokada aplikacji: zablokowana od startu procesu i po dłuższym pobycie w tle. */
    var locked by mutableStateOf(settings.appLock)
    private var backgroundAt = 0L

    /** Aktywność na pierwszym planie. Proces żyje też w tle i dalej odświeża dane. */
    @Volatile
    private var foreground = false

    /** Użytkownik naprawdę widzi otwartą rozmowę – tylko wtedy wolno oznaczać ją jako przeczytaną. */
    private val canRead: Boolean get() = foreground && !locked

    fun unlocked() {
        locked = false
        syncOpenThread()
    }

    fun onBackground() {
        backgroundAt = System.currentTimeMillis()
    }

    fun onReturn() {
        if (settings.appLock && backgroundAt > 0 && System.currentTimeMillis() - backgroundAt > LOCK_GRACE_MS) locked = true
    }
    var conversations by mutableStateOf<List<ConversationItem>>(emptyList())
        private set
    var loaded by mutableStateOf(false)
        private set
    var filter by mutableStateOf(Filter.ALL)
    var selection by mutableStateOf<Set<Long>>(emptySet())

    var searching by mutableStateOf(false)
    var query by mutableStateOf("")
    var searchResults by mutableStateOf<List<Message>>(emptyList())
        private set

    var messages by mutableStateOf<List<Message>>(emptyList())
        private set
    private var messageLimit = PAGE
    var canLoadMore by mutableStateOf(false)
        private set
    var openThreadId by mutableStateOf<Long?>(null)
        private set

    var contacts by mutableStateOf<List<Contact>>(emptyList())
        private set
    var sims by mutableStateOf<List<SimCard>>(emptyList())
        private set

    private var toastState by mutableStateOf<String?>(null)
    /** Licznik komunikatów – ten sam tekst pokazany drugi raz znów odlicza czas. */
    var toastId by mutableStateOf(0)
        private set
    var toast: String?
        get() = toastState
        set(value) {
            toastState = value
            undo = null
            if (value != null) toastId++
        }
    /** Cofnięcie ostatniej operacji – pokazywane jako „Cofnij” przy komunikacie. */
    var undo by mutableStateOf<(() -> Unit)?>(null)
    private var hiddenMessages: Set<String> = settings.pendingDelete.map { it.substringBefore(':') }.toSet()
    var update by mutableStateOf<UpdateState>(UpdateState.Idle)
    var updateBannerHidden by mutableStateOf(false)
    var stats by mutableStateOf<Stats?>(null)
        private set
    var busy by mutableStateOf<String?>(null)

    private var reloadJob: Job? = null
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = scheduleReload()
    }

    // Nowy albo zmieniony kontakt (też z karty SIM) – nazwy w pamięci podręcznej są już nieaktualne,
    // także zapamiętane „brak kontaktu dla tego numeru”.
    private var contactsJob: Job? = null
    private val contactsObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            contactsJob?.cancel()
            contactsJob = viewModelScope.launch {
                delay(500)
                Contacts.clearCache()
                reload()
                loadContacts()
            }
        }
    }

    init {
        watchContacts()
        runCatching { ctx.contentResolver.registerContentObserver(Uri.parse("content://mms-sms/"), true, observer) }
        runCatching { ctx.contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer) }
        runCatching { ctx.contentResolver.registerContentObserver(Telephony.Mms.CONTENT_URI, true, observer) }
        refreshDefault()
        reload()
        if (settings.autoUpdateCheck) checkUpdate(silent = true)
        viewModelScope.launch(Dispatchers.IO) { MmsDownloader.cleanup(ctx) }
        purgeTrash()
        finishDeletes()
        viewModelScope.launch(Dispatchers.IO) { runCatching { Scheduler.rearmOnStart(ctx) } }
    }

    private var contactsWatched = false

    /** Obserwator kontaktów działa dopiero z uprawnieniem – stąd ponowna próba po jego nadaniu. */
    private fun watchContacts() {
        if (contactsWatched || !Contacts.hasPermission(ctx)) return
        contactsWatched = runCatching {
            ctx.contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, contactsObserver)
        }.isSuccess
    }

    override fun onCleared() {
        ctx.contentResolver.unregisterContentObserver(observer)
        runCatching { ctx.contentResolver.unregisterContentObserver(contactsObserver) }
    }

    fun refreshDefault() {
        val byPackage = Telephony.Sms.getDefaultSmsPackage(ctx) == ctx.packageName
        val byRole = runCatching {
            ctx.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_SMS) == true
        }.getOrDefault(false)
        isDefault = byPackage || byRole
    }

    // --- Nawigacja ---

    fun push(s: Screen) {
        stack = stack + s
        onScreenChanged()
    }

    fun replace(s: Screen) {
        stack = stack.dropLast(1) + s
        onScreenChanged()
    }

    fun back(): Boolean {
        if (selection.isNotEmpty()) {
            selection = emptySet(); return true
        }
        if (stack.size == 1 && searching) {
            closeSearch(); return true
        }
        if (stack.size == 1 && filter != Filter.ALL) {
            filter = Filter.ALL; return true
        }
        if (stack.size <= 1) return false
        stack = stack.dropLast(1)
        onScreenChanged()
        return true
    }

    fun home() {
        stack = listOf(Screen.Home)
        onScreenChanged()
    }

    fun openThread(threadId: Long, highlight: String? = null, focus: Message? = null) {
        viewModelScope.launch {
            val (addresses, limit) = withContext(Dispatchers.IO) {
                store.threadAddresses(threadId) to (focus?.let { store.countSince(threadId, it.date) + FOCUS_CONTEXT } ?: 0)
            }
            val draft = settings.drafts[threadId].orEmpty()
            val target = Screen.Thread(threadId, addresses, text = draft, highlight = highlight, focus = focus?.key, limit = limit)
            if (screen is Screen.Thread || screen is Screen.Compose) replace(target) else push(target)
        }
    }

    /** Otwiera rozmowę z numerami (istniejącą albo nową). */
    fun openAddresses(addresses: List<String>, text: String = "", attachments: List<Attachment> = emptyList(), replaceTop: Boolean = false) {
        viewModelScope.launch {
            val threadId = withContext(Dispatchers.IO) { existingThread(addresses) }
            val draft = threadId?.let { settings.drafts[it] }.orEmpty()
            val target = Screen.Thread(threadId, addresses, text = text.ifEmpty { draft }, attachments = attachments)
            if (replaceTop) replace(target) else push(target)
        }
    }

    private fun existingThread(addresses: List<String>): Long? {
        return conversations.firstOrNull { c ->
            val own = c.conv.addresses
            own.size == addresses.size && addresses.all { a -> own.any { com.blacksingularities.opensms.data.sameAddress(a, it) } }
        }?.conv?.threadId
    }

    private fun onScreenChanged() {
        val s = screen
        if (s is Screen.Thread && s.threadId != null) {
            if (openThreadId != s.threadId) {
                openThreadId = s.threadId
                messageLimit = maxOf(PAGE, s.limit)
                messages = emptyList()
                loadMessages(markRead = true)
            }
            Notifier.activeThread = if (canRead) s.threadId else -1
        } else if (s !is Screen.Media) {
            openThreadId = null
            messages = emptyList()
            Notifier.activeThread = -1
        }
        if (s is Screen.Compose && contacts.isEmpty()) loadContacts()
        if (s is Screen.Thread || s is Screen.Compose) loadSims()
    }

    /** Aktywność wróciła na pierwszy plan / zeszła z niego. */
    fun onForeground(visible: Boolean) {
        foreground = visible
        if (visible) {
            refreshDefault()
            reload()
        }
        syncOpenThread()
    }

    /** Widoczna rozmowa nie pokazuje powiadomień i jest przeczytana; schowana albo zablokowana – odwrotnie. */
    private fun syncOpenThread() {
        val id = openThreadId?.takeIf { canRead }
        Notifier.activeThread = id ?: -1
        if (id != null) viewModelScope.launch(Dispatchers.IO) {
            store.markRead(id)
            Notifier.cancel(ctx, id)
        }
    }

    // --- Dane ---

    private fun scheduleReload() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            delay(250)
            reload()
        }
    }

    fun reload() {
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                val trash = settings.trashedAt()
                // Nowa wiadomość w rozmowie z kosza wyciąga ją z powrotem.
                val revived = store.conversations().also { list ->
                    list.filter { c -> trash[c.threadId]?.let { c.date > it } == true }.map { it.threadId }
                        .takeIf { it.isNotEmpty() }?.let { settings.toggleTrashed(it, false) }
                }
                val trashed = settings.trashedAt().keys
                revived.map { c ->
                    val single = c.addresses.size == 1
                    val info = if (single) Contacts.lookup(ctx, c.addresses[0]) else null
                    ConversationItem(
                        conv = c,
                        title = Contacts.title(ctx, c.addresses),
                        photo = info?.photo,
                        known = info != null,
                        pinned = settings.isPinned(c.threadId),
                        archived = settings.isArchived(c.threadId),
                        trashed = c.threadId in trashed,
                        muted = settings.isMuted(c.threadId),
                    )
                }
            }
            conversations = items
            loaded = true
            if (openThreadId != null) loadMessages(markRead = true)
            if (searching && query.isNotBlank()) runSearch()
        }
    }

    /** Lista po filtrze: przypięte na górze, archiwalne w „Archiwum” (i we „Wszystkich”, dopóki mają nieprzeczytane). */
    fun visibleConversations(): List<ConversationItem> {
        val live = conversations.filter { !it.trashed }
        val list = when (filter) {
            Filter.ALL -> live.filter { !it.archived || it.conv.unread > 0 }
            Filter.UNREAD -> live.filter { it.conv.unread > 0 }
            Filter.PINNED -> live.filter { it.pinned }
            Filter.ARCHIVED -> live.filter { it.archived }
            Filter.TRASH -> conversations.filter { it.trashed }
        }
        return list.sortedWith(compareByDescending<ConversationItem> { it.pinned && filter != Filter.ARCHIVED && filter != Filter.TRASH }.thenByDescending { it.conv.date })
    }

    val unreadCount: Int get() = conversations.filter { !it.trashed }.sumOf { it.conv.unread }

    private fun loadMessages(markRead: Boolean) {
        val id = openThreadId ?: return
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                val l = store.messages(id, messageLimit)
                if (markRead && canRead && l.any { it.incoming && !it.read }) {
                    store.markRead(id)
                    Notifier.cancel(ctx, id)
                }
                l
            }
            if (openThreadId == id) {
                messages = list.filter { it.key !in hiddenMessages }
                canLoadMore = list.size >= messageLimit
            }
        }
    }

    fun loadMore() {
        if (!canLoadMore) return
        messageLimit += PAGE
        loadMessages(markRead = false)
    }

    fun loadContacts() {
        viewModelScope.launch {
            contacts = withContext(Dispatchers.IO) { Contacts.all(ctx) }
        }
    }

    fun loadSims() {
        viewModelScope.launch { sims = withContext(Dispatchers.IO) { Sims.active(ctx) } }
    }

    fun onPermissionsChanged() {
        watchContacts()
        Contacts.clearCache()
        reload()
        loadSims()
        if (contacts.isEmpty()) loadContacts()
    }

    // --- Wyszukiwanie ---

    fun openSearch() {
        searching = true
        query = ""
        searchResults = emptyList()
    }

    fun closeSearch() {
        searching = false
        query = ""
        searchResults = emptyList()
    }

    private var searchJob: Job? = null

    fun updateQuery(q: String) {
        query = q
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(200)
            runSearch()
        }
    }

    private suspend fun runSearch() {
        val q = query.trim()
        searchResults = if (q.length < 2) emptyList() else withContext(Dispatchers.IO) { store.search(q) }
    }

    fun titleFor(threadId: Long): String = conversations.firstOrNull { it.conv.threadId == threadId }?.title ?: ""

    // --- Akcje na rozmowach ---

    fun toggleSelect(id: Long) {
        selection = if (id in selection) selection - id else selection + id
    }

    fun pinSelected() {
        val ids = selection
        val allPinned = ids.all { settings.isPinned(it) }
        settings.togglePinned(ids, !allPinned)
        selection = emptySet()
        notify(if (allPinned) tr(R.string.odpieto) else tr(R.string.przypieto)) { settings.togglePinned(ids, allPinned); reload() }
        reload()
    }

    fun archive(ids: Set<Long>, on: Boolean) {
        val before = ids.filter { settings.isArchived(it) }
        settings.toggleArchived(ids, on)
        selection = emptySet()
        notify(if (on) tr(R.string.przeniesiono_do_archiwum) else tr(R.string.przywrocono_z_archiwum)) {
            settings.toggleArchived(ids, false); settings.toggleArchived(before, true); reload()
        }
        reload()
    }

    fun markRead(ids: Set<Long>, read: Boolean, undoable: Boolean = true) {
        selection = emptySet()
        if (undoable) notify(if (read) tr(R.string.oznaczono_jako_przeczytane) else tr(R.string.oznaczono_jako_nieprzeczytane)) { markRead(ids, !read, undoable = false) }
        viewModelScope.launch(Dispatchers.IO) {
            if (read) {
                ids.forEach { store.markRead(it); Notifier.cancel(ctx, it) }
            } else if (ids.map { store.markUnread(it) }.none { it }) {
                withContext(Dispatchers.Main) { toast = tr(R.string.brak_odebranych) }
            }
        }
    }

    fun markAllRead() {
        viewModelScope.launch(Dispatchers.IO) {
            store.markAllRead()
            conversations.forEach { Notifier.cancel(ctx, it.conv.threadId) }
        }
        toast = tr(R.string.wszystko_oznaczone_jako_przeczytane)
    }

    /** Komunikat z opcjonalnym „Cofnij”. */
    fun notify(message: String, onUndo: (() -> Unit)? = null) {
        toast = message
        undo = onUndo
    }

    /** Usuwanie rozmów: najpierw do kosza (z cofnięciem), z kosza – trwale. */
    fun trashThreads(ids: Set<Long>) {
        val inTrash = ids.filter { id -> conversations.any { it.conv.threadId == id && it.trashed } }.toSet()
        if (inTrash.isNotEmpty()) deleteThreads(inTrash)
        val move = ids - inTrash
        if (move.isEmpty()) return
        settings.toggleTrashed(move, true)
        selection = emptySet()
        move.forEach { Notifier.cancel(ctx, it) }
        notify(if (move.size == 1) tr(R.string.przeniesiono_do_kosza) else tr(R.string.przeniesiono_do_kosza_1, move.size)) { restoreThreads(move) }
        if (openThreadId?.let { it in move } == true) home()
        reload()
    }

    fun restoreThreads(ids: Set<Long>) {
        settings.toggleTrashed(ids, false)
        selection = emptySet()
        notify(if (ids.size == 1) tr(R.string.przywrocono_rozmowe) else tr(R.string.przywrocono_rozmowy_1, ids.size)) { settings.toggleTrashed(ids, true); reload() }
        reload()
    }

    fun emptyTrash() {
        val ids = conversations.filter { it.trashed }.map { it.conv.threadId }.toSet()
        if (ids.isNotEmpty()) deleteThreads(ids)
    }

    /** Rozmowy dłużej niż 30 dni w koszu znikają na dobre. */
    private fun purgeTrash() {
        viewModelScope.launch(Dispatchers.IO) {
            val trash = settings.trashedAt()
            if (trash.isEmpty()) return@launch
            val lastMessage = store.conversations().associate { it.threadId to it.date }
            // Do rozmowy coś przyszło po wyrzuceniu – wraca na listę zamiast zniknąć z nową wiadomością.
            settings.toggleTrashed(revivedThreads(trash, lastMessage), false)
            val old = expiredThreads(trash, lastMessage, System.currentTimeMillis(), TRASH_DAYS * 86_400_000L)
            if (old.isEmpty()) return@launch
            old.forEach { store.deleteThread(it) }
            settings.forgetThreads(old)
            ConversationShortcuts.remove(ctx, old)
        }
    }

    fun deleteThreads(ids: Set<Long>) {
        selection = emptySet()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                ids.forEach { store.deleteThread(it); Notifier.cancel(ctx, it) }
                settings.forgetThreads(ids)
                ConversationShortcuts.remove(ctx, ids)
            }
            notify(if (ids.size == 1) tr(R.string.usunieto_rozmowe) else tr(R.string.usunieto_rozmowy_1, ids.size))
            if (openThreadId?.let { it in ids } == true) home()
            reload()
        }
    }

    fun toggleMute(threadId: Long) {
        val on = !settings.isMuted(threadId)
        settings.toggleMuted(threadId, on)
        notify(if (on) tr(R.string.powiadomienia_wyciszone) else tr(R.string.powiadomienia_wlaczone)) { settings.toggleMuted(threadId, !on); reload() }
        reload()
    }

    fun blockAddresses(addresses: List<String>, threadIds: Set<Long> = emptySet(), alsoDelete: Boolean = false) {
        val added = addresses.toSet() - settings.blockedNumbers
        val wasArchived = threadIds.filter { settings.isArchived(it) }
        settings.blockedNumbers = settings.blockedNumbers + addresses
        selection = emptySet()
        when {
            threadIds.isEmpty() -> Unit
            alsoDelete -> trashThreads(threadIds)
            else -> {
                settings.toggleArchived(threadIds, true)
                reload()
            }
        }
        notify(if (addresses.size == 1) tr(R.string.zablokowano_1, addresses[0]) else tr(R.string.zablokowano_numery_1, addresses.size)) {
            settings.blockedNumbers = settings.blockedNumbers - added
            if (alsoDelete) settings.toggleTrashed(threadIds, false)
            else { settings.toggleArchived(threadIds, false); settings.toggleArchived(wasArchived, true) }
            reload()
        }
    }

    fun unblock(address: String) {
        settings.blockedNumbers = settings.blockedNumbers - address
    }

    // --- Wiadomości ---

    fun send(target: Screen.Thread, text: String, attachments: List<Attachment>, subId: Int, onFailure: () -> Unit = {}) {
        if (target.addresses.isEmpty() || (text.isBlank() && attachments.isEmpty())) return
        busy = if (attachments.isNotEmpty()) tr(R.string.przygotowywanie_mms) else null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { MessageSender.send(ctx, target.addresses, text, attachments, subId) }
            }
            busy = null
            result.onSuccess { r ->
                if (r.separate) {
                    toast = tr(R.string.wyslano_osobno_1, target.addresses.size)
                } else {
                    launch(Dispatchers.IO) { ConversationShortcuts.push(ctx, r.threadId, target.addresses) }
                }
                // Szkic wpisany już w trakcie wysyłki zostaje.
                target.threadId?.let { if (settings.drafts[it]?.trim() == text.trim()) settings.saveDraft(it, "") }
                showSent(target, r.threadId, r.separate)
            }.onFailure {
                toast = it.message ?: tr(R.string.nie_udalo_sie_wyslac)
                if (it is NotSentException) {
                    // Wiadomość czeka w rozmowie jako nieudana („ponów”) – powrót treści do pola dawałby duplikaty.
                    showSent(target, it.threadId, it.separate)
                } else {
                    val id = target.threadId
                    if (indexOfThread(target) >= 0) onFailure()
                    else if (id != null && settings.drafts[id].isNullOrBlank()) settings.saveDraft(id, text)
                }
            }
        }
    }

    private fun indexOfThread(t: Screen.Thread) =
        stack.indexOfLast { it is Screen.Thread && it.threadId == t.threadId && it.addresses == t.addresses }

    /** Po wysłaniu odświeża ekran, z którego wyszła wiadomość – o ile użytkownik go w tym czasie nie opuścił. */
    private fun showSent(target: Screen.Thread, threadId: Long, separate: Boolean) {
        val i = indexOfThread(target)
        if (i < 0) return
        // Osobne SMS-y trafiły do rozmów poszczególnych osób, więc nowa „grupa” byłaby pusta.
        if (separate && target.threadId == null) return home()
        val next = if (separate || target.threadId == threadId) {
            (stack[i] as Screen.Thread).copy(text = "", attachments = emptyList(), highlight = null, focus = null)
        } else {
            Screen.Thread(threadId, target.addresses)
        }
        stack = stack.toMutableList().also { it[i] = next }
        onScreenChanged()
        loadMessages(markRead = false)
    }

    /** Krótka wiadomość wysyłana bez dotykania pola wpisywania (np. reakcja). */
    fun sendQuick(addresses: List<String>, text: String, subId: Int) {
        if (addresses.isEmpty() || text.isBlank()) return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { MessageSender.send(ctx, addresses, text, emptyList(), subId, verbatim = true) } }
            result.onSuccess { loadMessages(markRead = false) }
                .onFailure { toast = it.message ?: tr(R.string.nie_udalo_sie_wyslac) }
        }
    }

    fun schedule(
        target: Screen.Thread,
        text: String,
        attachments: List<Attachment>,
        time: Long,
        subId: Int,
        confirm: Boolean = false,
        onFailure: () -> Unit = {},
    ) {
        if (target.addresses.isEmpty() || (text.isBlank() && attachments.isEmpty())) return
        val id = System.currentTimeMillis()
        busy = if (attachments.isNotEmpty()) tr(R.string.przygotowywanie_mms) else null
        viewModelScope.launch {
            val ready = withContext(Dispatchers.IO) { runCatching { MmsSender.prepare(ctx, id, text, attachments, settings.mmsLimit.bytes) } }
            busy = null
            ready.onSuccess { files ->
                Scheduler.add(ctx, ScheduledMessage(id, target.addresses, text.trim(), time, subId, confirm, files))
                target.threadId?.let { if (settings.drafts[it]?.trim() == text.trim()) settings.saveDraft(it, "") }
                val i = indexOfThread(target)
                if (i >= 0) stack = stack.toMutableList().also { it[i] = (it[i] as Screen.Thread).copy(text = "", attachments = emptyList()) }
                scheduled(time, confirm)
            }.onFailure {
                toast = it.message ?: tr(R.string.nie_mozna_odczytac_zalacznika)
                val thread = target.threadId
                if (indexOfThread(target) >= 0) onFailure()
                else if (thread != null && settings.drafts[thread].isNullOrBlank()) settings.saveDraft(thread, text)
            }
        }
    }

    private fun scheduled(time: Long, confirm: Boolean) {
        toast = (if (confirm) tr(R.string.zapytam_o_wyslanie) else tr(R.string.zaplanowano_na)) + formatFull(time).substringBeforeLast(':')
    }

    /** „Wyślij teraz” na liście zaplanowanych – wpis znika dopiero po przekazaniu do wysłania. */
    fun sendScheduledNow(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { Scheduler.sendNow(ctx, id) }
    }

    fun saveDraft(threadId: Long?, text: String) {
        if (threadId != null) settings.saveDraft(threadId, text)
    }

    fun retry(m: Message) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                if (m.isMms) MmsSender.retry(ctx, m.id) else MessageSender.retrySms(ctx, m.uri, m.address, m.body, m.subId)
            }.onFailure { withContext(Dispatchers.Main) { toast = it.message ?: tr(R.string.nie_udalo_sie_wyslac) } }
        }
    }

    fun downloadMms(m: Message) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { MmsDownloader.retry(ctx, m.id) }
                .onFailure { withContext(Dispatchers.Main) { toast = tr(R.string.nie_mozna_pobrac_mms_1, it.message) } }
        }
    }

    /** Wiadomość znika od razu, a z telefonu jest usuwana dopiero po czasie na „Cofnij”. */
    fun deleteMessages(list: List<Message>) {
        val keys = list.map { it.key }.toSet()
        val entries = list.map { "${it.key}:${it.date}" }.toSet()
        hiddenMessages = hiddenMessages + keys
        messages = messages.filter { it.key !in keys }
        settings.pendingDelete = settings.pendingDelete + entries
        fun done() {
            settings.pendingDelete = settings.pendingDelete - entries
            hiddenMessages = hiddenMessages - keys
            loadMessages(markRead = false)
        }
        // Zakres procesu, nie ekranu: wyjście z aplikacji nie przerywa usuwania. Po ubiciu procesu kończy finishDeletes().
        val job = receiverScope.launch {
            delay(UNDO_MS)
            withContext(kotlinx.coroutines.NonCancellable) {
                list.forEach { store.deleteMessage(it) }
                withContext(Dispatchers.Main) { done() }
            }
        }
        notify(if (list.size == 1) tr(R.string.usunieto_wiadomosc) else tr(R.string.usunieto_wiadomosci_1, list.size)) {
            job.cancel()
            done()
        }
    }

    /** Usunięcia, których czas „Cofnij” przerwało zamknięcie aplikacji. */
    private fun finishDeletes() {
        val entries = settings.pendingDelete
        if (entries.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                entries.forEach { e ->
                    val key = e.substringBefore(':')
                    val id = key.drop(1).toLongOrNull() ?: return@forEach
                    // Data chroni przed usunięciem innej wiadomości, która dostała ten sam numer.
                    store.message(key.startsWith("m"), id)?.takeIf { it.date.toString() == e.substringAfter(':') }?.let(store::deleteMessage)
                }
            }
            settings.pendingDelete = settings.pendingDelete - entries
            hiddenMessages = hiddenMessages - entries.map { it.substringBefore(':') }.toSet()
        }
    }

    /** Czas kolejnej samodzielnej próby wysłania albo pobrania MMS; null, gdy żadna nie jest zaplanowana. */
    fun retryAt(m: Message): Long? =
        if (!m.isMms) null else MmsRetry.pending(ctx, if (m.pendingUrl != null) MmsRetry.DOWNLOAD else MmsRetry.SEND, m.id)?.at?.takeIf { it > 0 }

    fun isFailedOrStuck(m: Message): Boolean =
        m.box == Box.FAILED || (m.box == Box.OUTBOX && System.currentTimeMillis() - m.date > 10 * 60_000L && retryAt(m) == null)

    // --- Kopia zapasowa ---

    /** Postęp zapisu lub odczytu kopii; null, gdy nic się nie dzieje. */
    var backupProgress by mutableStateOf<Float?>(null)
        private set

    fun exportBackup(target: Uri, password: CharArray?, withMms: Boolean) {
        if (backupProgress != null) return
        backupProgress = 0f
        // Zakres procesu: wyjście z ustawień nie przerywa zapisu w połowie.
        receiverScope.launch {
            val r = runCatching { Backup.export(ctx, target, password, withMms) { backupProgress = it } }
            password?.fill(' ')
            withContext(Dispatchers.Main) {
                backupProgress = null
                toast = r.fold({ tr(R.string.zapisano_kopie_sms_mms, it.sms, it.mms) }, { it.message ?: tr(R.string.blad_zapisu) })
            }
        }
    }

    fun importBackup(source: Uri, password: CharArray?, withSettings: Boolean) {
        if (backupProgress != null) return
        if (!isDefault) {
            toast = tr(R.string.ustaw_jako_domyslna_aplikacje_sms)
            return
        }
        backupProgress = 0f
        receiverScope.launch {
            val r = runCatching { Backup.import(ctx, source, password, withSettings) { backupProgress = it } }
            password?.fill(' ')
            withContext(Dispatchers.Main) {
                backupProgress = null
                toast = r.fold(
                    { tr(R.string.przywrocono_1_z_2_pozostale, it.added, it.total) },
                    { if (it is BackupLockedException) tr(R.string.kopia_zle_haslo) else it.message ?: tr(R.string.blad_odczytu) },
                )
                reload()
            }
        }
    }

    // --- Statystyki ---

    fun loadStats() {
        viewModelScope.launch {
            stats = withContext(Dispatchers.IO) {
                val sms = store.allSms()
                val (mmsIn, mmsOut) = store.allMmsCount()
                val hours = IntArray(24)
                val cal = java.util.Calendar.getInstance()
                sms.forEach { cal.timeInMillis = it.date; hours[cal.get(java.util.Calendar.HOUR_OF_DAY)]++ }
                val top = sms.groupingBy { com.blacksingularities.opensms.data.normalizeNumber(it.address) }.eachCount()
                    .entries.sortedByDescending { it.value }.take(5)
                    .map { (num, n) -> Contacts.displayName(ctx, sms.first { m -> com.blacksingularities.opensms.data.normalizeNumber(m.address) == num }.address) to n }
                Stats(
                    smsIn = sms.count { it.incoming },
                    smsOut = sms.count { it.box == Box.SENT },
                    mmsIn = mmsIn,
                    mmsOut = mmsOut,
                    threads = conversations.size,
                    top = top,
                    busiestHour = hours.indices.maxByOrNull { hours[it] } ?: 0,
                    avgLength = if (sms.isEmpty()) 0 else sms.sumOf { it.body.length } / sms.size,
                )
            }
        }
    }

    // --- Aktualizacje ---

    fun checkUpdate(silent: Boolean) {
        if (update is UpdateState.Checking || update is UpdateState.Downloading || update is UpdateState.Installing) return
        update = UpdateState.Checking
        viewModelScope.launch {
            update = try {
                val info = UpdateManager.check()
                settings.lastUpdateCheck = System.currentTimeMillis()
                if (isNewer(info.version, UpdateManager.currentVersion)) {
                    updateBannerHidden = false
                    UpdateState.Available(info)
                } else {
                    if (!silent) toast = tr(R.string.masz_najnowsza_wersje)
                    UpdateState.UpToDate
                }
            } catch (e: Exception) {
                if (!silent) toast = e.message ?: tr(R.string.nie_mozna_sprawdzic_aktualizacji)
                if (silent) UpdateState.Idle else UpdateState.Failed(e.message ?: tr(R.string.blad))
            }
        }
    }

    fun updateNow() {
        when (val u = update) {
            is UpdateState.Available -> {
                if (!UpdateManager.canInstall(ctx)) {
                    toast = tr(R.string.zezwol_na_instalowanie_aplikacji_z)
                    UpdateManager.openInstallPermissionSettings(ctx)
                    return
                }
                viewModelScope.launch {
                    try {
                        update = UpdateState.Downloading(u.info, 0f)
                        val file = UpdateManager.download(ctx, u.info) { p -> update = UpdateState.Downloading(u.info, p) }
                        update = UpdateState.Installing(u.info)
                        UpdateManager.install(ctx, file)
                        update = UpdateState.Ready(u.info, file)
                    } catch (e: Exception) {
                        update = UpdateState.Available(u.info)
                        toast = e.message ?: tr(R.string.nie_udalo_sie_pobrac_aktualizacji)
                    }
                }
            }
            is UpdateState.Ready -> viewModelScope.launch {
                runCatching { UpdateManager.install(ctx, u.file) }.onFailure { toast = it.message }
            }
            else -> Unit
        }
    }

    val updatePending: Boolean
        get() = update is UpdateState.Available || update is UpdateState.Downloading || update is UpdateState.Ready || update is UpdateState.Installing

    companion object {
        const val PAGE = 150
        /** Ile starszych wiadomości wczytać ponad tę z wyszukiwania. */
        const val FOCUS_CONTEXT = 30
        const val UNDO_MS = 5_000L
        /** Krótkie wyjście z aplikacji (np. po zdjęcie) nie wymaga ponownego odblokowania. */
        const val LOCK_GRACE_MS = 30_000L
        const val TRASH_DAYS = 30
    }
}
