package com.blacksingularities.opensms.data

import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.tr

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Motyw aplikacji. */
enum class AppTheme(private val labelRes: Int) {
    DARK(R.string.motyw_ciemny),
    LIGHT(R.string.motyw_jasny),
    SYSTEM(R.string.motyw_systemowy);

    val label: String get() = tr(labelRes)
}

/** Rozmiar tekstu wiadomości. */
enum class TextSize(private val labelRes: Int, val scale: Float) {
    SMALL(R.string.maly, 0.88f),
    NORMAL(R.string.zwykly, 1f),
    LARGE(R.string.duzy, 1.15f),
    HUGE(R.string.bardzo_duzy, 1.32f);

    val label: String get() = tr(labelRes)
}

/** Maksymalna szerokość dymka jako ułamek szerokości ekranu. */
enum class BubbleWidth(private val labelRes: Int, val fraction: Float) {
    NARROW(R.string.waskie, 0.7f),
    NORMAL(R.string.zwykle, 0.8f),
    WIDE(R.string.szerokie, 0.92f);

    val label: String get() = tr(labelRes)
}

/** Kolor własnych (wysłanych) dymków. */
enum class BubbleTint(private val labelRes: Int) {
    WHITE(R.string.bialy),
    SILVER(R.string.srebrny),
    GRAPHITE(R.string.grafit),
    OUTLINE(R.string.kontur);

    /** „Biały” to kolor akcentu, więc w jasnym motywie dymek jest czarny. */
    val label: String get() = tr(if (this == WHITE && com.blacksingularities.opensms.ui.theme.Palette.light) R.string.czarny else labelRes)
}

/**
 * Gotowy wygląd dymków. [tail] – ogonek przy ostatnim dymku serii, [radius] – zaokrąglenie
 * ustawiane przy wyborze skina (potem można je zmienić suwakiem). Kolory są w MessageStyle.
 */
enum class BubbleSkin(private val labelRes: Int, val tail: Boolean, val radius: Float) {
    CLASSIC(R.string.skin_klasyczny, false, 22f),
    IOS(R.string.skin_ios, true, 18f),
    IOS_SMS(R.string.skin_ios_sms, true, 18f),
    MATERIAL(R.string.skin_material, false, 20f),
    OCEAN(R.string.skin_ocean, true, 20f),
    SUNSET(R.string.skin_zachod, false, 22f),
    AURORA(R.string.skin_zorza, true, 20f),
    NEON(R.string.skin_neon, false, 14f),
    GLASS(R.string.skin_szklo, false, 24f),
    PAPER(R.string.skin_papier, true, 14f),
    TERMINAL(R.string.skin_terminal, false, 3f),
    COMIC(R.string.skin_komiks, true, 10f),
    MINIMAL(R.string.skin_bez_tla, false, 0f),
    CUSTOM(R.string.skin_wlasny, true, 18f);

    val label: String get() = tr(labelRes)
}

/** Odstępy między wiadomościami (dp): między seriami i wewnątrz serii. */
enum class BubbleSpacing(private val labelRes: Int, val gap: Float, val joined: Float) {
    COMPACT(R.string.ciasno, 1f, 0f),
    NORMAL(R.string.zwykle_2, 7f, 2f),
    AIRY(R.string.luzno, 16f, 5f),
    HUGE(R.string.bardzo_luzno, 28f, 9f);

    val label: String get() = tr(labelRes)
}

/** Kiedy pokazywać godzinę pod wiadomością. */
enum class TimeMode(private val labelRes: Int) {
    GROUP(R.string.pod_seria),
    EVERY(R.string.pod_kazda),
    TAP(R.string.po_dotknieciu);

    val label: String get() = tr(labelRes)
}

/** Limit rozmiaru MMS – zdjęcia są zmniejszane, żeby zmieścić się w limicie operatora. */
enum class MmsLimit(val label: String, val bytes: Int) {
    KB300("300 KB", 300 * 1024),
    KB600("600 KB", 600 * 1024),
    MB1("1 MB", 1024 * 1024),
}

