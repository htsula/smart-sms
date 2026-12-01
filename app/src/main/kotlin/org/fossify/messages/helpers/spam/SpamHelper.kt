package org.fossify.messages.helpers.spam

import android.content.Context
import android.provider.Telephony.Mms
import android.provider.Telephony.Sms
import org.fossify.commons.extensions.getIntValue
import org.fossify.commons.extensions.getLongValue
import org.fossify.commons.extensions.getMyContactsCursor
import org.fossify.commons.extensions.getStringValueOrNull
import org.fossify.commons.extensions.queryCursor
import org.fossify.commons.helpers.ContactLookupResult
import org.fossify.commons.helpers.MyContactsContentProvider
import org.fossify.commons.helpers.SimpleContactsHelper
import org.fossify.messages.extensions.spamStatusDB
import org.fossify.messages.models.SpamStatus

private const val LABEL_PREVIEW_MESSAGES = 10

/** Everything needed to find label candidates or build a training set, loaded once per pass. */
class SpamSnapshot(
    val records: List<SmsRecord>,
    val labels: Map<Long, Boolean>,
    val extraOutgoingThreads: Set<Long>,
    val isContact: (String) -> Boolean,
) {
    fun candidates() = SpamData.findCandidates(records, labels, isContact, extraOutgoingThreads)

    fun trainingExamples() = SpamData.buildTrainingExamples(records, labels, isContact, extraOutgoingThreads)
}

fun Context.loadSpamSnapshot(): SpamSnapshot {
    val records = loadAllSms()
    val labels = spamStatusDB.getAll().associate { it.threadId to it.isSpam }
    val extraOutgoing = loadMmsOutgoingThreadIds()

    val helper = SimpleContactsHelper(this)
    val privateContacts = getMyContactsCursor(favoritesOnly = false, withPhoneNumbersOnly = true).use {
        MyContactsContentProvider.getSimpleContacts(this, it)
    }
    val cache = HashMap<String, Boolean>()
    val isContact = { address: String ->
        cache.getOrPut(address) {
            // anything but a definite "not found" counts as a contact, so uncertain senders are never filtered
            helper.existsSync(address, null) != ContactLookupResult.NotFound ||
                privateContacts.any { it.doesHavePhoneNumber(address) }
        }
    }
    return SpamSnapshot(records, labels, extraOutgoing, isContact)
}

fun Context.loadAllSms(): List<SmsRecord> {
    val projection = arrayOf(Sms._ID, Sms.THREAD_ID, Sms.ADDRESS, Sms.BODY, Sms.DATE, Sms.TYPE)
    val records = ArrayList<SmsRecord>()
    try {
        queryCursor(uri = Sms.CONTENT_URI, projection = projection) { cursor ->
            records.add(
                SmsRecord(
                    id = cursor.getLongValue(Sms._ID),
                    threadId = cursor.getLongValue(Sms.THREAD_ID),
                    address = cursor.getStringValueOrNull(Sms.ADDRESS).orEmpty(),
                    body = cursor.getStringValueOrNull(Sms.BODY).orEmpty(),
                    date = cursor.getLongValue(Sms.DATE),
                    type = cursor.getIntValue(Sms.TYPE),
                )
            )
        }
    } catch (_: Exception) {
    }
    return records
}

private fun Context.loadMmsOutgoingThreadIds(): Set<Long> {
    val threads = HashSet<Long>()
    try {
        queryCursor(
            uri = Mms.CONTENT_URI,
            projection = arrayOf(Mms.THREAD_ID),
            selection = "${Mms.MESSAGE_BOX} IN (${Mms.MESSAGE_BOX_SENT}, ${Mms.MESSAGE_BOX_OUTBOX})"
        ) { cursor ->
            threads.add(cursor.getLongValue(Mms.THREAD_ID))
        }
    } catch (_: Exception) {
    }
    return threads
}

