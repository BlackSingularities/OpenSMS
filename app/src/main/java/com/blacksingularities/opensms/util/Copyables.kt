package com.blacksingularities.opensms.util

/** Fragmenty wiadomości, które warto skopiować jednym dotknięciem: kody, numery, linki, e-maile. */
object Copyables {
    enum class Kind { CODE, NUMBER, LINK, EMAIL }

    /** [value] trafia do schowka – numery bez spacji i myślników. */
    data class Item(val kind: Kind, val value: String)

    private const val MAX_ITEMS = 12

    private val email = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}""")
    private val link = Regex("""(?:https?://|www\.)\S+|(?<![\w@.-])(?:[a-z0-9-]+\.)+[a-z]{2,}/\S+""", RegexOption.IGNORE_CASE)
    private val iban = Regex("""(?<![A-Za-z0-9])PL[  ]?\d{2}(?:[  ]?\d{4}){6}(?!\d)""")

    /** Numer przesyłki, zamówienia itp.: wielkie litery z cyframi. */
    private val alnum = Regex("""(?<![\p{L}\d])(?=[A-Z0-9]*\d{3})(?=[A-Z0-9]*[A-Z])[A-Z0-9]{8,34}(?![\p{L}\d])""")

    /** Ciąg cyfr, także w grupach: „+48 123 456 789”, „(22) 123 45 67”. */
    private val number = Regex("""(?<![\p{L}\d])(?<!\d[.,:/-])\+?\(?\d+\)?(?:[  -]\d{2,})*(?![\p{L}\d])(?![.,:/-]\d)""")
    private val date = Regex("""\d{4}-\d{1,2}-\d{1,2}|\d{1,2}-\d{1,2}-\d{4}""")

    fun find(text: String, withCode: Boolean): List<Item> {
        val taken = ArrayList<IntRange>()
        val found = ArrayList<Pair<Int, Item>>()
        fun add(kind: Kind, range: IntRange, value: String) {
            if (taken.any { range.first <= it.last && range.last >= it.first }) return
            taken += range
            found += range.first to Item(kind, value)
        }
        if (withCode) OneTimeCode.findAll(text).forEach { add(Kind.CODE, it.range, it.code) }
        email.findAll(text).forEach { add(Kind.EMAIL, it.range, it.value) }
        link.findAll(text).forEach { add(Kind.LINK, it.range, it.value.trimEnd('.', ',', ';', ':', '!', '?', ')', '"', '\'', '”')) }
        iban.findAll(text).forEach { add(Kind.NUMBER, it.range, it.value.filter(Char::isLetterOrDigit)) }
        alnum.findAll(text).forEach { add(Kind.NUMBER, it.range, it.value) }
        number.findAll(text).forEach { m ->
            val value = m.value.filter { it.isDigit() || it == '+' }
            if (value.count(Char::isDigit) >= 4 && !date.matches(m.value) && !isYear(m.value)) add(Kind.NUMBER, m.range, value)
        }
        return found.sortedWith(compareBy({ it.second.kind != Kind.CODE }, { it.first }))
            .map { it.second }
            .distinctBy { it.value }
            .take(MAX_ITEMS)
    }

    private fun isYear(s: String) = s.length == 4 && s.toIntOrNull()?.let { it in 1990..2099 } == true
}

/** Treść wiadomości do powiadomienia: bez pustych linii i technicznych dopisków, z kodem na początku. */
object NotificationText {
    /** Tyle znaków na pewno mieści się w zwiniętym powiadomieniu. */
    private const val VISIBLE = 28

    private val blankLines = Regex("""[ \t]*\r?\n\s*""")
    private val webOtpLine = Regex("""\n@\S+\.\S+ #[A-Za-z0-9]{4,10}(?: %\S+)?$""")

    fun compact(body: String): String {
        val text = body.trim().replace(blankLines, "\n").replace(webOtpLine, "")
        val found = OneTimeCode.findAll(text)
        return if (found.isEmpty() || found.last().range.last < VISIBLE) text else found.joinToString(", ") { it.code } + " · " + text
    }
}