/** Akcja przesunięcia rozmowy w bok na liście. */
enum class SwipeAction(private val labelRes: Int) {
    NONE(R.string.brak),
    ARCHIVE(R.string.archiwizuj),
    READ(R.string.przeczytane),
    PIN(R.string.przypnij),
    DELETE(R.string.usun);

    val label: String get() = tr(labelRes)
}

data class Template(val id: Long, val text: String)

data class ScheduledMessage(
    val id: Long,
    val addresses: List<String>,
    val text: String,
    val time: Long,
    val subId: Int,
    /** true: o czasie przychodzi powiadomienie z pytaniem, a wysyłka dopiero po „Wyślij”. */
    val confirm: Boolean = false,
    /** Załączniki MMS skopiowane do pamięci aplikacji i zmniejszone już przy planowaniu. */
    val attachments: List<Attachment> = emptyList(),
)

/** Wiadomość zatrzymana przez filtr (do przejrzenia w ustawieniach). */
data class BlockedLogEntry(val address: String, val body: String, val date: Long, val reason: String, val spam: Boolean = false)

/**
 * Ustawienia aplikacji w SharedPreferences. Każde pole jest też stanem Compose,
 * więc zmiana od razu odświeża interfejs; odbiorniki w tle czytają te same wartości.
 */
