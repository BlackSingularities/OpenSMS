package com.blacksingularities.opensms.data

import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.mms.MmsPersister
import com.blacksingularities.opensms.mms.Pdu
import com.blacksingularities.opensms.tr

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Kopia zapasowa w jednym pliku (ZIP, opcjonalnie zaszyfrowany hasłem): SMS-y, MMS-y z załącznikami, ustawienia,
 * szablony, blokady oraz przypięcia, archiwum, wyciszenia i szkice rozmów. Import pomija wiadomości, które już są
 * w telefonie, więc można go powtarzać bez duplikatów. Czyta też starsze kopie JSON z samymi SMS-ami.
 */
object Backup {
    data class Result(val total: Int, val added: Int)
    data class Exported(val sms: Int, val mms: Int)

    private const val FORMAT = "opensms-backup"
    private const val INFO = "info.json"
    private const val SETTINGS = "settings.json"
    private const val SMS = "sms.jsonl"
    private const val MMS = "mms/"
    private const val THREADS = "threads.json"
    private const val END = "end"
    private const val MAX_PART = 64 * 1024 * 1024

    private const val PROVIDER_CHUNK = 500

    fun export(context: Context, target: Uri, password: CharArray?, withMms: Boolean, onProgress: (Float) -> Unit = {}): Exported {
        try {
            val raw = context.contentResolver.openOutputStream(target, "wt") ?: error(tr(R.string.nie_mozna_zapisac_pliku))
            return raw.use { file ->
                val out = if (password != null) BackupCrypto.encrypt(file.buffered(), password) else file.buffered()
                ZipOutputStream(out).use { write(context, it, withMms, onProgress) }
            }
        } catch (e: Exception) {
            // Niedokończony plik wyglądałby jak dobra kopia.
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
            throw e
        }
    }

