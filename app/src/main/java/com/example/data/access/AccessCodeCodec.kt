package com.example.data.access

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

object AccessCodeCodec {

    private const val SECRET_PEPPER = "IPFOUNDER_OTP_QUOTA_V1_2026"
    private const val SALT_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val secureRandom = SecureRandom()

    const val DEFAULT_ADMIN_PIN = "2026"
    val DEFAULT_ADMIN_PIN_HASH: String = hashSecret(DEFAULT_ADMIN_PIN)

    private val CODE_REGEX = Regex("""^IPF-(\d{3,4}[MG])-([A-Z0-9]{4})-([A-F0-9]{4})$""")

    data class ValidatedCode(
        val normalizedCode: String,
        val quotaMb: Int,
        val quotaBytes: Long,
        val codeHash: String,
        val maskedCode: String
    )

    fun generateCode(quotaMb: Int): String {
        val safeMb = quotaMb.coerceIn(1, 999_000)
        val quotaToken = if (safeMb >= 1024 && safeMb % 1024 == 0 && (safeMb / 1024) <= 999) {
            String.format(Locale.US, "%03dG", safeMb / 1024)
        } else if (safeMb > 9999) {
            val gb = ((safeMb + 512) / 1024).coerceIn(1, 999)
            String.format(Locale.US, "%03dG", gb)
        } else {
            String.format(Locale.US, "%03dM", safeMb)
        }
        val salt = buildString {
            repeat(4) {
                append(SALT_ALPHABET[secureRandom.nextInt(SALT_ALPHABET.length)])
            }
        }
        val sig = computeSignature(quotaToken, salt)
        return "IPF-$quotaToken-$salt-$sig"
    }

    fun parseAndValidate(rawInput: String): ValidatedCode? {
        val normalized = rawInput
            .trim()
            .uppercase(Locale.US)
            .replace(" ", "")
        val match = CODE_REGEX.matchEntire(normalized) ?: return null
        val quotaToken = match.groupValues[1]
        val salt = match.groupValues[2]
        val providedSig = match.groupValues[3]

        val expectedSig = computeSignature(quotaToken, salt)
        if (providedSig != expectedSig) return null

        val numericPart = quotaToken.dropLast(1).toIntOrNull() ?: return null
        if (numericPart <= 0) return null

        val unit = quotaToken.last()
        val quotaMb = if (unit == 'G') numericPart * 1024 else numericPart
        val quotaBytes = quotaMb.toLong() * 1024L * 1024L

        return ValidatedCode(
            normalizedCode = normalized,
            quotaMb = quotaMb,
            quotaBytes = quotaBytes,
            codeHash = hashSecret(normalized),
            maskedCode = "IPF-$quotaToken-****-$providedSig"
        )
    }

    fun hashSecret(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(value.trim().toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L * 1024L -> {
                String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
            }
            safe >= 1024L * 1024L -> {
                String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
            }
            safe >= 1024L -> {
                String.format(Locale.US, "%.0f KB", safe / 1024.0)
            }
            else -> "$safe B"
        }
    }

    private fun computeSignature(quotaToken: String, salt: String): String {
        val payload = "$SECRET_PEPPER:$quotaToken:$salt"
        return hashSecret(payload).take(4).uppercase(Locale.US)
    }
}
