package org.fossify.messages.helpers.spam

import java.util.Locale

/**
 * Turns a message into hashed feature indices for [SpamClassifier]. Pure Kotlin, deterministic across runs.
 */
object SpamTokenizer {
    const val BUCKET_BITS = 18
    const val BUCKETS = 1 shl BUCKET_BITS

    private const val FNV_OFFSET_BASIS = -0x7ee3623b // 2166136261 as a signed 32-bit int
    private const val FNV_PRIME = 16777619
    private const val BYTE_MASK = 0xff
    private const val MIN_NGRAM = 3
    private const val MAX_NGRAM = 5

    private val urlRegex = Regex(
        "(?:https?://|www\\.)[^\\s/?#]+[^\\s]*|" +
            "(?<![\\p{L}\\p{N}@.])(?:[a-z0-9-]+\\.)+[a-z]{2,}(?:/[^\\s]*)?(?![\\p{L}\\p{N}])"
    )
    private val hostRegex = Regex("^(?:https?://)?(?:www\\.)?([^/?#:\\s]+)")
    private val tokenRegex = Regex("[\\p{L}\\p{N}]+|[\\$€£%!]")
    private val digitsRegex = Regex("\\p{N}+")
    private val whitespaceRegex = Regex("\\s+")

    /** FNV-1a, 32 bit, over the UTF-8 bytes of [value]. */
    fun fnv1a(value: String): Int {
        var hash = FNV_OFFSET_BASIS
        for (byte in value.toByteArray(Charsets.UTF_8)) {
            hash = (hash xor (byte.toInt() and BYTE_MASK)) * FNV_PRIME
        }
        return hash
    }

    fun bucketOf(feature: String): Int = fnv1a(feature) and (BUCKETS - 1)

    /** Lowercased text with digit runs collapsed to "0" and whitespace squeezed. Used for de-duplication. */
    fun normalize(text: String): String {
        return digitsRegex.replace(text.lowercase(Locale.ROOT), "0")
            .replace(whitespaceRegex, " ")
            .trim()
    }

    fun features(text: String): List<String> {
        val lower = text.lowercase(Locale.ROOT)
        val features = ArrayList<String>()

        val withoutUrls = urlRegex.replace(lower) { match ->
            val host = hostRegex.find(match.value)?.groupValues?.get(1).orEmpty().trimEnd('.')
            if (host.isNotEmpty()) {
                features.add("dom:" + digitsRegex.replace(host, "0"))
            }
            features.add("url")
            " "
        }

        val words = tokenRegex.findAll(withoutUrls)
            .map { digitsRegex.replace(it.value, "0") }
            .toList()

        for (i in words.indices) {
            val word = words[i]
            features.add("w:$word")
            if (i + 1 < words.size) {
                features.add("b:$word ${words[i + 1]}")
            }
            if (word.length >= 2 && word[0].isLetterOrDigit()) {
                addCharNgrams(features, "<$word>")
            }
        }
        return features
    }

    fun indices(text: String): IntArray {
        val features = features(text)
        return IntArray(features.size) { bucketOf(features[it]) }
    }

    private fun addCharNgrams(out: MutableList<String>, padded: String) {
        for (n in MIN_NGRAM..MAX_NGRAM) {
            if (padded.length < n) break
            for (start in 0..padded.length - n) {
                out.add("c:" + padded.substring(start, start + n))
            }
        }
    }
}
