package com.aditya.adfreetube

import com.aditya.adfreetube.data.Paged
import com.aditya.adfreetube.data.ShortsPager
import com.aditya.adfreetube.data.Video
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortsPagerTest {
    private fun video(id: String) = Video("https://www.youtube.com/shorts/$id", id, "channel", null, 30)

    @Test fun skipsDuplicatesAndContinuesAcrossEmptyPages() = runBlocking {
        val seen = video("aaaaaaaaaaa").copy(url = "https://youtu.be/aaaaaaaaaaa")
        val pager = ShortsPager(listOf(seen), listOf("a", "b")) { channel ->
            if (channel == "b") null else Paged<Any>(listOf(video("aaaaaaaaaaa"))) {
                Paged<Any>(emptyList()) {
                    Paged<Any>(listOf(video("bbbbbbbbbbb"), video("bbbbbbbbbbb")), null)
                }
            }
        }
        assertEquals(listOf(video("bbbbbbbbbbb").copy(isShort = true)), pager.next())
        assertTrue(pager.next().isEmpty())
    }

    @Test fun retriesFailedChannelWithoutLosingOtherChannels() = runBlocking {
        var attempts = 0
        val pager = ShortsPager(emptyList(), listOf("a", "b")) { channel ->
            if (channel == "a" && attempts++ == 0) error("offline")
            Paged<Any>(listOf(video(channel)), null)
        }
        assertEquals("b", pager.next().single().title)
        assertEquals("a", pager.next().single().title)
        assertTrue(pager.next().isEmpty())
    }

    @Test fun offlineStopsAfterOneBatchAndCanRecover() = runBlocking {
        val calls = java.util.concurrent.atomic.AtomicInteger()
        var offline = true
        val pager = ShortsPager(emptyList(), (1..100).map { it.toString() }) { channel ->
            calls.incrementAndGet()
            if (offline) error("offline")
            Paged<Any>(listOf(video(channel)), null)
        }
        assertTrue(pager.next().isEmpty())
        assertEquals(3, calls.get())
        offline = false
        assertEquals(3, pager.next().size)
    }
}