class Settings private constructor(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("opensms", Context.MODE_PRIVATE)
        .also { runCatching { dropForeignIds(context, it) } }

    /** Wszystkie pola po nazwie – do kopii zapasowej (musi powstać przed samymi polami). */
    private val fields = LinkedHashMap<String, Pref<*>>()

    // Wygląd
    var theme by enumPref("theme", AppTheme.DARK)
    var textSize by enumPref("textSize", TextSize.NORMAL)
    var colorAvatars by boolPref("colorAvatars", true)
    var showSimBadge by boolPref("showSimBadge", true)
    var swipeLeft by enumPref("swipeLeft", SwipeAction.ARCHIVE)
    var swipeRight by enumPref("swipeRight", SwipeAction.READ)
    var haptics by boolPref("haptics", true)
    var relativeTimes by boolPref("relativeTimes", true)

    // Wygląd rozmowy
    /** Powiększenie dymków zmieniane gestem dwóch palców (0.6–2.0). */
    var bubbleZoom by floatPref("bubbleZoom", 1f)
    var listZoom by floatPref("listZoom", 1f)
    /** Ostatni wybór „Zapytaj przed wysłaniem” w arkuszu planowania. */
    var scheduleConfirm by boolPref("scheduleConfirm", false)
    var pinchZoom by boolPref("pinchZoom", true)
    /** Promień rogów dymka w dp (0 – kanciaste, 28 – mocno okrągłe). */
    var bubbleRadius by floatPref("bubbleRadius", 22f)
    var bubbleWidth by enumPref("bubbleWidth", BubbleWidth.NORMAL)
    var bubbleTint by enumPref("bubbleTint", BubbleTint.WHITE)
    var bubbleSpacing by enumPref("bubbleSpacing", BubbleSpacing.NORMAL)
    var bubbleSkin by enumPref("bubbleSkin", BubbleSkin.CLASSIC)
    /** Własny skin: kolory ARGB; [customOut2] = 0 oznacza brak gradientu. */
    var customOut by intPref("customOut", 0xFF0A84FF.toInt())
    var customOut2 by intPref("customOut2", 0)
    var customIn by intPref("customIn", 0xFF26252A.toInt())
    var customOutline by boolPref("customOutline", false)
    var customTail by boolPref("customTail", true)
    var timeMode by enumPref("timeMode", TimeMode.GROUP)
    var bigEmoji by boolPref("bigEmoji", true)
    /** Emotikony tekstowe (`:)`, `<3`) pokazywane jako emoji. */
    var emoticons by boolPref("emoticons", true)
    var dayHeaders by boolPref("dayHeaders", true)
    var senderAvatars by boolPref("senderAvatars", false)
    /** Reakcje SMS („Reacted 👍 to …”) jako emoji pod wiadomością zamiast osobnych dymków. */
    var reactions by boolPref("reactions", true)

    // Wysyłanie
    var deliveryReports by boolPref("deliveryReports", false)
    var signature by stringPref("signature", "")
    var enterSends by boolPref("enterSends", false)
    var longAsMms by boolPref("longAsMms", false)
    var longAsMmsSegments by intPref("longAsMmsSegments", 4)
    var groupAsMms by boolPref("groupAsMms", true)
    var mmsLimit by enumPref("mmsLimit", MmsLimit.KB600)
    var stripAccents by boolPref("stripAccents", false)
    var confirmDelete by boolPref("confirmDelete", true)
    var defaultSubId by intPref("defaultSubId", -1)
    var autoDownloadMms by boolPref("autoDownloadMms", true)
    /** Pobieranie MMS w roamingu – domyślnie wyłączone, bo bywa płatne. */
    var roamingMms by boolPref("roamingMms", false)
    /** Samodzielne ponawianie wysyłki i pobierania MMS po chwilowym błędzie sieci. */
    var autoRetryMms by boolPref("autoRetryMms", true)

    // Powiadomienia
    var notifications by boolPref("notifications", true)
    var notificationPreview by boolPref("notificationPreview", true)
    var copyCodeAction by boolPref("copyCodeAction", true)
    var markReadOnReply by boolPref("markReadOnReply", true)
    var notifyFailures by boolPref("notifyFailures", true)

    // Prywatność i filtry
    var blockUnknown by boolPref("blockUnknown", false)
    var keepBlockedLog by boolPref("keepBlockedLog", true)
    var blockedNumbers by stringSetPref("blockedNumbers")
    var blockedKeywords by stringSetPref("blockedKeywords")
    /** Automatyczne zatrzymywanie podejrzanych wiadomości od nieznanych nadawców. */
    var spamFilter by boolPref("spamFilter", true)
    /** Nadawcy oznaczeni „To nie spam” – filtr spamu ich nie sprawdza. */
    var trustedSenders by stringSetPref("trustedSenders")
    /** Odblokowanie aplikacji odciskiem palca, twarzą albo PIN-em ekranu blokady. */
    var appLock by boolPref("appLock", false)
    /** Treść wiadomości widoczna na ekranie blokady (domyślnie ukryta). */
    var lockScreenContent by boolPref("lockScreenContent", false)

    // Rozmowy
    var pinned by stringSetPref("pinned")
    var archived by stringSetPref("archived")
    var muted by stringSetPref("muted")
    /** Kosz: wpisy „threadId:czas przeniesienia”. */
    var trash by stringSetPref("trash")
    var failedMms by stringSetPref("failedMms")
    /** MMS-y czekające na ponowienie, patrz [com.blacksingularities.opensms.mms.MmsRetry]. */
    var mmsRetries by stringSetPref("mmsRetries")
    /** Raporty doręczenia MMS do kilku osób: „id|adres”, dopóki nie zbiorą się wszystkie. */
    var mmsReports by stringSetPref("mmsReports")
    /** Usunięte wiadomości czekające na koniec czasu „Cofnij” („klucz:data”) – znikną także po zamknięciu aplikacji. */
    var pendingDelete by stringSetPref("pendingDelete")
    /** Własny numer wpisany ręcznie (kilka po przecinku) – wiele kart SIM go nie podaje. */
    var ownNumber by stringPref("ownNumber", "")
    /** Własne numery rozpoznane z MMS-ów zaadresowanych tylko do nas. */
    var learnedNumbers by stringSetPref("learnedNumbers")

    // Aktualizacje
    var autoUpdateCheck by boolPref("autoUpdateCheck", true)
    var lastUpdateCheck by longPref("lastUpdateCheck", 0L)
    var onboardingDone by boolPref("onboardingDone", false)

    private val templatesState = mutableStateOf(readTemplates())
    private val draftsState = mutableStateOf(readDrafts())
    private val scheduledState = mutableStateOf(readScheduled())
    private val blockedLogState = mutableStateOf(readBlockedLog())

    val templates: List<Template> get() = templatesState.value
    val drafts: Map<Long, String> get() = draftsState.value
    val scheduled: List<ScheduledMessage> get() = scheduledState.value
    val blockedLog: List<BlockedLogEntry> get() = blockedLogState.value

    fun isPinned(threadId: Long) = threadId.toString() in pinned
    fun isArchived(threadId: Long) = threadId.toString() in archived
    fun isMuted(threadId: Long) = threadId.toString() in muted

    fun trashedAt(): Map<Long, Long> = trash.mapNotNull { e ->
        val (id, t) = e.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
        (id.toLongOrNull() ?: return@mapNotNull null) to (t.toLongOrNull() ?: 0L)
    }.toMap()

    fun toggleTrashed(ids: Collection<Long>, on: Boolean) {
        val keep = trash.filterNot { e -> ids.any { e.startsWith("$it:") } }.toSet()
        val now = System.currentTimeMillis()
        trash = if (on) keep + ids.map { "$it:$now" } else keep
    }

    fun togglePinned(ids: Collection<Long>, on: Boolean) {
        pinned = if (on) pinned + ids.map { it.toString() } else pinned - ids.map { it.toString() }.toSet()
    }

    fun toggleArchived(ids: Collection<Long>, on: Boolean) {
        archived = if (on) archived + ids.map { it.toString() } else archived - ids.map { it.toString() }.toSet()
    }

    fun toggleMuted(id: Long, on: Boolean) {
        muted = if (on) muted + id.toString() else muted - id.toString()
    }

    /** Usunięte rozmowy nie zostawiają śladów w przypięciach, archiwum i szkicach. */
    fun forgetThreads(ids: Collection<Long>) {
        val keys = ids.map { it.toString() }.toSet()
        pinned = pinned - keys
        archived = archived - keys
        muted = muted - keys
        toggleTrashed(ids, false)
        val d = drafts.toMutableMap()
        ids.forEach { d.remove(it) }
        writeDrafts(d)
    }

    // --- Kopia zapasowa ---

    /** Ustawienia, szablony, blokady i lista zatrzymanych. Bez danych związanych z tym telefonem. */
    fun exportJson(): JSONObject {
        val prefs = JSONObject()
        fields.forEach { (key, p) -> if (key !in LOCAL_KEYS) prefs.put(key, p.toJson()) }
        return JSONObject()
            .put("prefs", prefs)
            .put("templates", JSONArray(templates.map { it.text }))
            .put("blockedLog", blockedLogJson(blockedLog))
    }

    /** Ustawienia zastępują obecne, a listy (blokady, zaufani, szablony, zatrzymane) się sumują – nic nie ginie. */
    fun importJson(o: JSONObject) {
        val prefs = o.optJSONObject("prefs") ?: JSONObject()
        fields.forEach { (key, p) -> if (key !in LOCAL_KEYS && !prefs.isNull(key)) p.fromJson(prefs.get(key)) }
        o.optJSONArray("templates")?.let { a ->
            val texts = (0 until a.length()).map(a::getString)
            val known = templates.map { it.text }.toSet()
            val first = (templates.maxOfOrNull { it.id } ?: 0L) + 1
            saveTemplates(templates + texts.filter { it !in known }.distinct().mapIndexed { i, t -> Template(first + i, t) })
        }
        o.optJSONArray("blockedLog")?.let { a -> writeBlockedLog((blockedLog + parseBlockedLog(a)).distinct().sortedByDescending { it.date }.take(200)) }
    }

    /** Przypięcia, archiwum, wyciszenia i szkice. Id rozmów są inne w każdym telefonie, więc zapisujemy numery. */
    fun exportThreads(list: List<Conversation>): JSONArray {
        val out = JSONArray()
        list.forEach { c ->
            val id = c.threadId
            val draft = drafts[id]
            if (c.addresses.isNotEmpty() && (isPinned(id) || isArchived(id) || isMuted(id) || draft != null)) {
                out.put(
                    JSONObject().put("to", JSONArray(c.addresses)).put("pinned", isPinned(id)).put("archived", isArchived(id))
                        .put("muted", isMuted(id)).put("draft", draft),
                )
            }
        }
        return out
    }

    fun importThreads(list: JSONArray, threadFor: (List<String>) -> Long) {
        for (i in 0 until list.length()) {
            val o = list.getJSONObject(i)
            val to = o.getJSONArray("to")
            val id = threadFor((0 until to.length()).map(to::getString))
            if (o.optBoolean("pinned")) togglePinned(listOf(id), true)
            if (o.optBoolean("archived")) toggleArchived(listOf(id), true)
            if (o.optBoolean("muted")) toggleMuted(id, true)
            if (!o.isNull("draft") && drafts[id].isNullOrBlank()) saveDraft(id, o.getString("draft"))
        }
    }

    // --- Numery zablokowane ---

    fun isBlockedNumber(address: String): Boolean {
        val n = normalizeNumber(address)
        return blockedNumbers.any { normalizeNumber(it) == n || (n.length >= 7 && it.length >= 7 && n.endsWith(normalizeNumber(it).takeLast(9))) }
    }

    fun blockedKeywordIn(text: String): String? {
        val t = text.lowercase()
        return blockedKeywords.firstOrNull { it.isNotBlank() && t.contains(it.lowercase()) }
    }

    fun isTrusted(address: String): Boolean = trustedSenders.any { sameAddress(it, address) }

    /** Podejrzenie spamu to tylko domysł, więc taka wiadomość zostaje na liście nawet przy wyłączonym zapisywaniu. */
    fun addBlockedLog(entry: BlockedLogEntry) {
        if (!keepBlockedLog && !entry.spam) return
        writeBlockedLog((listOf(entry) + blockedLog).take(200))
    }

    fun removeBlockedLog(entry: BlockedLogEntry) = writeBlockedLog(blockedLog - entry)

    private fun writeBlockedLog(list: List<BlockedLogEntry>) {
        blockedLogState.value = list
        sp.edit().putString("blockedLog", blockedLogJson(list).toString()).apply()
    }

    private fun blockedLogJson(list: List<BlockedLogEntry>) = JSONArray(
        list.map { JSONObject().put("a", it.address).put("b", it.body).put("d", it.date).put("r", it.reason).put("s", it.spam) },
    )

    fun clearBlockedLog() {
        blockedLogState.value = emptyList()
        sp.edit().remove("blockedLog").apply()
    }

    private fun readBlockedLog(): List<BlockedLogEntry> =
        runCatching { parseBlockedLog(JSONArray(sp.getString("blockedLog", "[]"))) }.getOrDefault(emptyList())

    private fun parseBlockedLog(arr: JSONArray): List<BlockedLogEntry> = (0 until arr.length()).map {
        val o = arr.getJSONObject(it)
        BlockedLogEntry(o.optString("a"), o.optString("b"), o.optLong("d"), o.optString("r"), o.optBoolean("s", o.optString("r") == tr(R.string.podejrzenie_spamu)))
    }

    // --- Szablony szybkich odpowiedzi ---

    fun saveTemplates(list: List<Template>) {
        templatesState.value = list
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("text", it.text)) }
        sp.edit().putString("templates", arr.toString()).apply()
    }

    private fun readTemplates(): List<Template> {
        val raw = sp.getString("templates", null) ?: return DEFAULT_TEMPLATES.mapIndexed { i, t -> Template(i.toLong() + 1, t) }
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { val o = arr.getJSONObject(it); Template(o.getLong("id"), o.getString("text")) }
        }.getOrDefault(emptyList())
    }

    // --- Szkice ---

    fun saveDraft(threadId: Long, text: String) {
        val d = drafts.toMutableMap()
        if (text.isBlank()) d.remove(threadId) else d[threadId] = text
        if (d != drafts) writeDrafts(d)
    }

    private fun writeDrafts(d: Map<Long, String>) {
        draftsState.value = d
        val o = JSONObject()
        d.forEach { (k, v) -> o.put(k.toString(), v) }
        sp.edit().putString("drafts", o.toString()).apply()
    }

    private fun readDrafts(): Map<Long, String> = runCatching {
        val o = JSONObject(sp.getString("drafts", "{}") ?: "{}")
        o.keys().asSequence().associate { it.toLong() to o.getString(it) }
    }.getOrDefault(emptyMap())

    // --- Wiadomości zaplanowane ---

    fun saveScheduled(list: List<ScheduledMessage>) {
        scheduledState.value = list.sortedBy { it.time }
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(
                JSONObject().put("id", m.id).put("text", m.text).put("time", m.time).put("sub", m.subId).put("confirm", m.confirm)
                    .put("to", JSONArray(m.addresses))
                    .put("files", JSONArray(m.attachments.map { JSONObject().put("uri", it.uri.toString()).put("mime", it.mime).put("name", it.name) })),
            )
        }
        sp.edit().putString("scheduled", arr.toString()).commit()
    }

    /** Odczyt z dysku – odbiornik alarmu może działać w innym procesie niż interfejs. */
    fun reloadScheduled(): List<ScheduledMessage> {
        scheduledState.value = readScheduled()
        return scheduled
    }

    private fun readScheduled(): List<ScheduledMessage> = runCatching {
        val arr = JSONArray(sp.getString("scheduled", "[]"))
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            val to = o.getJSONArray("to")
            ScheduledMessage(
                o.getLong("id"),
                (0 until to.length()).map { i -> to.getString(i) },
                o.getString("text"),
                o.getLong("time"),
                o.optInt("sub", -1),
                o.optBoolean("confirm", false),
                o.optJSONArray("files")?.let { f ->
                    (0 until f.length()).map { i -> f.getJSONObject(i).let { a -> Attachment(Uri.parse(a.getString("uri")), a.getString("mime"), a.getString("name")) } }
                }.orEmpty(),
            )
        }.sortedBy { it.time }
    }.getOrDefault(emptyList())

    // --- Delegaty ---

    private fun boolPref(key: String, def: Boolean) = Pref(key, def, { sp.getBoolean(key, def) }, { putBoolean(key, it) }, { it as? Boolean })
    private fun intPref(key: String, def: Int) = Pref(key, def, { sp.getInt(key, def) }, { putInt(key, it) }, { (it as? Number)?.toInt() })
    private fun floatPref(key: String, def: Float) = Pref(key, def, { sp.getFloat(key, def) }, { putFloat(key, it) }, { (it as? Number)?.toFloat() })
    private fun longPref(key: String, def: Long) = Pref(key, def, { sp.getLong(key, def) }, { putLong(key, it) }, { (it as? Number)?.toLong() })
    private fun stringPref(key: String, def: String) = Pref(key, def, { sp.getString(key, def) ?: def }, { putString(key, it) }, { it as? String })
    private fun stringSetPref(key: String) = Pref<Set<String>>(key, emptySet(), { sp.getStringSet(key, emptySet())?.toSet() ?: emptySet() }, { putStringSet(key, it) }, { v ->
        // Zbiory (blokady, zaufani) łączymy z obecnymi, żeby przywrócenie kopii niczego nie odblokowało.
        (v as? JSONArray)?.let { a -> (0 until a.length()).map(a::getString).toSet() + sp.getStringSet(key, emptySet()).orEmpty() }
    })
    private inline fun <reified E : Enum<E>> enumPref(key: String, def: E) = Pref(
        key,
        def,
        { runCatching { enumValueOf<E>(sp.getString(key, def.name)!!) }.getOrDefault(def) },
        { putString(key, it.name) },
        { v -> enumValues<E>().firstOrNull { it.name == v } },
    )

    private inner class Pref<T>(
        key: String,
        def: T,
        read: () -> T,
        private val write: SharedPreferences.Editor.(T) -> Unit,
        /** Wartość z kopii zapasowej; null, gdy ma zły typ. */
        private val parse: (Any) -> T?,
    ) : ReadWriteProperty<Any?, T> {
        private val state: MutableState<T> = mutableStateOf(runCatching(read).getOrDefault(def))

        init {
            fields[key] = this
        }

        override fun getValue(thisRef: Any?, property: KProperty<*>): T = state.value

        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) = set(value)

        private fun set(value: T) {
            state.value = value
            sp.edit().apply { write(value) }.apply()
        }

        fun toJson(): Any = when (val v = state.value) {
            is Enum<*> -> v.name
            is Set<*> -> JSONArray(v)
            is Float -> v.toDouble()
            else -> v as Any
        }

        fun fromJson(value: Any) {
            parse(value)?.let(::set)
        }
    }

    companion object {
        @Volatile
        private var instance: Settings? = null

        fun get(context: Context): Settings =
            instance ?: synchronized(this) { instance ?: Settings(context.applicationContext).also { instance = it } }

        private const val INSTALL_ID = "installId"

        /** Pola znaczące coś tylko w tym telefonie (id rozmów, kart SIM, stan aplikacji) – poza plikiem kopii. */
        private val LOCAL_KEYS = setOf(
            "pinned", "archived", "muted", "trash", "failedMms", "mmsRetries", "mmsReports", "pendingDelete", "learnedNumbers",
            "defaultSubId", "lastUpdateCheck", "onboardingDone",
        )

        /**
         * Kopia zapasowa Androida przenosi ustawienia na inny telefon, ale numery rozmów i kart SIM
         * znaczą tam co innego – kosz wskazywałby (i po 30 dniach usuwał) przypadkowe rozmowy.
         * Znacznik instalacji leży poza kopią, więc jego brak oznacza dane przywrócone.
         */
        private fun dropForeignIds(context: Context, sp: SharedPreferences) {
            val marker = java.io.File(context.noBackupFilesDir, INSTALL_ID)
            val here = marker.takeIf { it.exists() }?.readText()
            val saved = sp.getString(INSTALL_ID, null)
            if (here != null && here == saved) return
            val restored = if (saved != null) {
                true
            } else {
                // Dane sprzed wprowadzenia znacznika: aktualizacja ma późniejszy czas niż pierwsza instalacja.
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                sp.all.isNotEmpty() && info.firstInstallTime == info.lastUpdateTime
            }
            val id = java.util.UUID.randomUUID().toString()
            val edit = sp.edit().putString(INSTALL_ID, id)
            if (restored) {
                listOf("pinned", "archived", "muted", "trash", "drafts", "failedMms", "defaultSubId", "pendingDelete", "learnedNumbers", "mmsRetries", "mmsReports").forEach { edit.remove(it) }
                // Stary telefon mógł już wysłać zaplanowane – na nowym najpierw pytamy.
                val scheduled = JSONArray(sp.getString("scheduled", "[]"))
                for (i in 0 until scheduled.length()) scheduled.getJSONObject(i).put("confirm", true).put("sub", -1)
                edit.putString("scheduled", scheduled.toString())
            }
            edit.commit()
            marker.writeText(id)
        }

        val DEFAULT_TEMPLATES = listOf(
            tr(R.string.oddzwonie_za_chwile),
            tr(R.string.jestem_w_drodze),
            tr(R.string.nie_moge_teraz_rozmawiac_napisze),
            tr(R.string.dzieki),
            "OK 👍",
        )
    }
}

