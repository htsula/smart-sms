package org.fossify.messages.helpers.spam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpamDataTest {
    private var nextId = 1L
    private fun sms(thread: Long, address: String, body: String, date: Long, type: Int) =
        SmsRecord(nextId++, thread, address, body, date, type)

    private fun incoming(thread: Long, body: String, date: Long, address: String = "+1$thread") =
        sms(thread, address, body, date, 1)

    private fun sent(thread: Long, body: String, date: Long, address: String = "+1$thread") =
        sms(thread, address, body, date, 2)

    private val noContacts = { _: String -> false }

    @Test
    fun candidatesExcludeContactsRepliesAndLabelled() {
        val records = listOf(
            incoming(1, "Win a prize", 10),
            incoming(2, "Hello from a friend", 10, address = "+friend"),
            incoming(3, "Your parcel", 10), sent(3, "thanks", 20),
            incoming(4, "Already labelled", 10),
            incoming(5, "Reply sent via MMS", 10),
            incoming(6, "newest", 30), incoming(6, "older", 20),
        )
        val candidates = SpamData.findCandidates(
            records = records,
            labels = mapOf(4L to false),
            isContact = { it == "+friend" },
            extraOutgoingThreads = setOf(5L)
        )
        assertEquals(setOf(1L, 6L), candidates.map { it.threadId }.toSet())
        val six = candidates.first { it.threadId == 6L }
        assertEquals(listOf("newest", "older"), six.messages.map { it.body })
        assertEquals("+16", six.address)
    }

    @Test
    fun failedAndQueuedMessagesCountAsOutgoing() {
        val records = listOf(
            incoming(1, "hi", 10), sms(1, "+11", "reply", 20, 5),
            incoming(2, "hi", 10), sms(2, "+12", "x", 20, 6),
        )
        assertTrue(SpamData.findCandidates(records, emptyMap(), noContacts).isEmpty())
    }

    @Test
    fun trainingUsesOpeningMessagesAsHam() {
        val records = listOf(
            incoming(1, "Opening message one", 10), incoming(1, "Opening message two", 15),
            sent(1, "ok", 20), incoming(1, "Later message after reply", 30),
            incoming(2, "Never replied", 10),
        )
        val examples = SpamData.buildTrainingExamples(records, emptyMap(), noContacts)
        assertEquals(listOf("Opening message one", "Opening message two"), examples.map { it.text })
        assertTrue(examples.none { it.isSpam })
    }

    @Test
    fun trainingUsesLabelsForBothClasses() {
        val records = listOf(
            incoming(1, "Cheap loans now", 10), sent(1, "stop", 20), incoming(1, "More loans", 30),
            incoming(2, "Your bank statement is ready", 10),
        )
        val examples = SpamData.buildTrainingExamples(records, mapOf(1L to true, 2L to false), noContacts)
        assertEquals(setOf("Cheap loans now", "More loans"), examples.filter { it.isSpam }.map { it.text }.toSet())
        assertEquals(listOf("Your bank statement is ready"), examples.filterNot { it.isSpam }.map { it.text })
    }

    @Test
    fun contactThreadsWithoutLabelAreNotTrainingData() {
        val records = listOf(incoming(1, "Dinner tonight?", 10, "+friend"), sent(1, "sure", 20, "+friend"))
        assertTrue(SpamData.buildTrainingExamples(records, emptyMap(), { it == "+friend" }).isEmpty())
    }

    @Test
    fun otpsBlanksAndDuplicatesAreSkipped() {
        val records = listOf(
            incoming(1, "Your verification code is 482913", 10),
            incoming(1, "   ", 11),
            incoming(1, "Great deal 10% off", 12),
            incoming(1, "GREAT deal 55% off", 13),
            incoming(2, "Great deal 10% off", 14),
        )
        val examples = SpamData.buildTrainingExamples(records, mapOf(1L to true, 2L to false), noContacts)
        assertEquals(1, examples.count { it.isSpam })
        assertEquals(1, examples.count { !it.isSpam })
        assertFalse(examples.any { it.text.contains("482913") })
    }

    @Test
    fun heldOutSplitIsStableAndRoughlyTwentyPercent() {
        val held = (1L..5000L).count { SpamTrainer.isHeldOut(it) }
        assertTrue("held out $held", held in 800..1200)
        assertEquals(SpamTrainer.isHeldOut(42), SpamTrainer.isHeldOut(42))
    }

    @Test
    fun trainerRequiresTwentyOfEachClass() {
        val spam = (1..25).map { TrainingExample(it.toLong(), "free prize number $it claim now", true) }
        val ham = (1..19).map { TrainingExample(100L + it, "see you at lunch number $it", false) }
        val result = SpamTrainer.train(spam + ham)
        assertTrue(result is TrainingResult.NotEnoughData)
        result as TrainingResult.NotEnoughData
        assertEquals(25, result.spamExamples)
        assertEquals(19, result.hamExamples)
        assertEquals(0, result.spamNeeded)
        assertEquals(1, result.hamNeeded)
    }

    @Test
    fun trainerProducesWorkingModelAndDefaultThresholdForSmallSets() {
        val spam = (1..30).map { TrainingExample(it.toLong(), "free prize $it claim now at http://bit.ly/a$it", true) }
        val ham = (1..30).map { TrainingExample(100L + it, "see you at lunch, bring the report $it", false) }
        val result = SpamTrainer.train(spam + ham) as TrainingResult.Success
        assertEquals(30, result.spamExamples)
        assertEquals(30, result.hamExamples)
        assertTrue(result.model.isReady)
        assertEquals(SpamThreshold.DEFAULT_THRESHOLD, result.threshold, 0.0)
        assertTrue(result.model.score("free prize, claim now") > result.model.score("see you at lunch"))
    }
}
