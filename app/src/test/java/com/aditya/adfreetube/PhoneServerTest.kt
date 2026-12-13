package com.aditya.adfreetube

import com.aditya.adfreetube.remote.PhoneServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneServerTest {
    @Test
    fun readsVideoIdsFromAnyLink() {
        val id = "mgTxgyRx94Q"
        listOf(
            "https://www.youtube.com/watch?v=$id",
            "https://youtu.be/$id?si=AbCdEf123",
            "https://m.youtube.com/watch?v=$id&feature=share",
            "https://youtube.com/shorts/$id?feature=share",
            "https://www.youtube.com/live/$id",
            "Check this out https://youtu.be/$id",
            id,
        ).forEach { assertEquals(it, id, PhoneServer.videoId(it)) }
        assertNull(PhoneServer.videoId("https://example.com/hello"))
        assertNull(PhoneServer.videoId("hello"))
    }

    @Test
    fun parsesTakeoutCsv() {
        val csv = """
            Channel Id,Channel Url,Channel Title
            UCvgteBQjoaxE0bhFkpu8qAw,http://www.youtube.com/channel/UCvgteBQjoaxE0bhFkpu8qAw,Make Joke Of
            UCX6OQ3DkcsbYNE6H8uQQuVA,http://www.youtube.com/channel/UCX6OQ3DkcsbYNE6H8uQQuVA,"MrBeast"
            UCvgteBQjoaxE0bhFkpu8qAw,http://www.youtube.com/channel/UCvgteBQjoaxE0bhFkpu8qAw,Make Joke Of

        """.trimIndent()
        val channels = PhoneServer.parseTakeout(csv)
        assertEquals(2, channels.size)
        assertEquals("Make Joke Of", channels[0].name)
        assertEquals("https://www.youtube.com/channel/UCX6OQ3DkcsbYNE6H8uQQuVA", channels[1].url)
        assertEquals("MrBeast", channels[1].name)
    }
}