/**
 * Czy na ten adres da się odpowiedzieć. Nadawcy alfanumeryczni („Google”, „InPost”, „Info”)
 * to jednokierunkowe identyfikatory – operator nie przyjmie wiadomości wysłanej na nie.
 * Numery skrócone (np. „8080”) i adresy e-mail (MMS) są w porządku.
 */
fun canReplyTo(address: String): Boolean {
    val a = address.trim()
    if (a.isEmpty()) return false
    if ('@' in a) return true
    if (a.any { it.isLetter() }) return false
    return a.count { it.isDigit() } >= 3
}

/** Rozmowy z kosza, do których przyszło coś po wyrzuceniu ([trash]: id → czas, [lastMessage]: id → czas ostatniej). */
fun revivedThreads(trash: Map<Long, Long>, lastMessage: Map<Long, Long>): Set<Long> =
    trash.filter { (id, at) -> (lastMessage[id] ?: 0L) > at }.keys

/** Rozmowy do trwałego usunięcia: dość długo w koszu i bez nowszych wiadomości. Nieznanych nie ruszamy. */
fun expiredThreads(trash: Map<Long, Long>, lastMessage: Map<Long, Long>, now: Long, keepMs: Long): Set<Long> =
    trash.filter { (id, at) -> now - at > keepMs && lastMessage[id]?.let { it <= at } == true }.keys

