package com.blacksingularities.opensms

import com.blacksingularities.opensms.data.Backup
import com.blacksingularities.opensms.data.BackupCrypto
import com.blacksingularities.opensms.data.BackupLockedException
import com.blacksingularities.opensms.data.MmsRow
import com.blacksingularities.opensms.mms.Pdu
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.random.Random

class BackupTest {
    private val chunk = 64 * 1024

    // Mało iteracji: test sprawdza format, nie odporność na zgadywanie.
    private fun lock(data: ByteArray, password: String = "tajne hasło"): ByteArray {
        val out = ByteArrayOutputStream()
        BackupCrypto.encrypt(out, password.toCharArray(), iterations = 10).use { it.write(data) }
        return out.toByteArray()
    }

    private fun unlock(data: ByteArray, password: String = "tajne hasło"): ByteArray =
        BackupCrypto.decrypt(ByteArrayInputStream(data), password.toCharArray()).use { it.readBytes() }

    @Test
    fun `zaszyfrowana kopia wraca bez zmian przy kazdym rozmiarze`() {
        for (n in listOf(0, 1, chunk - 1, chunk, chunk + 1, 2 * chunk, 3 * chunk + 17)) {
            val data = Random(n).nextBytes(n)
            val locked = lock(data)
            assertTrue(BackupCrypto.isEncrypted(locked))
            assertArrayEquals("rozmiar $n", data, unlock(locked))
        }
    }

    @Test
    fun `zle haslo nie otwiera kopii`() {
        val locked = lock("wiadomość".toByteArray())
        assertThrows(BackupLockedException::class.java) { unlock(locked, "inne hasło") }
    }

    @Test
    fun `uciety zmieniony i przestawiony plik jest odrzucany`() {
        val locked = lock(Random(1).nextBytes(3 * chunk))
        val header = 35
        val block = chunk + 16
        // Ucięcie dokładnie na granicy kawałka – same kawałki są wtedy poprawne.
        assertThrows(BackupLockedException::class.java) { unlock(locked.copyOf(header + 2 * block)) }
        assertThrows(BackupLockedException::class.java) { unlock(locked.copyOf(header - 1)) }
        assertThrows(BackupLockedException::class.java) { unlock(locked.clone().also { it[header + 100] = (it[header + 100] + 1).toByte() }) }
        val swapped = locked.copyOf(header) + locked.copyOfRange(header + block, header + 2 * block) + locked.copyOfRange(header, header + block) + locked.copyOfRange(header + 2 * block, locked.size)
        assertThrows(BackupLockedException::class.java) { unlock(swapped) }
    }

    @Test
    fun `zwykly plik nie udaje zaszyfrowanego`() {
        assertFalse(BackupCrypto.isEncrypted("PK".toByteArray()))
        assertFalse(BackupCrypto.isEncrypted("{\"format\":".toByteArray()))
    }

    @Test
    fun `mms w kopii zachowuje adresy i zalaczniki`() {
        val photo = Random(5).nextBytes(5000)
        val row = MmsRow(7, 3, 1_700_000_000, 1_699_999_990, 1, false, "Żółw", 132, "id@mmsc")
        val parts = listOf(Pdu.Part("image/jpeg", photo, "foto.jpg", "foto", "foto.jpg"), Pdu.Part("text/plain", "Cześć".toByteArray(), charset = 106))
        val out = ByteArrayOutputStream()
        Backup.writeMms(DataOutputStream(out), row, listOf("+48600100200"), listOf("+48600100200" to 137), parts)
        val (o, back) = Backup.readMms(DataInputStream(ByteArrayInputStream(out.toByteArray())))
        assertEquals("Żółw", o.getString("subject"))
        assertEquals("+48600100200", o.getJSONArray("thread").getString(0))
        assertEquals(137, o.getJSONArray("addr").getJSONObject(0).getInt("t"))
        assertArrayEquals(photo, back[0].data)
        assertEquals("foto.jpg", back[0].name)
        assertEquals(null, back[1].name)
        assertEquals("Cześć", back[1].text)
    }
}
