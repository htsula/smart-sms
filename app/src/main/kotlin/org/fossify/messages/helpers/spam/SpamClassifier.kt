package org.fossify.messages.helpers.spam

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Multinomial naive Bayes over hashed text features. Thread safe: every public operation is synchronized.
 */
class SpamClassifier {
    private val spamCounts = FloatArray(SpamTokenizer.BUCKETS)
    private val hamCounts = FloatArray(SpamTokenizer.BUCKETS)
    private var spamTotal = 0.0
    private var hamTotal = 0.0
    private var spamDocs = 0.0
    private var hamDocs = 0.0
    private var vocabulary = 0

    val spamDocuments: Int
        @Synchronized get() = spamDocs.toInt()

    val hamDocuments: Int
        @Synchronized get() = hamDocs.toInt()

    val isReady: Boolean
        @Synchronized get() = spamDocs >= MIN_DOCS_PER_CLASS && hamDocs >= MIN_DOCS_PER_CLASS

    @Synchronized
    fun learn(text: String, isSpam: Boolean, weight: Float = 1f) {
        val indices = SpamTokenizer.indices(text)
        if (indices.isEmpty()) return

        val counts = if (isSpam) spamCounts else hamCounts
        val other = if (isSpam) hamCounts else spamCounts
        for (index in indices) {
            if (counts[index] == 0f && other[index] == 0f) vocabulary++
            counts[index] += weight
        }

        if (isSpam) {
            spamTotal += indices.size * weight
            spamDocs += weight
        } else {
            hamTotal += indices.size * weight
            hamDocs += weight
        }
    }

    /**
     * Length-normalised log-odds that [text] is spam: positive leans spam, negative leans ham.
     */
    @Synchronized
    fun score(text: String): Double {
        val indices = SpamTokenizer.indices(text)
        val prior = ln((spamDocs + 1.0) / (hamDocs + 1.0))
        if (indices.isEmpty()) return prior

        val spamDenominator = spamTotal + ALPHA * vocabulary
        val hamDenominator = hamTotal + ALPHA * vocabulary
        var sum = 0.0
        var used = 0
        for (index in indices) {
            val spam = spamCounts[index]
            val ham = hamCounts[index]
            // features never seen in training carry no information
            if (spam == 0f && ham == 0f) continue
            sum += ln((spam + ALPHA) / spamDenominator) - ln((ham + ALPHA) / hamDenominator)
            used++
        }
        return if (used == 0) prior else sum / sqrt(used.toDouble()) + prior
    }

    @Synchronized
    fun writeTo(output: OutputStream) {
        val out = DataOutputStream(output.buffered())
        out.writeInt(MAGIC)
        out.writeInt(VERSION)
        out.writeInt(SpamTokenizer.BUCKETS)
        out.writeDouble(spamDocs)
        out.writeDouble(hamDocs)
        var nonZero = 0
        for (i in 0 until SpamTokenizer.BUCKETS) {
            if (spamCounts[i] != 0f || hamCounts[i] != 0f) nonZero++
        }
        out.writeInt(nonZero)
        for (i in 0 until SpamTokenizer.BUCKETS) {
            if (spamCounts[i] != 0f || hamCounts[i] != 0f) {
                out.writeInt(i)
                out.writeFloat(spamCounts[i])
                out.writeFloat(hamCounts[i])
            }
        }
        out.flush()
    }

    companion object {
        const val MIN_DOCS_PER_CLASS = 20
        private const val ALPHA = 1.0
        private const val MAGIC = 0x534D5342 // "SMSB"
        private const val VERSION = 1

        private fun ensureFormat(valid: Boolean, message: String) {
            if (!valid) throw IOException(message)
        }

        @Throws(IOException::class)
        fun readFrom(input: InputStream): SpamClassifier {
            val stream = DataInputStream(input.buffered())
            ensureFormat(stream.readInt() == MAGIC, "Not a spam model")
            val version = stream.readInt()
            ensureFormat(version == VERSION, "Unsupported spam model version $version")
            ensureFormat(stream.readInt() == SpamTokenizer.BUCKETS, "Bucket count mismatch")

            val model = SpamClassifier()
            model.spamDocs = stream.readDouble()
            model.hamDocs = stream.readDouble()
            val entries = stream.readInt()
            ensureFormat(entries in 0..SpamTokenizer.BUCKETS, "Corrupt spam model")
            repeat(entries) {
                val index = stream.readInt()
                ensureFormat(index in 0 until SpamTokenizer.BUCKETS, "Corrupt spam model")
                val spam = stream.readFloat()
                val ham = stream.readFloat()
                model.spamCounts[index] = spam
                model.hamCounts[index] = ham
                model.spamTotal += spam
                model.hamTotal += ham
                model.vocabulary++
            }
            return model
        }
    }
}