/** Ten sam nadawca, także gdy jeden numer jest z prefiksem kraju, a drugi bez („600…” i „+48600…”). */
fun sameAddress(a: String, b: String): Boolean {
    val named = { s: String -> s.any { it.isLetter() } }
    if (named(a) || named(b)) return a.trim().equals(b.trim(), ignoreCase = true)
    val x = normalizeNumber(a)
    val y = normalizeNumber(b)
    if (x == y) return true
    val dx = x.filter { it.isDigit() }.trimStart('0')
    val dy = y.filter { it.isDigit() }.trimStart('0')
    // Dwa pełne numery międzynarodowe muszą się zgadzać co do cyfry.
    if (x.startsWith("+") && y.startsWith("+")) return dx == dy
    return minOf(dx.length, dy.length) >= 9 && (dx.endsWith(dy) || dy.endsWith(dx))
}

/**
 * Wzorzec LIKE dla wyszukiwania. SQLite nie zna wielkości liter spoza ASCII („Ż” i „ż” to dla niego różne znaki),
 * dlatego taka litera staje się dowolnym znakiem, a dokładne porównanie robi już Kotlin.
 */
fun likePattern(query: String): String = buildString {
    append('%')
    for (c in query) when {
        c == '%' || c == '_' || c == '\\' -> append('\\').append(c)
        c.isLetter() && c.code >= 128 -> append('_')
        else -> append(c)
    }
    append('%')
}

