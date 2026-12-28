package com.usefulnote.app.model

import kotlin.js.Date
import kotlin.random.Random

actual fun platformRandomUuid(): String {
    val bytes = ByteArray(16)
    Random.nextBytes(bytes)
    bytes[6] = ((bytes[6].toInt() and 0x0f) or 0x40).toByte()
    bytes[8] = ((bytes[8].toInt() and 0x3f) or 0x80).toByte()
    val hex = "0123456789abcdef"
    val sb = StringBuilder(36)
    for (i in 0 until 16) {
        if (i == 4 || i == 6 || i == 8 || i == 10) sb.append('-')
        val v = bytes[i].toInt() and 0xff
        sb.append(hex[v ushr 4])
        sb.append(hex[v and 0x0f])
    }
    return sb.toString()
}

actual fun platformCurrentTimeMillis(): Long = Date.now().toLong()

actual fun platformDefaultLanguageCode(): String {
    val nav = js("typeof navigator !== 'undefined' && navigator.language ? navigator.language : 'ja'")
    return nav.toString()
}
