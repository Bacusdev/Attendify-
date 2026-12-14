package com.attendify.pro.core

import java.security.SecureRandom
import java.util.Base64

/**
 * QR codes carry only an opaque random 128-bit token (no LRN, no name).
 * The token is mapped to a student locally. Regenerating replaces the token;
 * revoking sets a flag on the student record.
 */
object QrPayload {
    const val PREFIX = "ATTENDIFY1:"
    private val TOKEN = Regex("[A-Za-z0-9_-]{22}")

    sealed interface Decoded {
        data class Valid(val token: String) : Decoded
        data class Invalid(val reason: String) : Decoded
    }

    fun newToken(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun encode(token: String): String {
        require(TOKEN.matches(token)) { "Malformed token" }
        return PREFIX + token
    }

    fun decode(raw: String?): Decoded {
        if (raw.isNullOrBlank()) return Decoded.Invalid("empty")
        val text = raw.trim()
        if (!text.startsWith(PREFIX)) return Decoded.Invalid("not an Attendify code")
        val token = text.removePrefix(PREFIX)
        return if (TOKEN.matches(token)) Decoded.Valid(token) else Decoded.Invalid("malformed token")
    }
}
