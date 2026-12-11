package com.blacksingularities.opensms

import com.blacksingularities.opensms.util.Copyables
import com.blacksingularities.opensms.util.Copyables.Kind
import com.blacksingularities.opensms.util.NotificationText
import org.junit.Assert.assertEquals
import org.junit.Test

class CopyablesTest {
    private fun values(text: String, code: Boolean = true) = Copyables.find(text, code).map { it.value }

    @Test
    fun codeComesFirstWithoutDuplicate() {
        val items = Copyables.find("Zadzwon 801 123 456. Twoj kod weryfikacyjny to 482 913.", true)
        assertEquals(listOf(Kind.CODE to "482913", Kind.NUMBER to "801123456"), items.map { it.kind to it.value })
    }

    @Test
    fun findsNumbers() {
        assertEquals(listOf("+48123456789"), values("Dzwon: +48 123 456 789."))
        assertEquals(listOf("PL61109010140000071219812874"), values("Konto PL61 1090 1014 0000 0712 1981 2874"))
        assertEquals(listOf("RR123456789PL"), values("Przesylka RR123456789PL w drodze"))
    }

    @Test
    fun findsLinksAndEmails() {
        assertEquals(listOf("https://a.pl/x1234", "jan@b.pl"), values("Zobacz https://a.pl/x1234. Pisz: jan@b.pl"))
    }

    @Test
    fun ignoresDatesTimesAndShortNumbers() {
        assertEquals(emptyList<String>(), values("Wizyta 05.12.2026 lub 2026-12-06 o 18:30, pokoj 12, rok 2026"))
    }

    @Test
    fun notificationTextIsCompact() {
        assertEquals("Hej\nco tam?", NotificationText.compact("Hej \n\n\n co tam?\n"))
        assertEquals("PayPal: kod 392843. Wygasa.", NotificationText.compact("PayPal: kod 392843. Wygasa.\n\n@www.paypal.com #392843"))
        val long = "Potwierdzenie operacji w serwisie banku. Twoj kod weryfikacyjny to 482913."
        assertEquals("482913 · $long", NotificationText.compact(long))
    }
}