/** True when the user has ever sent (or tried to send) something in this thread. */
fun Context.threadHasOutgoing(threadId: Long): Boolean {
    val types = SmsRecord.OUTGOING_TYPES.joinToString(",")
    val sms = try {
        contentResolver.query(
            Sms.CONTENT_URI,
            arrayOf(Sms._ID),
            "${Sms.THREAD_ID} = ? AND ${Sms.TYPE} IN ($types)",
            arrayOf(threadId.toString()),
            null
        )?.use { it.count > 0 } ?: false
    } catch (_: Exception) {
        false
    }
    if (sms) return true

    return try {
        contentResolver.query(
            Mms.CONTENT_URI,
            arrayOf(Mms._ID),
            "${Mms.THREAD_ID} = ? AND ${Mms.MESSAGE_BOX} IN (${Mms.MESSAGE_BOX_SENT}, ${Mms.MESSAGE_BOX_OUTBOX})",
            arrayOf(threadId.toString()),
            null
        )?.use { it.count > 0 } ?: false
    } catch (_: Exception) {
        false
    }
}

/** Incoming SMS bodies of a thread, optionally only those after the user's last reply. Blanks and codes are dropped. */
fun Context.getTrainableIncomingBodies(threadId: Long, sinceLastOutgoing: Boolean): List<String> {
    val rows = loadThreadSms(threadId)
    val cutoff = if (sinceLastOutgoing) rows.filter { it.isOutgoing }.maxOfOrNull { it.date } ?: 0L else 0L
    return rows.filter { it.isIncoming && it.date > cutoff && SpamData.isTrainable(it.body) }.map { it.body }
}

private fun Context.loadThreadSms(threadId: Long): List<SmsRecord> {
    val rows = ArrayList<SmsRecord>()
    try {
        queryCursor(
            uri = Sms.CONTENT_URI,
            projection = arrayOf(Sms._ID, Sms.THREAD_ID, Sms.ADDRESS, Sms.BODY, Sms.DATE, Sms.TYPE),
            selection = "${Sms.THREAD_ID} = ?",
            selectionArgs = arrayOf(threadId.toString())
        ) { cursor ->
            rows.add(
                SmsRecord(
                    id = cursor.getLongValue(Sms._ID),
                    threadId = threadId,
                    address = cursor.getStringValueOrNull(Sms.ADDRESS).orEmpty(),
                    body = cursor.getStringValueOrNull(Sms.BODY).orEmpty(),
                    date = cursor.getLongValue(Sms.DATE),
                    type = cursor.getIntValue(Sms.TYPE),
                )
            )
        }
    } catch (_: Exception) {
    }
    return rows
}

fun Context.setThreadSpamStatus(threadId: Long, isSpam: Boolean) {
    spamStatusDB.insertOrUpdate(SpamStatus(threadId, isSpam, System.currentTimeMillis()))
}

/** Feeds a thread's incoming messages to the live model and saves it. */
fun Context.learnThread(threadId: Long, isSpam: Boolean, sinceLastOutgoing: Boolean) {
    val bodies = getTrainableIncomingBodies(threadId, sinceLastOutgoing)
    if (bodies.isEmpty()) return
    SpamModelStore.update(this) { model -> bodies.forEach { model.learn(it, isSpam) } }
}

/** Likeliest spam first: by model score when a model exists, else by a simple heuristic. */
fun Context.sortCandidatesForLabelling(candidates: List<CandidateThread>): List<CandidateThread> {
    val model = SpamModelStore.getReadyModel(this)
    val scored = candidates.map { thread ->
        val texts = thread.messages.take(LABEL_PREVIEW_MESSAGES).map { it.body }
        val score = if (model != null) {
            texts.maxOf { model.score(it) }
        } else {
            texts.maxOf { SpamHeuristic.score(it) }.toDouble()
        }
        thread to score
    }
    return scored.sortedWith(compareByDescending<Pair<CandidateThread, Double>> { it.second }
        .thenByDescending { it.first.messages.first().date }).map { it.first }
}
