package org.fossify.messages.helpers.spam

import android.content.Context
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Keeps one process-wide [SpamClassifier] and persists it to filesDir/spam_model.bin. */
object SpamModelStore {
    private const val FILE_NAME = "spam_model.bin"
    private val lock = Any()
    private var cached: SpamClassifier? = null

    fun get(context: Context): SpamClassifier = synchronized(lock) {
        cached ?: (load(context) ?: SpamClassifier()).also { cached = it }
    }

    /** The model only if it has seen enough examples to be trusted. */
    fun getReadyModel(context: Context): SpamClassifier? = get(context).takeIf { it.isReady }

    /** Learns and persists in one step so concurrent receivers cannot interleave half-saved states. */
    fun update(context: Context, block: (SpamClassifier) -> Unit) = synchronized(lock) {
        val model = get(context)
        block(model)
        save(context, model)
    }

    fun replace(context: Context, model: SpamClassifier) = synchronized(lock) {
        save(context, model)
        cached = model
    }

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE_NAME)

    private fun load(context: Context): SpamClassifier? {
        val file = file(context)
        if (!file.exists()) return null
        return try {
            file.inputStream().use { SpamClassifier.readFrom(it) }
        } catch (_: IOException) {
            null
        }
    }

    private fun save(context: Context, model: SpamClassifier) {
        val target = file(context)
        val temp = File(target.parentFile, "$FILE_NAME.tmp")
        try {
            temp.outputStream().use { model.writeTo(it) }
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Exception) {
            temp.delete()
        }
    }
}
