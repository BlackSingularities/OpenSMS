package com.blacksingularities.opensms.util

/**
 * Wykrywanie kodów jednorazowych (SMS z banku, logowanie) – do przycisku „Kopiuj kod”.
 *
 * Zasada: sam ciąg cyfr nie wystarczy. Potrzebna jest zapowiedź kodu w pobliżu – albo zwrot
 * jednoznaczny („kod weryfikacyjny”, „otp”, „3D Secure”), albo słabsze słowo („kod”, „blik”,
 * „transakcja”) wraz z wyraźnym przypisaniem („kod: 123456”, „kod to 123456”). Dzięki temu
 * marketing bankowy, w którym słowa „blik” czy „transakcja” występują na co dzień, nie zapala
 * znaczka kopiowania.
 *
 * Do tego dwa pewne sygnały: format SMS-ów z kodem przypiętym do domeny („@bank.pl #123456”
 * w ostatniej linii – standard WebOTP) oraz kod stojący tuż po słowie „kod”/„code”/„PIN”
 * („PayPal: kod 392843”), także z prefiksem Google („G-482913”).
 */
object OneTimeCode {
    /** Sklejony SMS wieloczęściowy i tekst MMS-a bywa dłuższy niż jedna wiadomość. */
    private const val MAX_LEN = 1200

    /** Jak daleko od zapowiedzi może stać kod (w znakach). */
    private const val STRONG_DISTANCE = 48
    private const val WEAK_DISTANCE = 26

    /** Zwroty jednoznacznie zapowiadające kod – wystarczą same. */
    private val strongKeywords = listOf(
        "kod jednorazow", "kod weryfikacyjn", "kod weryfikacji", "kod autoryz", "kod sms",
        "kod blik", "kod potwierdz", "kod aktywacyjn", "kod dostepu", "kod dostępu",
        "kod zabezpieczaj", "kod logowan", "twoj kod", "twój kod", "kod to", "kod:",
        "jednorazowe haslo", "jednorazowe hasło", "haslo jednorazowe", "hasło jednorazowe",
        "otp", "3d secure", "3d-secure", "3dsecure",
        "verification code", "security code", "access code", "login code", "auth code",
        "one-time", "one time password", "your code", "code:", "code is",
    )

    /** Słowa, które same o niczym nie przesądzają – wymagają przypisania tuż przed kodem. */
    private val weakKeywords = listOf(
        "kod", "code", "hasło", "haslo", "password", "pin", "weryfik", "verif", "autoryz",
        "potwierdz", "potwierdź", "token", "login", "logowan", "jednorazow", "blik", "transakcj",
    )

    /** Myślnik przed kodem dopuszczamy tylko po literze („G-482913”), nie po cyfrze (daty, numery). */
    private val codeRegex = Regex("""(?<![\d.,:/])(?<!\d-)(\d{4,8}|\d{3}[- ]\d{3})(?![\d.,:/-]*\d)""")
    private val alnumRegex = Regex("""(?<![A-Za-z0-9])([A-Z0-9]{6,8})(?![A-Za-z0-9])""")

    /** Numer telefonu – kod nigdy nie leży w jego środku (kody w osobnych liniach to nie numer). */
    private val phoneRegex = Regex("""\+?\d[\d \t \-()]{5,}\d""")
    private val urlRegex = Regex("""(?:https?://|www\.)\S+""", RegexOption.IGNORE_CASE)

    /** Przypisanie kodu: „kod: 1234”, „kod to 1234”, „code is 1234”, „kod – 1234”. */
    private val assignRegex = Regex("""(?::|=|\bto\b|\bis\b|\bwynosi\b|[-–—])\s*(?:\d{1,2}[.)]\s*)?$""", RegexOption.IGNORE_CASE)

    /** Kod tuż po słowie-zapowiedzi, bez innych słów pomiędzy: „kod 392843”, „PIN 1234”, „code #5521”. */
    private val adjacentRegex = Regex(
        """(?<![\p{L}\d])(?:kod|code|pin|puk|has[lł]o|password|token|otp)(?:em|u)?\s*[#№]?\s*$""",
        RegexOption.IGNORE_CASE,
    )

    /** Ostatnia linia SMS-a z kodem przypiętym do domeny: „@www.paypal.com #392843” (opcjonalnie „%origin”). */
    private val domainBoundRegex = Regex(
        """(?:^|\s)@([A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\.[A-Za-z0-9-]+)+)\s+#([A-Za-z0-9]{4,10})(?:\s+%\S+)?\s*$""",
    )

    private val currencyRegex = Regex(
        """^\s*(?:zł|zl|pln|eur|usd|gbp|chf|czk|€|\$|%|proc\.|procent)""",
        RegexOption.IGNORE_CASE,
    )

