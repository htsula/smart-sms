package org.fossify.messages.helpers.spam

enum class SpamDecision {
    /** Deliver normally. */
    ALLOW,

    /** The thread is already in the Spam folder: store the message, but stay silent. */
    SUPPRESS,

    /** The classifier flagged a new thread: move it to the Spam folder and stay silent. */
    AUTO_SPAM
}

/**
 * Runtime decision for an incoming SMS. [spamStatus] is null when the thread has no label,
 * otherwise the stored is_spam flag.
 * [score] is evaluated lazily and only when every cheaper check passes.
 */
@Suppress("LongParameterList")
fun decideSpam(
    filterEnabled: Boolean,
    modelReady: Boolean,
    spamStatus: Boolean?,
    hasOutgoing: Boolean,
    isContact: Boolean,
    hasOtp: Boolean,
    threshold: Double,
    score: () -> Double,
): SpamDecision {
    return when {
        spamStatus == true -> SpamDecision.SUPPRESS
        spamStatus == false -> SpamDecision.ALLOW
        !filterEnabled || !modelReady -> SpamDecision.ALLOW
        hasOutgoing || isContact || hasOtp -> SpamDecision.ALLOW
        score() >= threshold -> SpamDecision.AUTO_SPAM
        else -> SpamDecision.ALLOW
    }
}
