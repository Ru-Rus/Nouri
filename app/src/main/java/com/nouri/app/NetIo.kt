package com.nouri.app

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Shared network-safety helpers.
 * Every HTTP body must be read through [readBoundedBytes] so a misbehaving or hostile
 * endpoint can never stream an unbounded response and exhaust the heap.
 */
object NetIo {
    const val MAX_AI_RESPONSE_BYTES = 2 * 1024 * 1024
    const val MAX_MAP_TILE_BYTES = 512 * 1024
    const val USER_AGENT_SUFFIX = "(+https://github.com/Ru-Rus/Nouri)"

    /** Reads at most [maxBytes]; throws [IllegalArgumentException] as soon as the limit is exceeded. */
    fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() + count <= maxBytes) { "The service response was too large." }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    fun readBoundedText(input: InputStream, maxBytes: Int): String =
        String(readBoundedBytes(input, maxBytes), Charsets.UTF_8)
}
