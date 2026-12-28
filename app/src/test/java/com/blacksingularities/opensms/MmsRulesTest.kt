package com.blacksingularities.opensms

import com.blacksingularities.opensms.data.Delivery
import com.blacksingularities.opensms.data.MessageStore
import com.blacksingularities.opensms.data.deliveryOf
import com.blacksingularities.opensms.mms.MmsRetry
import com.blacksingularities.opensms.mms.maxVideoSeconds
import com.blacksingularities.opensms.mms.planVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MmsRulesTest {
    @Test
    fun `film miesci sie w limicie a za dlugi jest odrzucany`() {
        val limit = 600 * 1024
        for (s in listOf(1, 5, 15, 30, 60)) {
            val p = planVideo(s * 1000L, limit, hasAudio = true)!!
            assertTrue("$s s", (p.videoBitrate + p.audioBitrate).toLong() * s / 8 <= limit)
        }
        assertNull(planVideo(600_000, limit, true))
        assertNotNull(planVideo(maxVideoSeconds(limit) * 1000, limit, true))
        assertNull(planVideo((maxVideoSeconds(limit) + 2) * 1000, limit, true))
    }

    @Test
    fun `krotszy film ma lepszy obraz`() {
        assertTrue(planVideo(3_000, 1024 * 1024, true)!!.height > planVideo(60_000, 1024 * 1024, true)!!.height)
    }

    @Test
    fun `ponawia tylko gdy wiadomosc na pewno nie dotarla`() {
        assertTrue(MmsRetry.canResend(8, null)) // brak sieci danych
        assertTrue(MmsRetry.canResend(3, null)) // brak połączenia z centrum MMS
        assertTrue(MmsRetry.canResend(-1, 0xC0)) // chwilowy błąd centrum
        assertFalse(MmsRetry.canResend(-1, 0xE0)) // odmowa na stałe
        assertFalse(MmsRetry.canResend(5, null)) // przerwane połączenie – mogła dotrzeć
        assertFalse(MmsRetry.canResend(4, null))
    }

    @Test
    fun `proby sie koncza i wpis wraca z zapisu`() {
        assertEquals(60_000L, MmsRetry.delayFor(0))
        assertEquals(3_600_000L, MmsRetry.delayFor(3))
        assertNull(MmsRetry.delayFor(4))
        val e = MmsRetry.Entry(MmsRetry.SEND, 12, 2, 1_700_000_000_000)
        assertEquals(e, MmsRetry.parse(e.toString()))
        assertNull(MmsRetry.parse("s|x|1|2"))
    }

    @Test
    fun `mms do grupy jest dostarczony dopiero po raporcie od wszystkich`() {
        val to = listOf("+48600100200", "+48600100300")
        val (first, waiting) = deliveryOf(5, 0x81, to[0], to, setOf("9|x"))
        assertNull(first)
        // Powtórzony raport tej samej osoby nie liczy się podwójnie.
        assertNull(deliveryOf(5, 0x81, to[0], to, waiting).first)
        val (second, rest) = deliveryOf(5, 0x81, to[1], to, waiting)
        assertEquals(0x81, second)
        assertEquals(setOf("9|x"), rest)
        assertEquals(0x82, deliveryOf(5, 0x82, to[1], to, waiting).first)
        assertNull(deliveryOf(5, 0x83, to[0], to.take(1), emptySet()).first)
    }

    @Test
    fun `stan mms z kolumn bazy`() {
        assertEquals(Delivery.NONE, MessageStore.mmsDelivery(false, 0))
        assertEquals(Delivery.PENDING, MessageStore.mmsDelivery(true, 0))
        assertEquals(Delivery.DELIVERED, MessageStore.mmsDelivery(true, 0x81))
        assertEquals(Delivery.FAILED, MessageStore.mmsDelivery(true, 0x80))
    }
}
