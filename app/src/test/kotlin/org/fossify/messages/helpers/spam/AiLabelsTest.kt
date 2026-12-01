package org.fossify.messages.helpers.spam

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneOffset

class AiLabelsTest {
    private val expected = mapOf(123L to true, 456L to false)

    @Test
    fun parsesPlainMap() {
        val parsed = AiLabels.parse("""{"123": "spam", "456": "not_spam"}""")!!
        assertEquals(expected, parsed.labels)
        assertEquals(0, parsed.ignored)
    }

    @Test
    fun parsesFencedJsonWithLeadingText() {
        val raw = """
            Sure! Here are the labels:

            ```json
            {"123": "Spam", "456": "NOT_SPAM"}
            ```
            Let me know if you need anything else.
        """.trimIndent()
        assertEquals(expected, AiLabels.parse(raw)!!.labels)
    }

    @Test
    fun parsesLabelsWrapper() {
        val parsed = AiLabels.parse("""{"labels": {"123": "spam", "456": "ham"}}""")!!
        assertEquals(expected, parsed.labels)
    }

    @Test
    fun parsesArrayOfIdLabelObjects() {
        val parsed = AiLabels.parse("""[{"id": 123, "label": "spam"}, {"id": "456", "label": "not spam"}]""")!!
        assertEquals(expected, parsed.labels)
    }

    @Test
    fun parsesArrayInsideLabelsWrapper() {
        val parsed = AiLabels.parse("""{"labels": [{"id": 123, "label": "spam"}, {"id": 456, "label": "legit"}]}""")!!
        assertEquals(expected, parsed.labels)
    }

    @Test
    fun ignoresBadEntries() {
        val raw = """{"123": "spam", "abc": "spam", "456": "maybe", "789": 5, "1000": null, "2000": "legit"}"""
        val parsed = AiLabels.parse(raw)!!
        assertEquals(mapOf(123L to true, 2000L to false), parsed.labels)
        assertEquals(4, parsed.ignored)
    }

    @Test
    fun ignoresMalformedArrayItems() {
        val parsed = AiLabels.parse("""[{"id": 1, "label": "spam"}, 7, {"label": "spam"}, {"id": 2}]""")!!
        assertEquals(mapOf(1L to true), parsed.labels)
        assertEquals(3, parsed.ignored)
    }

    @Test
    fun returnsNullWithoutJson() {
        assertNull(AiLabels.parse("I could not do that"))
        assertNull(AiLabels.parse("{ not json"))
        assertNull(AiLabels.parse(""))
    }

    @Test
    fun labelSynonyms() {
        assertEquals(true, AiLabels.parseLabel(" Spam "))
        assertEquals(false, AiLabels.parseLabel("not-spam"))
        assertEquals(false, AiLabels.parseLabel("Not Spam"))
        assertEquals(false, AiLabels.parseLabel("ham"))
        assertEquals(false, AiLabels.parseLabel("legit"))
        assertNull(AiLabels.parseLabel("unknown"))
    }

    @Test
    fun exportShapeAndLimits() {
        val day = 24 * 60 * 60 * 1000L
        val messages = (1..8).map { SmsRecord(it.toLong(), 7, "+1555", "message $it " + "x".repeat(600), it * day, 1) }
        val thread = CandidateThread(7, "+1555", messages.sortedByDescending { it.date })
        val json = Json.parseToJsonElement(AiLabels.buildExportJson(listOf(thread), ZoneOffset.UTC)).jsonObject

        val conversation = json["conversations"]!!.jsonArray.single().jsonObject
        assertEquals("7", conversation["id"]!!.jsonPrimitive.content)
        assertEquals("+1555", conversation["sender"]!!.jsonPrimitive.content)
        val exported = conversation["messages"]!!.jsonArray
        assertEquals(5, exported.size)
        assertNotNull(exported.first().jsonObject["date"])
        assertEquals("1970-01-05", exported.first().jsonObject["date"]!!.jsonPrimitive.content)
        assertEquals(500, exported.first().jsonObject["text"]!!.jsonPrimitive.content.length)
    }
}
