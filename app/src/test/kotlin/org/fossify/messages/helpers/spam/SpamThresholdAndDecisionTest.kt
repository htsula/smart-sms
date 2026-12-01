package org.fossify.messages.helpers.spam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SpamThresholdAndDecisionTest {
    @Test
    fun fewerThanFiftyHeldOutHamUsesDefault() {
        assertEquals(SpamThreshold.DEFAULT_THRESHOLD, SpamThreshold.calibrate(emptyList()), 0.0)
        assertEquals(SpamThreshold.DEFAULT_THRESHOLD, SpamThreshold.calibrate(List(49) { 10.0 }), 0.0)
    }

    @Test
    fun usesNinetyNinePointFivePercentile() {
        // 1000 scores 0..999: the 99.5th percentile (nearest rank) is the 995th value
        val scores = (0 until 1000).map { it.toDouble() }.shuffled()
        assertEquals(994.0, SpamThreshold.calibrate(scores), 0.0)
    }

    @Test
    fun neverGoesBelowMinimum() {
        val scores = List(200) { -5.0 - it }
        assertEquals(SpamThreshold.DEFAULT_MIN_THRESHOLD, SpamThreshold.calibrate(scores), 0.0)
    }

    private fun decide(
        enabled: Boolean = true,
        ready: Boolean = true,
        status: Boolean? = null,
        outgoing: Boolean = false,
        contact: Boolean = false,
        otp: Boolean = false,
        score: Double = 10.0,
        threshold: Double = 5.0,
    ) = decideSpam(enabled, ready, status, outgoing, contact, otp, threshold) { score }

    @Test
    fun flagsHighScoringStrangers() {
        assertEquals(SpamDecision.AUTO_SPAM, decide())
        assertEquals(SpamDecision.AUTO_SPAM, decide(score = 5.0))
        assertEquals(SpamDecision.ALLOW, decide(score = 4.99))
    }

    @Test
    fun existingLabelsWin() {
        assertEquals(SpamDecision.SUPPRESS, decide(status = true, enabled = false, ready = false, contact = true))
        assertEquals(SpamDecision.ALLOW, decide(status = false))
    }

    @Test
    fun exemptionsAreNeverFiltered() {
        assertEquals(SpamDecision.ALLOW, decide(enabled = false))
        assertEquals(SpamDecision.ALLOW, decide(ready = false))
        assertEquals(SpamDecision.ALLOW, decide(outgoing = true))
        assertEquals(SpamDecision.ALLOW, decide(contact = true))
        assertEquals(SpamDecision.ALLOW, decide(otp = true))
    }

    @Test
    fun scoreIsOnlyComputedWhenNeeded() {
        var calls = 0
        decideSpam(true, true, null, hasOutgoing = false, isContact = false, hasOtp = true, threshold = 1.0) {
            calls++
            99.0
        }
        decideSpam(true, true, true, false, false, false, 1.0) {
            calls++
            99.0
        }
        assertEquals(0, calls)
        assertFalse(decide(otp = true) == SpamDecision.AUTO_SPAM)
    }
}
