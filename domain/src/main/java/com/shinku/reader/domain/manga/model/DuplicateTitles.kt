package com.shinku.reader.domain.manga.model

import java.text.Normalizer
import java.util.Locale

object DuplicateTitles {

    data class Key(
        val tokens: List<String>,
        val authorTokens: Set<String>,
    ) {
        val isEmpty: Boolean
            get() = tokens.isEmpty()
    }

    private val bracketedSectionRegex = Regex("""\[[^\]]*]|\([^)]*\)|【[^】]*】""")
    private val bracketCharsRegex = Regex("""[\[\]()【】]""")
    private val diacriticsRegex = Regex("\\p{M}+")
    private val nonWordRegex = Regex("[^\\p{L}\\p{Nd}]+")
    private val digitsOnlyRegex = Regex("^\\d+$")
    private val volumePrefixWithDigitsRegex = Regex("^(?:v|vol|volume|tomo|t)\\d+$")
    private val volumeKeywords = setOf("v", "vol", "volume", "tomo", "t")

    fun normalizeTokens(title: String): List<String> {
        val stripped = bracketedSectionRegex.replace(title, " ").let { candidate ->
            if (candidate.isBlank()) {
                bracketCharsRegex.replace(title, " ")
            } else {
                candidate
            }
        }
        val normalized = normalizeText(stripped)
        if (normalized.isBlank()) return emptyList()

        val tokens = nonWordRegex.split(normalized)
            .filterTo(mutableListOf()) { it.isNotEmpty() }

        while (tokens.size > 1) {
            val last = tokens.last()
            when {
                tokens.size > 2 &&
                    digitsOnlyRegex.matches(last) &&
                    tokens[tokens.lastIndex - 1] in volumeKeywords -> {
                    tokens.removeAt(tokens.lastIndex)
                    tokens.removeAt(tokens.lastIndex)
                }
                volumePrefixWithDigitsRegex.matches(last) -> {
                    tokens.removeAt(tokens.lastIndex)
                }
                digitsOnlyRegex.matches(last) -> {
                    tokens.removeAt(tokens.lastIndex)
                }
                else -> break
            }
        }
        return tokens
    }

    fun normalizeAuthorTokens(author: String?): Set<String> {
        if (author.isNullOrBlank()) return emptySet()
        val normalized = normalizeText(author)
        if (normalized.isBlank()) return emptySet()

        val tokens = nonWordRegex.split(normalized).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptySet()

        val nonInitials = tokens.filterNot { it.length == 1 && it[0] in 'a'..'z' }
        return (if (nonInitials.isNotEmpty()) nonInitials else tokens).toSet()
    }

    fun keyOf(title: String, author: String? = null): Key {
        return Key(
            tokens = normalizeTokens(title),
            authorTokens = normalizeAuthorTokens(author),
        )
    }

    fun areDuplicates(first: Key, second: Key): Boolean {
        if (first.isEmpty || second.isEmpty || first.tokens != second.tokens) {
            return false
        }
        if (first.authorTokens.isEmpty() || second.authorTokens.isEmpty()) {
            return true
        }
        return first.authorTokens.any { it in second.authorTokens }
    }

    fun matches(
        target: Key,
        candidateTitle: String,
        candidateAuthor: String? = null,
    ): Boolean {
        if (target.isEmpty) return false
        if (normalizeTokens(candidateTitle) != target.tokens) return false
        if (target.authorTokens.isEmpty()) return true
        val candidateAuthorTokens = normalizeAuthorTokens(candidateAuthor)
        if (candidateAuthorTokens.isEmpty()) return true
        return target.authorTokens.any { it in candidateAuthorTokens }
    }

    fun areDuplicates(
        titleA: String,
        authorA: String? = null,
        titleB: String,
        authorB: String? = null,
    ): Boolean {
        return areDuplicates(keyOf(titleA, authorA), keyOf(titleB, authorB))
    }

    private fun normalizeText(value: String): String {
        val decomposed = Normalizer.normalize(value, Normalizer.Form.NFKD)
        return diacriticsRegex.replace(decomposed, "").lowercase(Locale.ROOT)
    }
}
