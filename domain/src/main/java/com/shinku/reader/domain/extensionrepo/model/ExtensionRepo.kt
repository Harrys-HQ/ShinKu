package com.shinku.reader.domain.extensionrepo.model

private val sha256Hex = Regex("[0-9a-f]{64}")
private val sha256HexWithSeparators = Regex("(?:[0-9a-f]{2}:){31}[0-9a-f]{2}")
private val legacyPlaceholder = Regex("NOFINGERPRINT-[1-9][0-9]*")

val ExtensionRepo.hasPendingSigningKey: Boolean
    get() = legacyPlaceholder.matches(signingKeyFingerprint)

fun normalizeSigningKeyFingerprint(value: String): String? {
    val fingerprint = value.trim().lowercase()
    return when {
        sha256Hex.matches(fingerprint) -> fingerprint
        sha256HexWithSeparators.matches(fingerprint) -> fingerprint.replace(":", "")
        else -> null
    }
}

data class ExtensionRepo(
    val baseUrl: String,
    val name: String,
    val shortName: String?,
    val website: String,
    val signingKeyFingerprint: String,
)
