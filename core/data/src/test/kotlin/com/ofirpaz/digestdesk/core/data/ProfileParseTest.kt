package com.ofirpaz.digestdesk.core.data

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
}
