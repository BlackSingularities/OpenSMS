package com.blacksingularities.opensms

import com.blacksingularities.opensms.data.expiredThreads
import com.blacksingularities.opensms.data.groupParticipants
import com.blacksingularities.opensms.data.likePattern
import com.blacksingularities.opensms.data.revivedThreads
import com.blacksingularities.opensms.data.sameAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadRulesTest {
    @Test
    fun `kosz usuwa tylko stare rozmowy bez nowych wiadomosci`() {
        val trash = mapOf(1L to 100L, 2L to 100L, 3L to 100L, 4L to 950L)
        // 1 – bez zmian, 2 – przyszła nowa wiadomość, 3 – nie ma jej w bazie, 4 – wyrzucona niedawno.
        val last = mapOf(1L to 90L, 2L to 500L, 4L to 10L)
        assertEquals(setOf(2L), revivedThreads(trash, last))
        assertEquals(setOf(1L), expiredThreads(trash, last, now = 1000L, keepMs = 100L))
    }

    @Test
    fun `grupa z mms bez wlasnego numeru`() {
        val to = listOf("+48600100200", "602 000 111", "+48603000222")
        assertEquals(listOf("+48500500500", "602 000 111", "+48603000222"), groupParticipants("+48500500500", to, setOf("600100200")))
        // Nadawca powtórzony w odbiorcach pod inną postacią nie dubluje się.
        assertEquals(listOf("+48602000111", "+48600100200", "+48603000222"), groupParticipants("+48602000111", to, emptySet()))
        // Wiadomość tylko do nas to zwykła rozmowa z nadawcą.
        assertEquals(listOf("+48500500500"), groupParticipants("+48500500500", listOf("+48600100200"), emptySet()))
    }

    @Test
    fun `wzorzec wyszukiwania`() {
        assertEquals("%_aba%", likePattern("Żaba"))
        assertEquals("%100\\%%", likePattern("100%"))
        assertEquals("%a\\_b\\\\c%", likePattern("a_b\\c"))
    }

    @Test
    fun `ten sam numer z prefiksem i bez`() {
        assertTrue(sameAddress("600 100 200", "+48600100200"))
        assertTrue(sameAddress("0048600100200", "+48600100200"))
        assertTrue(sameAddress("InPost", "inpost"))
        assertFalse(sameAddress("+48600100200", "+49600100200"))
        assertFalse(sameAddress("600100200", "600100201"))
        assertFalse(sameAddress("Bank123", "Info123"))
        assertFalse(sameAddress("8080", "18080"))
    }
}
