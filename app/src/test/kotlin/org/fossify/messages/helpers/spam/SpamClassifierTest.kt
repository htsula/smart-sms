package org.fossify.messages.helpers.spam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

class SpamClassifierTest {
    private val spamTexts = (1..30).map { i ->
        val offer = listOf("a free gift card", "a cash prize", "a free cruise", "a bonus reward")[i % 4]
        "Congratulations! You have won $offer worth \$${i * 100}. " +
            "Claim now at http://bit.ly/win$i or reply STOP to unsubscribe"
    }

    private val hamTexts = (1..30).map { i ->
        val place = listOf("the clinic", "the dentist", "the garage", "the school")[i % 4]
        "Hi, your appointment at $place is confirmed for tomorrow at $i:30 pm. See you then, thanks for booking with us"
    }

    private fun trained(): SpamClassifier {
        val model = SpamClassifier()
        spamTexts.forEach { model.learn(it, true) }
        hamTexts.forEach { model.learn(it, false) }
        return model
    }

    @Test
    fun isReadyNeedsTwentyOfEachClass() {
        val model = SpamClassifier()
        assertFalse(model.isReady)
        repeat(20) { model.learn("spam number $it free prize", true) }
        assertFalse(model.isReady)
        repeat(19) { model.learn("ham number $it see you soon", false) }
        assertFalse(model.isReady)
        model.learn("one more ham", false)
        assertTrue(model.isReady)
        assertEquals(20, model.spamDocuments)
        assertEquals(20, model.hamDocuments)
    }

    @Test
    fun separatesSpamFromHamOnUnseenMessages() {
        val model = trained()
        val spamScore = model.score("Congratulations, you won a free cash prize! Claim at http://bit.ly/zzz9 now")
        val hamScore = model.score("Hi, your appointment at the clinic is confirmed for tomorrow, thanks for booking")
        assertTrue("spam score $spamScore", spamScore > 2.0)
        assertTrue("ham score $hamScore", hamScore < -2.0)
        assertTrue(spamScore > hamScore)
    }

    @Test
    fun scoreIsComparableAcrossMessageLengths() {
        val model = trained()
        val short = model.score("You won a free prize, claim now")
        val long = model.score("You won a free prize, claim now. ".repeat(10))
        assertTrue(short > 0 && long > 0)
        assertTrue(long / short < 6.0)
    }

    @Test
    fun serializationRoundTripGivesIdenticalScores() {
        val model = trained()
        val out = ByteArrayOutputStream()
        model.writeTo(out)
        val restored = SpamClassifier.readFrom(ByteArrayInputStream(out.toByteArray()))

        assertEquals(model.spamDocuments, restored.spamDocuments)
        assertEquals(model.hamDocuments, restored.hamDocuments)
        assertEquals(model.isReady, restored.isReady)
        val probes = listOf(
            "Congratulations, you won a free cruise",
            "Your appointment is confirmed for tomorrow",
            "something completely different with 12345 numbers",
            ""
        )
        probes.forEach { assertEquals(model.score(it), restored.score(it), 0.0) }
    }

    @Test
    fun learnedWeightScalesTheEvidence() {
        val light = SpamClassifier()
        val heavy = SpamClassifier()
        light.learn("claim your prize", true, 1f)
        heavy.learn("claim your prize", true, 5f)
        light.learn("see you at lunch", false)
        heavy.learn("see you at lunch", false)
        assertTrue(heavy.score("claim your prize") > light.score("claim your prize"))
    }

    @Test(expected = IOException::class)
    fun rejectsForeignData() {
        SpamClassifier.readFrom(ByteArrayInputStream(ByteArray(64) { 7 }))
    }

    @Test(expected = IOException::class)
    fun rejectsUnknownVersion() {
        val out = ByteArrayOutputStream()
        trained().writeTo(out)
        val bytes = out.toByteArray()
        bytes[7] = 99 // low byte of the version int
        SpamClassifier.readFrom(ByteArrayInputStream(bytes))
    }
}