    /** Słowa, po których cyfry są kwotą, numerem albo oprocentowaniem – nie kodem. */
    private val amountWords = listOf(
        "kwot", "saldo", "salda", "limit", "rrso", "oprocentowan", "rata", "raty", "cena",
        "nr ", "numer", "rachun", "konto", "konta", "umow", "faktur", "zaplac", "zapłać",
        "do zaplaty", "do zapłaty", "prowizj", "odsetk", "infolini",
    )

    /** Znaleziony kod wraz z miejscem w treści – jedno źródło prawdy dla dymka, menu i powiadomienia. */
    data class Found(val code: String, val range: IntRange)

    fun find(text: String?): String? = findIn(text)?.code

    /** Zapowiedź kolejnego kodu: „kod”, „PIN”, „PUK”… w pobliżu przed cyframi. */
    private val nounRegex = Regex("""(?<!\p{L})(?:kod\p{L}*|codes?|pin|puk|otp|has[lł]\p{L}+|password|token|blik)(?!\p{L})""", RegexOption.IGNORE_CASE)
    private const val NOUN_DISTANCE = 30

    /** Odstęp między kodami na liście: „1234, 5678”, „1234 i 5678”, „1. 1234⏎2. 5678”. */
    private val listGap = Regex("""[\s,;|&+/•*–—-]*(?:(?:i|a|oraz|lub|albo|and|or)\s+)?(?:\d{1,2}[.):]\s*|[•*–—-]\s*|#\s*)?""", RegexOption.IGNORE_CASE)

    /** „Kody: brama: 1234, klatka: 5678” – przy liczbie mnogiej wystarczy podpis z dwukropkiem. */
    private val pluralRegex = Regex("""(?<!\p{L})(?:kody|kodów|kodow|codes|hasła|hasla|piny|pins)(?!\p{L})""", RegexOption.IGNORE_CASE)
    private val notCodeLabel = Regex("""tel|nr|numer|kwot|godz|dni|dat|wa[zż]n|zam""", RegexOption.IGNORE_CASE)

    /**
     * Wszystkie kody w wiadomości, w kolejności występowania. Pierwszy musi spełnić warunki [findIn];
     * kolejne – mieć własną zapowiedź („PUK: 12345678”) albo stać z nim na jednej liście.
     */
    fun findAll(text: String?): List<Found> {
        val main = findIn(text) ?: return emptyList()
        text ?: return emptyList()
        if (domainBound(text) != null) return listOf(main)
        val lower = text.lowercase()
        val blocked = blockedRanges(text)
        val others = (codeRegex.findAll(text) + alnumRegex.findAll(text).filter { m -> m.value.any(Char::isDigit) && m.value.any(Char::isLetter) })
            .filter { m -> m.range.first > main.range.last || m.range.last < main.range.first }
            .filter { m -> blocked.none { m.range.first <= it.last && m.range.last >= it.first } }
            .filterNot { looksLikeDate(it.value) || looksLikeYear(it.value) || looksLikeAmount(text, lower, it.range) }
            .map { Found(it.value.replace(" ", "").replace("-", ""), it.range) }
            .sortedBy { it.range.first }
            .toList()
        val plural = pluralRegex.containsMatchIn(text)
        fun gap(a: Found, b: Found) = text.substring(a.range.last + 1, b.range.first)
        fun listed(a: Found, b: Found) = gap(a, b).let { it.isNotBlank() || '\n' in it } && listGap.matches(gap(a, b))
        fun introduced(c: Found): Boolean {
            val from = maxOf(0, c.range.first - NOUN_DISTANCE, (others + main).filter { it.range.last < c.range.first }.maxOfOrNull { it.range.last + 1 } ?: 0)
            val before = text.substring(from, c.range.first)
            return nounRegex.containsMatchIn(before) && (assignRegex.containsMatchIn(before) || adjacentRegex.containsMatchIn(before))
        }
        fun labelled(a: Found, b: Found) = plural && gap(a, b).let { g -> g.length <= NOUN_DISTANCE && g.trimEnd().endsWith(':') && !notCodeLabel.containsMatchIn(g) }

        val out = arrayListOf(main)
        var last = main
        for (c in others.filter { it.range.first > main.range.last }) {
            if (listed(last, c) || introduced(c) || labelled(last, c)) {
                out += c
                last = c
            }
        }
        var first = main
        for (c in others.filter { it.range.last < main.range.first }.asReversed()) {
            if (listed(c, first) || introduced(c)) {
                out += c
                first = c
            }
        }
        return out.sortedBy { it.range.first }.distinctBy { it.code }
    }

    private fun blockedRanges(text: String): List<IntRange> = buildList {
        phoneRegex.findAll(text).forEach { if (it.value.count(Char::isDigit) >= 9) add(it.range) }
        urlRegex.findAll(text).forEach { add(it.range) }
    }

