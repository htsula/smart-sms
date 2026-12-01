package org.fossify.messages.helpers.spam

import java.util.Locale

/** Cheap rule-of-thumb spamminess, used only to order the labelling queue before a model exists. */
object SpamHeuristic {
    private val linkRegex = Regex(
        "https?://|www\\.|\\b[a-z0-9-]+\\.(com|net|org|info|xyz|top|club|online|site|link)\\b"
    )
    private val shortenerRegex = Regex(
        "\\b(bit\\.ly|tinyurl\\.com|t\\.co|goo\\.gl|ow\\.ly|is\\.gd|cutt\\.ly|rb\\.gy|tiny\\.cc)\\b"
    )
    private val moneyRegex = Regex("[\\$€£]\\s?\\d|\\d\\s?(usd|dollars)\\b")
    private val pitchRegex = Regex(
        "\\b(free|winner|won|claim|offer|urgent|congratulations|reply stop|unsubscribe|limited time|act now)\\b"
    )

    private const val LINK_POINTS = 2
    private const val SHORTENER_POINTS = 3
    private const val MONEY_POINTS = 2
    private const val PITCH_POINTS = 1
    private const val MAX_PITCH_MATCHES = 2

    fun score(text: String): Int {
        val lower = text.lowercase(Locale.ROOT)
        var points = 0
        if (linkRegex.containsMatchIn(lower)) points += LINK_POINTS
        if (shortenerRegex.containsMatchIn(lower)) points += SHORTENER_POINTS
        if (moneyRegex.containsMatchIn(lower)) points += MONEY_POINTS
        points += pitchRegex.findAll(lower).count().coerceAtMost(MAX_PITCH_MATCHES) * PITCH_POINTS
        return points
    }
}
