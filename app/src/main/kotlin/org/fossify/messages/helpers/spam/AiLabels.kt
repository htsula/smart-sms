package org.fossify.messages.helpers.spam

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneId

class ParsedLabels(val labels: Map<Long, Boolean>, val ignored: Int)

/** Export of unlabelled threads for an AI assistant, and lenient parsing of its answer. */
object AiLabels {
    const val MAX_MESSAGES_PER_THREAD = 5
    const val MAX_TEXT_LENGTH = 500

    fun buildExportJson(candidates: List<CandidateThread>, zone: ZoneId = ZoneId.systemDefault()): String {
        val root = buildJsonObject {
            put("conversations", buildJsonArray { candidates.forEach { add(threadJson(it, zone)) } })
        }
        return root.toString()
    }

    private fun threadJson(thread: CandidateThread, zone: ZoneId) = buildJsonObject {
        put("id", thread.threadId)
        put("sender", thread.address)
        val messages = thread.messages.take(MAX_MESSAGES_PER_THREAD).reversed()
        put("messages", buildJsonArray { messages.forEach { add(messageJson(it, zone)) } })
    }

    private fun messageJson(message: SmsRecord, zone: ZoneId) = buildJsonObject {
        put("date", Instant.ofEpochMilli(message.date).atZone(zone).toLocalDate().toString())
        put("text", message.body.take(MAX_TEXT_LENGTH))
    }

    /** Returns null when no JSON could be found in [raw]. */
    fun parse(raw: String): ParsedLabels? {
        val element = extractJson(raw) ?: return null
        val collector = LabelCollector()
        val wrapped = (element as? JsonObject)?.get("labels")
        collector.readEntries(if (wrapped is JsonObject || wrapped is JsonArray) wrapped else element)
        return ParsedLabels(collector.labels, collector.ignored)
    }

    /** true = spam, false = not spam, null = unrecognised. */
    fun parseLabel(text: String): Boolean? {
        return when (text.trim().lowercase().replace('-', '_').replace(' ', '_')) {
            "spam" -> true
            "not_spam", "notspam", "ham", "legit", "legitimate" -> false
            else -> null
        }
    }

    private fun extractJson(raw: String): JsonElement? {
        val start = raw.indexOfFirst { it == '{' || it == '[' }
        if (start < 0) return null
        val closer = if (raw[start] == '{') '}' else ']'
        val end = raw.lastIndexOf(closer)
        if (end <= start) return null
        return try {
            Json.parseToJsonElement(raw.substring(start, end + 1))
        } catch (_: Exception) {
            null
        }
    }
}

private class LabelCollector {
    val labels = LinkedHashMap<Long, Boolean>()
    var ignored = 0
        private set

    fun readEntries(source: JsonElement) {
        when (source) {
            is JsonObject -> source.forEach { (key, value) -> accept(key, textOf(value)) }
            is JsonArray -> source.forEach { item ->
                val entry = item as? JsonObject
                if (entry == null) ignored++ else accept(textOf(entry["id"]), textOf(entry["label"]))
            }

            else -> ignored++
        }
    }

    private fun accept(idText: String?, labelText: String?) {
        val id = idText?.trim()?.toLongOrNull()
        val label = labelText?.let(AiLabels::parseLabel)
        if (id == null || label == null) ignored++ else labels[id] = label
    }

    private fun textOf(value: JsonElement?): String? = (value as? JsonPrimitive)?.content
}