    fun findIn(text: String?): Found? {
        if (text.isNullOrBlank() || text.length > MAX_LEN) return null
        domainBound(text)?.let { return it }
        val lower = text.lowercase()

        val strong = occurrences(lower, strongKeywords)
        val weak = occurrences(lower, weakKeywords)
        if (strong.isEmpty() && weak.isEmpty()) return null
        val anchors = strong.ifEmpty { weak }
        val maxDistance = if (strong.isNotEmpty()) STRONG_DISTANCE else WEAK_DISTANCE
        val requireAssign = strong.isEmpty()

        val blocked = blockedRanges(text)

        val numeric = codeRegex.findAll(text)
            .filter { accept(text, lower, it.range, blocked, anchors, maxDistance, requireAssign) }
            .filterNot { looksLikeDate(it.groupValues[1]) }
            .minByOrNull { distance(anchors, it.range.first) }
        if (numeric != null) {
            return Found(numeric.groupValues[1].replace(" ", "").replace("-", ""), numeric.range)
        }

        return alnumRegex.findAll(text)
            .filter { m -> m.groupValues[1].any(Char::isDigit) && m.groupValues[1].any(Char::isLetter) }
            .filter { accept(text, lower, it.range, blocked, anchors, maxDistance, requireAssign) }
            .minByOrNull { distance(anchors, it.range.first) }
            ?.let { Found(it.groupValues[1], it.range) }
    }

    /**
     * Format WebOTP: kod po „#” w ostatniej linii. Jeśli ten sam kod stoi wcześniej w treści,
     * wskazujemy tamto miejsce – dymek wyróżnia kod w zdaniu, nie w technicznym dopisku.
     */
    private fun domainBound(text: String): Found? {
        val m = domainBoundRegex.find(text) ?: return null
        val group = m.groups[2] ?: return null
        val code = group.value
        if (code.none(Char::isDigit)) return null
        val earlier = Regex("""(?<![A-Za-z0-9#])${Regex.escape(code)}(?![A-Za-z0-9])""")
            .find(text.substring(0, m.range.first))
        return Found(code, earlier?.range ?: group.range)
    }

    private fun accept(
        text: String,
        lower: String,
        range: IntRange,
        blocked: List<IntRange>,
        anchors: List<IntRange>,
        maxDistance: Int,
        requireAssign: Boolean,
    ): Boolean {
        if (blocked.any { range.first <= it.last && range.last >= it.first }) return false
        if (distance(anchors, range.first) > maxDistance) return false
        val prefix = lower.substring(maxOf(0, range.first - 24), range.first)
        val assigned = assignRegex.containsMatchIn(prefix) || adjacentRegex.containsMatchIn(prefix)
        if (requireAssign && !assigned) return false
        val value = text.substring(range.first, range.last + 1)
        if (!assigned && looksLikeYear(value)) return false
        if (looksLikeAmount(text, lower, range)) return false
        return true
    }

    private fun occurrences(lower: String, keywords: List<String>): List<IntRange> = buildList {
        for (k in keywords) {
            var i = lower.indexOf(k)
            while (i >= 0) {
                add(i until i + k.length)
                i = lower.indexOf(k, i + 1)
            }
        }
    }

    /** Odległość do najbliższego wystąpienia zapowiedzi – nie do pierwszego w wiadomości. */
    private fun distance(anchors: List<IntRange>, pos: Int): Int = anchors.minOf { a ->
        when {
            pos in a -> 0
            pos < a.first -> a.first - pos
            else -> pos - a.last
        }
    }

    private fun looksLikeYear(s: String) = s.length == 4 && s.toIntOrNull()?.let { it in 1990..2099 } == true

    /** „12122026”, „20261205” – data zapisana jednym ciągiem. */
    private fun looksLikeDate(s: String): Boolean {
        if (s.length != 8 || s.any { !it.isDigit() }) return false
        val asYmd = s.take(4).toInt() in 1990..2099 && s.substring(4, 6).toInt() in 1..12 && s.substring(6).toInt() in 1..31
        val asDmy = s.takeLast(4).toInt() in 1990..2099 && s.take(2).toInt() in 1..31 && s.substring(2, 4).toInt() in 1..12
        return asYmd || asDmy
    }

    /** Kwota, procent albo numer rachunku: waluta po cyfrach lub słowo-kwota tuż przed nimi. */
    private fun looksLikeAmount(text: String, lower: String, range: IntRange): Boolean {
        val after = text.substring(range.last + 1)
        if (currencyRegex.containsMatchIn(after)) return true
        val before = lower.substring(maxOf(0, range.first - 16), range.first)
        return amountWords.any { before.contains(it) }
    }
}
