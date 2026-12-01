package org.fossify.messages.helpers.spam

import org.fossify.messages.helpers.extractOtp

/** One row of the telephony SMS table, reduced to what the spam filter needs. */
data class SmsRecord(
    val id: Long,
    val threadId: Long,
    val address: String,
    val body: String,
    val date: Long,
    val type: Int,
) {
    val isIncoming get() = type == TYPE_INBOX
    val isOutgoing get() = type in OUTGOING_TYPES

    companion object {
        const val TYPE_INBOX = 1
        val OUTGOING_TYPES = setOf(2, 4, 5, 6)
    }
}

data class TrainingExample(val threadId: Long, val text: String, val isSpam: Boolean)

/** A thread waiting for a spam / not-spam label. [messages] holds incoming messages, newest first. */
data class CandidateThread(val threadId: Long, val address: String, val messages: List<SmsRecord>)

object SpamData {
    /** Codes are exempt from the filter, so they never take part in training either. */
    fun isTrainable(body: String): Boolean = body.isNotBlank() && extractOtp(body) == null

    private fun hasSavedContact(rows: List<SmsRecord>, isContact: (String) -> Boolean): Boolean {
        return rows.map { it.address }.distinct().any { it.isNotBlank() && isContact(it) }
    }

    /**
     * Threads that still need a label: no label yet, nobody in them is a saved contact, and the user never replied.
     * [extraOutgoingThreads] lets callers add threads known to contain outgoing messages outside the SMS table (MMS).
     */
    fun findCandidates(
        records: List<SmsRecord>,
        labels: Map<Long, Boolean>,
        isContact: (String) -> Boolean,
        extraOutgoingThreads: Set<Long> = emptySet(),
    ): List<CandidateThread> {
        return records.groupBy { it.threadId }
            .filter { (threadId, rows) ->
                threadId !in labels && threadId !in extraOutgoingThreads && rows.none { it.isOutgoing }
            }
            .mapNotNull { (threadId, rows) ->
                val incoming = rows.filter { it.isIncoming && it.body.isNotBlank() }.sortedByDescending { it.date }
                if (incoming.isEmpty() || hasSavedContact(rows, isContact)) {
                    null
                } else {
                    CandidateThread(threadId, incoming.first().address, incoming)
                }
            }
    }

    /**
     * Builds the labelled set for a fresh training run:
     *  - spam: incoming messages of threads labelled spam;
     *  - ham: incoming messages of threads labelled not spam, plus the opening messages (before the first reply)
     *    of unlabelled non-contact threads the user replied to.
     * Blank messages and one-time codes are skipped, and each class is de-duplicated by normalised text.
     */
    fun buildTrainingExamples(
        records: List<SmsRecord>,
        labels: Map<Long, Boolean>,
        isContact: (String) -> Boolean,
        extraOutgoingThreads: Set<Long> = emptySet(),
    ): List<TrainingExample> {
        val seenSpam = HashSet<String>()
        val seenHam = HashSet<String>()
        val examples = ArrayList<TrainingExample>()

        fun add(threadId: Long, body: String, isSpam: Boolean) {
            val seen = if (isSpam) seenSpam else seenHam
            if (isTrainable(body) && seen.add(SpamTokenizer.normalize(body))) {
                examples.add(TrainingExample(threadId, body, isSpam))
            }
        }

        for ((threadId, rows) in records.groupBy { it.threadId }) {
            val label = labels[threadId]
            val incoming = if (label != null) {
                rows.filter { it.isIncoming }
            } else {
                openingMessages(threadId, rows, isContact, extraOutgoingThreads)
            }
            incoming.forEach { add(threadId, it.body, label ?: false) }
        }
        return examples
    }

    /** Messages that arrived before the user's first reply in an unlabelled, non-contact thread. */
    private fun openingMessages(
        threadId: Long,
        rows: List<SmsRecord>,
        isContact: (String) -> Boolean,
        extraOutgoingThreads: Set<Long>,
    ): List<SmsRecord> {
        val firstOutgoing = rows.filter { it.isOutgoing }.minOfOrNull { it.date }
        val replied = firstOutgoing != null || threadId in extraOutgoingThreads
        if (!replied || hasSavedContact(rows, isContact)) return emptyList()
        val cutoff = firstOutgoing ?: Long.MAX_VALUE
        return rows.filter { it.isIncoming && it.date < cutoff }
    }
}
