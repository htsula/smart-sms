package org.fossify.messages.helpers.spam

sealed class TrainingResult {
    class Success(
        val model: SpamClassifier,
        val threshold: Double,
        val spamExamples: Int,
        val hamExamples: Int,
    ) : TrainingResult()

    class NotEnoughData(val spamExamples: Int, val hamExamples: Int) : TrainingResult() {
        val spamNeeded get() = (SpamClassifier.MIN_DOCS_PER_CLASS - spamExamples).coerceAtLeast(0)
        val hamNeeded get() = (SpamClassifier.MIN_DOCS_PER_CLASS - hamExamples).coerceAtLeast(0)
    }
}

object SpamTrainer {
    private const val HELD_OUT_MODULO = 5

    /** Roughly 20% of threads, chosen by a stable hash so a thread is always on the same side of the split. */
    fun isHeldOut(threadId: Long): Boolean {
        return (SpamTokenizer.fnv1a(threadId.toString()) and Int.MAX_VALUE) % HELD_OUT_MODULO == 0
    }

    /**
     * Trains on 80% of the threads to calibrate a threshold from the held-out legitimate messages,
     * then trains the final model on everything.
     */
    fun train(examples: List<TrainingExample>): TrainingResult {
        val spamCount = examples.count { it.isSpam }
        val hamCount = examples.size - spamCount
        if (spamCount < SpamClassifier.MIN_DOCS_PER_CLASS || hamCount < SpamClassifier.MIN_DOCS_PER_CLASS) {
            return TrainingResult.NotEnoughData(spamCount, hamCount)
        }

        val probe = SpamClassifier()
        examples.filterNot { isHeldOut(it.threadId) }.forEach { probe.learn(it.text, it.isSpam) }
        val heldOutHamScores = examples
            .filter { !it.isSpam && isHeldOut(it.threadId) }
            .map { probe.score(it.text) }
        val threshold = SpamThreshold.calibrate(heldOutHamScores)

        val model = SpamClassifier()
        examples.forEach { model.learn(it.text, it.isSpam) }
        return TrainingResult.Success(model, threshold, spamCount, hamCount)
    }
}
