package com.blacksingularities.opensms

import com.blacksingularities.opensms.update.isNewer
import com.blacksingularities.opensms.util.OneTimeCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OneTimeCodeTest {
    @Test
    fun findsBankCodes() {
        assertEquals("482913", OneTimeCode.find("Twój kod weryfikacyjny to 482913. Nie podawaj go nikomu."))
        assertEquals("7731", OneTimeCode.find("Kod BLIK: 7731"))
        assertEquals("123456", OneTimeCode.find("Your verification code is 123-456"))
    }

    @Test
    fun ignoresAmountsAndPlainMessages() {
        assertNull(OneTimeCode.find("Spotkajmy się o 18:30 pod kinem"))
        assertEquals("889201", OneTimeCode.find("Kod autoryzacji transakcji na 2500 zł: 889201"))
    }

    @Test
    fun ignoresBankMarketing() {
        assertNull(OneTimeCode.find("Wlacz BLIKA zblizeniowego, zrob nim 10 transakcji do 5.12.2026 r. i zgarnij 100 zl w formie czeku BLIK. Regulamin na stronie Alior Banku."))
        assertNull(OneTimeCode.find("Alior Bank: Twoj numer telefonu zarejestrowany w BLIK zostal przypisany do rachunku w innym banku. Jezeli nie wykonywales tej operacji skontaktuj sie z infolinia."))
        assertNull(OneTimeCode.find("Kazdy plan jest wazny, bo jest Twoj. Sprawdz pozyczke w Alior Mobile/Online. RRSO 13,13%"))
        assertNull(OneTimeCode.find("Potwierdzamy transakcje na kwote 2500 zl"))
        assertNull(OneTimeCode.find("Twoja rata wynosi 1499 zl miesiecznie"))
    }

    @Test
    fun ignoresPhoneNumbersAndLinks() {
        assertNull(OneTimeCode.find("W sprawie autoryzacji zadzwon na infolinie 801 123 456"))
        assertNull(OneTimeCode.find("Potwierdz transakcje: +48 123 456 789"))
        assertNull(OneTimeCode.find("Potwierdz logowanie na https://bank.pl/promo2024"))
    }

    @Test
    fun ignoresDatesAndIdentifiers() {
        assertNull(OneTimeCode.find("Kod rabatowy wazny do 12122026"))
        assertNull(OneTimeCode.find("Autoryzacja dotyczy umowy nr 445566"))
    }

    @Test
    fun reportsCodeRangeInText() {
        val t = "Twoj kod weryfikacyjny to 482 913"
        val f = OneTimeCode.findIn(t)!!
        assertEquals("482913", f.code)
        assertEquals("482 913", t.substring(f.range.first, f.range.last + 1))
    }

    @Test
    fun findsCodeInLongMultipartMessage() {
        val filler = "Dziekujemy za skorzystanie z naszych uslug. ".repeat(9)
        assertEquals("914273", OneTimeCode.find(filler + "Twoj kod weryfikacyjny to 914273."))
    }

    @Test
    fun findsDomainBoundCodes() {
        val t = "PayPal: kod 392843. Wygasa za 10 min. Nie odpisuj.\n@www.paypal.com #392843"
        val f = OneTimeCode.findIn(t)!!
        assertEquals("392843", f.code)
        assertEquals(12, f.range.first)
        assertEquals("A1B2C3", OneTimeCode.find("Your login\n\n@example.com #A1B2C3 %shop.example.com"))
        assertEquals("771204", OneTimeCode.find("@bank.pl #771204"))
    }

    @Test
    fun findsCodeRightAfterKeyword() {
        assertEquals("392843", OneTimeCode.find("PayPal: kod 392843. Wygasa za 10 min."))
        assertEquals("5521", OneTimeCode.find("Uzyj kodu 5521 aby sie zalogowac"))
        assertEquals("4417", OneTimeCode.find("Your PIN 4417"))
        assertEquals("482913", OneTimeCode.find("G-482913 to Twój kod weryfikacyjny Google."))
    }

    @Test
    fun adjacencyDoesNotCatchOtherNumbers() {
        assertNull(OneTimeCode.find("Kod pocztowy 00-950 Warszawa"))
        assertNull(OneTimeCode.find("Zmiana kodu PIN do karty w oddziale, nr 2201"))
        assertNull(OneTimeCode.find("Spotkanie 2026-12-05, sala 1204"))
    }

    private fun all(text: String) = OneTimeCode.findAll(text).map { it.code }

    @Test
    fun findsSeveralCodes() {
        assertEquals(listOf("482913", "551204"), all("Kod 1: 482913, kod 2: 551204"))
        assertEquals(listOf("1234", "5678", "9012"), all("Twoje kody: 1234, 5678 i 9012"))
        assertEquals(listOf("482913", "551204"), all("Kody:\n1. 482913\n2. 551204"))
        assertEquals(listOf("1234", "12345678"), all("Kod PIN: 1234, PUK: 12345678"))
        assertEquals(listOf("1234", "5678"), all("Kod do bramy: 1234, kod: 5678"))
        assertEquals(listOf("1234", "5678"), all("Kody do wejscia: brama: 1234, klatka: 5678"))
        assertEquals(listOf("ABC123", "DEF456"), all("Kody: ABC123, DEF456"))
    }

    @Test
    fun severalCodesIgnoreOtherNumbers() {
        assertEquals(listOf("482913"), all("Twoj kod to 482913. Kwota 2500 zl, zamowienie 77123, tel. 801 123 456"))
        assertEquals(listOf("889201"), all("Kod autoryzacji transakcji na 2500 zł: 889201"))
        assertEquals(listOf("8899"), all("Zamowienie 12345, kod: 8899"))
        assertEquals(listOf("392843"), all("PayPal: kod 392843.\n@www.paypal.com #392843"))
        assertEquals(emptyList<String>(), all("Spotkanie 2026-12-05, sala 1204"))
    }

    @Test
    fun versionCompare() {
        assertTrue(isNewer("0.1.1", "0.1.0"))
        assertTrue(isNewer("0.2.0", "0.1.9"))
        assertTrue(isNewer("0.1.0.15", "0.1.0"))
        assertFalse(isNewer("0.1.0", "0.1.0"))
        assertFalse(isNewer("0.1.0", "0.1.0-dev"))
    }
}
