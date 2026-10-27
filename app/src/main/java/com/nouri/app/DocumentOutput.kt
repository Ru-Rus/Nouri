package com.nouri.app

import java.io.OutputStream

/** Return only after write, flush and close succeed. Provider errors propagate to the UI. */
internal fun writeDocument(text: String, open: () -> OutputStream?) {
    requireNotNull(open()) { "The document provider did not open the destination." }
        .bufferedWriter(Charsets.UTF_8).use { it.write(text) }
}
