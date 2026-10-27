package com.nouri.app

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import org.junit.Assert.*
import org.junit.Test

class DocumentIoTest {
    @Test fun utf8WritesPreserveUnicodeAndCloseBeforeReturning() {
        var closed = false
        val output = object : ByteArrayOutputStream() { override fun close() { closed = true; super.close() } }
        val text = "Synthetic café 🍚\n\"quoted\""
        writeDocument(text) { output }
        assertTrue(closed)
        assertEquals(text, output.toString("UTF-8"))
    }

    @Test fun partialWriteFlushAndCloseFailuresNeverReportSuccess() {
        var closed = false
        val partial = object : OutputStream() {
            var bytes = 0
            override fun write(value: Int) { if (++bytes > 4) throw IOException("Synthetic full storage") }
            override fun close() { closed = true }
        }
        assertThrows(IOException::class.java) { writeDocument("More than four bytes") { partial } }
        assertTrue(closed)
        val flushFailure = object : ByteArrayOutputStream() { override fun flush() { throw IOException("Synthetic flush failure") } }
        assertThrows(IOException::class.java) { writeDocument("test") { flushFailure } }
        val closeFailure = object : ByteArrayOutputStream() { override fun close() { throw IOException("Synthetic close failure") } }
        assertThrows(IOException::class.java) { writeDocument("test") { closeFailure } }
        assertThrows(IllegalArgumentException::class.java) { writeDocument("test") { null } }
    }

    @Test fun interruptedReadsPropagateInsteadOfReturningTruncatedData() {
        val input = object : InputStream() {
            override fun read(): Int = throw IOException("Synthetic disconnected provider")
        }
        assertThrows(IOException::class.java) { readBounded(input, 100) }
    }

    @Test fun zeroLengthProviderReadsStillMakeProgressAndRespectBounds() {
        val input = object : InputStream() {
            var value = 0
            override fun read(buffer: ByteArray, offset: Int, length: Int) = 0
            override fun read(): Int = if (value < 3) ++value else -1
        }
        assertArrayEquals(byteArrayOf(1, 2, 3), readBounded(input, 3))
        assertArrayEquals(byteArrayOf(), readBounded(byteArrayOf().inputStream(), 0))
        assertThrows(IllegalArgumentException::class.java) { readBounded(byteArrayOf(1).inputStream(), 0) }
        assertThrows(IllegalArgumentException::class.java) { readBounded(byteArrayOf().inputStream(), -1) }
        assertArrayEquals(byteArrayOf(1), readBounded(byteArrayOf(1).inputStream(), Int.MAX_VALUE))
    }
}
