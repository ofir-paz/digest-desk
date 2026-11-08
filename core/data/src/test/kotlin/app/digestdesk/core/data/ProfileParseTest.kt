package app.digestdesk.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ProfileParseTest {
    private val file = javaClass.classLoader!!.getResource("synthetic/profile.json")!!.readText()

    @Test
    fun readsAProfileFile() {
        val p = assertNotNull(parseProfile(file)).let { parseProfile(file)!! }
        assertEquals(10, p.interests.size)
        assertEquals(2.5, p.interests.first { it.topic.startsWith("Representation") }.level, 0.0)
    }

    @Test
    fun readsAProfileWithAByteOrderMarkOrSurroundingText() {
        assertNotNull(parseProfile("﻿" + file))
        assertNotNull(parseProfile("Here is your profile:\n```json\n$file\n```"))
    }

    @Test
    fun scheduleWithSeveralDaysRoundTrips() {
        val s = DigestSchedule.of("Europe/Berlin", listOf(4, 2), emptyList(), "07:40")
        val back = profileScheduleFrom(profileScheduleJson(s))
        assertEquals(listOf(2, 4), back?.issueDays)
        assertEquals(emptyList<Int>(), back?.spotlightDays)
        assertEquals(EditionSlot(2, "07:40"), back?.issue)
        assertEquals(null, back?.spotlight)
        // A v1.2 profile: one day each, no lists.
        val old = profileScheduleFrom(kotlinx.serialization.json.Json.parseToJsonElement(
            """{"tz":"Asia/Jerusalem","issue":{"weekday":4,"time":"07:46"},"spotlight":{"weekday":1,"time":"07:46"}}""",
        ) as kotlinx.serialization.json.JsonObject)
        assertEquals(listOf(4), old?.issueDays)
        assertEquals(listOf(1), old?.spotlightDays)
    }

    @Test
    fun readsAGeneralProfileFromAClaudeReply() {
        val reply = """Here's your profile:
```json
{"title": "Morning Brief", "focus": "general", "about": "I'm a teacher who loves birds.", "research": "",
 "knows": "Local politics", "wants": "Stay current", "sources": "BBC, Audubon; avoid tabloids", "style": "Short, no jargon",
 "quiz": false, "interests": [{"topic": "Birds & nature", "level": 5, "detail": "migration, conservation"}, {"topic": "World news", "level": 3.5, "detail": ""}]}
```"""
        val p = parseProfile(reply)!!
        assertEquals("Morning Brief", p.title)
        assertEquals(false, p.papers)
        assertEquals(false, p.quiz)
        assertEquals("BBC, Audubon; avoid tabloids", p.sources)
        assertEquals(2, p.interests.size)
    }

    @Test
    fun anOlderProfileIsAPaperDigestWithAQuiz() {
        val p = parseProfile(file)!!
        assertEquals(true, p.papers)
        assertEquals(true, p.quiz)
        assertEquals("", p.title)
    }
}