/** Uczestnicy rozmowy z odebranego MMS: nadawca i pozostali odbiorcy, bez własnego numeru ([own]) i powtórzeń. */
fun groupParticipants(from: String, to: List<String>, own: Collection<String>): List<String> {
    if (to.size <= 1) return listOf(from).filter { it.isNotBlank() }
    val out = ArrayList<String>()
    (listOf(from) + to).forEach { a ->
        if (a.isNotBlank() && (a == from || own.none { sameAddress(it, a) }) && out.none { sameAddress(it, a) }) out += a
    }
    return out
}

/**
 * Stan doręczenia MMS po raporcie [status] od [from]. Przy kilku odbiorcach „dostarczono” dopiero, gdy potwierdzą
 * wszyscy; pierwsza odmowa przesądza o „nie doręczono”. Zwraca stan do zapisania (null – czekamy) i nowe [reports].
 */
fun deliveryOf(id: Long, status: Int, from: String, recipients: List<String>, reports: Set<String>): Pair<Int?, Set<String>> {
    val others = reports.filterNot { it.startsWith("$id|") }.toSet()
    // 0x83 (odroczona), 0x85 (nieznany) i 0x86 (przekazana) niczego jeszcze nie rozstrzygają.
    if (status in setOf(0x80, 0x82, 0x84)) return status to others
    if (status != 0x81) return null to reports
    if (recipients.size <= 1) return status to others
    val mine = reports - others + "$id|${normalizeNumber(from)}"
    return if (mine.size >= recipients.size) status to others else null to others + mine
}

/** Numer bez spacji, myślników i nawiasów – do porównań. */
fun normalizeNumber(address: String): String {
    val digits = address.filter { it.isDigit() || it == '+' }
    return if (digits.length >= 3) digits else address.trim().lowercase()
}
