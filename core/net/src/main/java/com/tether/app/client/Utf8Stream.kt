package com.tether.app.client

/** Streaming strict UTF-8 check (web `TextDecoder("utf-8", {fatal: true}).decode(bytes, {stream: true})`): a trailing incomplete sequence passes. */
object Utf8Stream {
    fun isValid(bytes: ByteArray): Boolean {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
        val out = java.nio.CharBuffer.allocate(maxOf(bytes.size, 1))
        return !decoder.decode(java.nio.ByteBuffer.wrap(bytes), out, false).isError
    }
}
