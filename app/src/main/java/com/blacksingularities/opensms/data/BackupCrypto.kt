package com.blacksingularities.opensms.data

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Zaszyfrowanej kopii nie da się odczytać: złe hasło albo uszkodzony lub ucięty plik. */
class BackupLockedException : IOException("backup locked")

/**
 * Szyfrowanie kopii hasłem: klucz z PBKDF2 (HMAC-SHA256), dane w AES-256-GCM po [CHUNK] bajtów, więc duża
 * kopia nie musi mieścić się w pamięci. Numer i znacznik ostatniego kawałka są w wektorze początkowym –
 * zamiana kolejności, podmiana ani ucięcie pliku nie przejdą niezauważone.
 */
object BackupCrypto {
    private val MAGIC = "OSMSENC1".toByteArray(Charsets.US_ASCII)
    private const val ITERATIONS = 600_000
    private const val MAX_ITERATIONS = 5_000_000
    private const val CHUNK = 64 * 1024
    private const val TAG = 16
    private const val SALT = 16
    private const val PREFIX = 7
    const val MAGIC_SIZE = 8

    fun isEncrypted(head: ByteArray): Boolean = head.size >= MAGIC.size && head.copyOf(MAGIC.size).contentEquals(MAGIC)

    fun encrypt(target: OutputStream, password: CharArray, iterations: Int = ITERATIONS): OutputStream {
        val random = SecureRandom()
        val salt = ByteArray(SALT).also(random::nextBytes)
        val prefix = ByteArray(PREFIX).also(random::nextBytes)
        val header = MAGIC + ByteBuffer.allocate(4).putInt(iterations).array() + salt + prefix
        target.write(header)
        return Encryptor(target, key(password, salt, iterations), prefix, header)
    }

    /** [source] razem ze znacznikiem na początku. */
    fun decrypt(source: InputStream, password: CharArray): InputStream {
        val header = ByteArray(MAGIC.size + 4 + SALT + PREFIX)
        try {
            DataInputStream(source).readFully(header)
        } catch (_: EOFException) {
            throw BackupLockedException()
        }
        val iterations = ByteBuffer.wrap(header, MAGIC.size, 4).int
        if (!isEncrypted(header) || iterations !in 1..MAX_ITERATIONS) throw BackupLockedException()
        val salt = header.copyOfRange(MAGIC.size + 4, MAGIC.size + 4 + SALT)
        val prefix = header.copyOfRange(MAGIC.size + 4 + SALT, header.size)
        return Decryptor(source, key(password, salt, iterations), prefix, header)
    }

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun cipher(mode: Int, key: SecretKeySpec, prefix: ByteArray, index: Int, last: Boolean, header: ByteArray): Cipher {
        val iv = ByteBuffer.allocate(12).put(prefix).putInt(index).put(if (last) 1 else 0).array()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(TAG * 8, iv))
            updateAAD(header)
        }
    }

    private class Encryptor(
        private val out: OutputStream,
        private val key: SecretKeySpec,
        private val prefix: ByteArray,
        private val header: ByteArray,
    ) : OutputStream() {
        private val buffer = ByteArrayOutputStream(CHUNK)
        private var index = 0
        private var closed = false

        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(b: ByteArray, off: Int, len: Int) {
            var pos = off
            var left = len
            while (left > 0) {
                // Pełny kawałek wychodzi dopiero, gdy wiadomo, że są po nim następne dane.
                if (buffer.size() == CHUNK) flushChunk(last = false)
                val n = minOf(left, CHUNK - buffer.size())
                buffer.write(b, pos, n)
                pos += n
                left -= n
            }
        }

        private fun flushChunk(last: Boolean) {
            out.write(cipher(Cipher.ENCRYPT_MODE, key, prefix, index++, last, header).doFinal(buffer.toByteArray()))
            buffer.reset()
        }

        override fun flush() = out.flush()

        override fun close() {
            if (closed) return
            closed = true
            flushChunk(last = true)
            out.close()
        }
    }

    private class Decryptor(
        source: InputStream,
        private val key: SecretKeySpec,
        private val prefix: ByteArray,
        private val header: ByteArray,
    ) : InputStream() {
        private val input = source.buffered(CHUNK + TAG + 1)
        private var plain = ByteArray(0)
        private var pos = 0
        private var index = 0
        private var finished = false

        private fun next(): Boolean {
            if (finished) return false
            val data = ByteArray(CHUNK + TAG)
            var n = 0
            while (n < data.size) {
                val r = input.read(data, n, data.size - n)
                if (r < 0) break
                n += r
            }
            input.mark(1)
            val last = input.read() < 0
            if (!last) input.reset()
            try {
                plain = cipher(Cipher.DECRYPT_MODE, key, prefix, index++, last, header).doFinal(data, 0, n)
            } catch (_: GeneralSecurityException) {
                throw BackupLockedException()
            }
            pos = 0
            finished = last
            return true
        }

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (pos == plain.size) if (!next()) return -1
            val n = minOf(len, plain.size - pos)
            plain.copyInto(b, off, pos, pos + n)
            pos += n
            return n
        }

        override fun close() = input.close()
    }
}
