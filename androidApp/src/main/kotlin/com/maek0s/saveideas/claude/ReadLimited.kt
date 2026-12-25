package com.maek0s.saveideas.claude

import java.io.InputStream
import okio.Buffer

/** Null when the answer is longer than [limit] bytes. [beforeRead] runs before each blocking read and may throw. */
internal fun InputStream.readLimited(limit: Long, beforeRead: () -> Unit = {}): String? {
    val buffer = Buffer()
    val chunk = ByteArray(8_192)
    while (buffer.size <= limit) {
        beforeRead()
        val count = read(chunk)
        if (count < 0) return buffer.readUtf8()
        buffer.write(chunk, 0, count)
    }
    return null
}