    private fun write(context: Context, zip: ZipOutputStream, withMms: Boolean, onProgress: (Float) -> Unit): Exported {
        val store = MessageStore(context)
        val settings = Settings.get(context)
        fun entry(name: String, text: String) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(text.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        val sms = store.allSms()
        val mms = if (withMms) store.mmsRows() else emptyList()
        val total = (sms.size + mms.size).coerceAtLeast(1)
        entry(
            INFO,
            JSONObject().put("format", FORMAT).put("version", 2).put("exported", System.currentTimeMillis())
                .put("sms", sms.size).put("mms", mms.size).toString(),
        )
        entry(SETTINGS, settings.exportJson().toString())
        zip.putNextEntry(ZipEntry(SMS))
        sms.forEachIndexed { i, m ->
            zip.write((smsJson(m).toString() + "\n").toByteArray(Charsets.UTF_8))
            if (i % PROVIDER_CHUNK == 0) onProgress(i.toFloat() / total)
        }
        zip.closeEntry()
        val people = HashMap<Long, List<String>>()
        mms.forEachIndexed { i, row ->
            zip.putNextEntry(ZipEntry("$MMS$i"))
            writeMms(DataOutputStream(zip), row, people.getOrPut(row.threadId) { store.threadAddresses(row.threadId) }, store.mmsAddresses(row.id), MmsPersister.readParts(context, row.id, keepUnreadable = true))
            zip.closeEntry()
            onProgress((sms.size + i).toFloat() / total)
        }
        entry(THREADS, settings.exportThreads(store.conversations()).toString())
        entry(END, "ok")
        return Exported(sms.size, mms.size)
    }

    private fun smsJson(m: Message) = JSONObject()
        .put("address", m.address)
        .put("body", m.body)
        .put("date", m.date)
        .put("date_sent", m.dateSent)
        .put("type", boxToType(m.box))
        .put("read", m.read)

    /** Jeden MMS: opis w JSON, a po nim kolejno dane części. */
    internal fun writeMms(out: DataOutputStream, row: MmsRow, thread: List<String>, addresses: List<Pair<String, Int>>, parts: List<Pdu.Part>) {
        val o = JSONObject()
            .put("date", row.date).put("date_sent", row.dateSent).put("box", row.box).put("read", row.read)
            .put("subject", row.subject).put("m_id", row.messageId).put("type", row.type)
            .put("thread", JSONArray(thread))
            .put("addr", JSONArray(addresses.map { (a, t) -> JSONObject().put("a", a).put("t", t) }))
            .put(
                "parts",
                JSONArray(parts.map { JSONObject().put("ct", it.contentType).put("name", it.name).put("cid", it.contentId).put("cl", it.contentLocation).put("cs", it.charset) }),
            )
        fun block(b: ByteArray) {
            out.writeInt(b.size)
            out.write(b)
        }
        block(o.toString().toByteArray(Charsets.UTF_8))
        parts.forEach { block(it.data) }
        out.flush()
    }

    internal fun readMms(input: DataInputStream): Pair<JSONObject, List<Pdu.Part>> {
        fun block(): ByteArray {
            val n = input.readInt()
            require(n in 0..MAX_PART) { "size" }
            return ByteArray(n).also(input::readFully)
        }
        val o = JSONObject(String(block(), Charsets.UTF_8))
        val list = o.getJSONArray("parts")
        fun JSONObject.text(key: String) = if (isNull(key)) null else optString(key)
        val parts = (0 until list.length()).map { i ->
            val p = list.getJSONObject(i)
            Pdu.Part(p.getString("ct"), block(), p.text("name"), p.text("cid"), p.text("cl"), p.optInt("cs"))
        }
        return o to parts
    }

    fun isEncrypted(context: Context, source: Uri): Boolean =
        open(context, source).use { BackupCrypto.isEncrypted(head(it)) }

    private fun open(context: Context, source: Uri): InputStream =
        context.contentResolver.openInputStream(source) ?: error(tr(R.string.nie_mozna_odczytac_pliku))

    private fun head(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        while (out.size() < BackupCrypto.MAGIC_SIZE) out.write(input.read().takeIf { it >= 0 } ?: break)
        return out.toByteArray()
    }

    fun import(context: Context, source: Uri, password: CharArray?, withSettings: Boolean, onProgress: (Float) -> Unit = {}): Result {
        val file = BufferedInputStream(open(context, source))
        file.use {
            file.mark(BackupCrypto.MAGIC_SIZE + 1)
            val head = head(file)
            file.reset()
            val importer = Importer(context, withSettings, onProgress)
            if (BackupCrypto.isEncrypted(head)) {
                importer.zip(BackupCrypto.decrypt(file, password ?: throw BackupLockedException()))
            } else if (head.size > 1 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) {
                importer.zip(file)
            } else {
                importer.oldJson(file.readBytes().toString(Charsets.UTF_8))
            }
            onProgress(1f)
            return Result(importer.total, importer.added)
        }
    }

    private class Importer(private val context: Context, private val withSettings: Boolean, private val onProgress: (Float) -> Unit) {
        private val store = MessageStore(context)
        private val settings = Settings.get(context)
        private val knownSms by lazy { store.allSms().mapTo(HashSet()) { smsKey(it.address, it.date, it.body) } }
        private val knownMms by lazy { store.mmsRows().mapTo(HashSet()) { mmsKey(it.date, it.box, it.messageId, it.threadId) } }
        private var expected = 1
        private var seen = 0
        var total = 0
        var added = 0

        private fun smsKey(address: String, date: Long, body: String) = "$date|$address|$body"
        private fun mmsKey(date: Long, box: Int, id: String?, thread: Long) = "$date|$box|${id.orEmpty()}|$thread"

        private fun step() {
            if (++seen % 50 == 0) onProgress((seen.toFloat() / expected).coerceAtMost(1f))
        }

        fun zip(input: InputStream) {
            var valid = false
            var complete = false
            ZipInputStream(input).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.name != INFO && !valid) break
                    when {
                        e.name == INFO -> {
                            val o = runCatching { JSONObject(zip.readBytes().toString(Charsets.UTF_8)) }.getOrNull()
                            valid = o?.optString("format") == FORMAT
                            if (o != null) expected = (o.optInt("sms") + o.optInt("mms")).coerceAtLeast(1)
                        }
                        e.name == SETTINGS -> if (withSettings) settings.importJson(JSONObject(zip.readBytes().toString(Charsets.UTF_8)))
                        e.name == SMS -> zip.bufferedReader(Charsets.UTF_8).let { r ->
                            while (true) sms(JSONObject(r.readLine() ?: break))
                        }
                        e.name.startsWith(MMS) -> mms(DataInputStream(zip))
                        e.name == THREADS -> if (withSettings) settings.importThreads(JSONArray(zip.readBytes().toString(Charsets.UTF_8))) { store.threadIdFor(it) }
                        e.name == END -> complete = true
                    }
                }
                // Dopiero koniec strumienia potwierdza, że zaszyfrowany plik nie został ucięty.
                while (input.read() >= 0) Unit
            }
            if (!valid) error(tr(R.string.to_nie_jest_plik_kopii))
            if (!complete) error(tr(R.string.kopia_niepelna_1, added))
        }

        fun oldJson(text: String) {
            val root = runCatching { JSONObject(text) }.getOrNull()
            if (root?.optString("format") != FORMAT) error(tr(R.string.to_nie_jest_plik_kopii))
            val arr = root.optJSONArray("sms") ?: JSONArray()
            expected = arr.length().coerceAtLeast(1)
            for (i in 0 until arr.length()) sms(arr.getJSONObject(i))
        }

        private fun sms(o: JSONObject) {
            step()
            total++
            val address = o.optString("address")
            val body = o.optString("body")
            val date = o.optLong("date")
            if (address.isBlank() || !knownSms.add(smsKey(address, date, body))) return
            if (store.insertSmsRaw(address, body, date, o.optLong("date_sent"), o.optInt("type", 1), o.optBoolean("read", true))) added++
        }

        private fun mms(input: DataInputStream) {
            step()
            total++
            val (o, parts) = readMms(input)
            val people = o.getJSONArray("thread").let { a -> (0 until a.length()).map(a::getString) }
            if (people.isEmpty()) return
            val addr = o.getJSONArray("addr").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { it.getString("a") to it.getInt("t") } } }
            val thread = store.threadIdFor(people)
            val date = o.getLong("date")
            val box = o.getInt("box")
            val id = if (o.isNull("m_id")) null else o.optString("m_id")
            if (!knownMms.add(mmsKey(date, box, id, thread))) return
            fun of(type: Int) = addr.filter { it.second == type }.map { it.first }
            val uri = MmsPersister.insert(
                context = context,
                box = box,
                threadId = thread,
                from = of(MessageStore.ADDR_FROM).firstOrNull(),
                to = of(MessageStore.ADDR_TO),
                cc = of(MessageStore.ADDR_CC),
                subject = if (o.isNull("subject")) null else o.optString("subject"),
                date = date,
                messageId = id,
                transactionId = null,
                messageType = o.optInt("type", MessageStore.M_RETRIEVE_CONF),
                parts = parts,
                read = o.optBoolean("read", true),
                subId = -1,
                allPartsRequired = true,
                dateSent = o.optLong("date_sent"),
            )
            if (uri != null) added++
        }
    }

    private fun boxToType(box: Box) = when (box) {
        Box.INBOX -> 1
        Box.SENT -> 2
        Box.DRAFT -> 3
        Box.OUTBOX -> 4
        Box.FAILED -> 5
    }
}
