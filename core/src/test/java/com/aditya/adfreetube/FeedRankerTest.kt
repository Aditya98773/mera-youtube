package com.aditya.adfreetube

import com.aditya.adfreetube.data.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
import java.nio.file.Files

class FeedRankerTest {
    private val now = 1_800_000_000_000L
    private fun video(id: String, channel: String = id, title: String = "Example") =
        Video("https://youtu.be/${id.padEnd(11, '0')}", title, channel, null, 600, 1000, channelUrl = channel, uploadedAt = now)
    private val watched = video("past", "creator", "Astronomy")
    private val hidden = video("hidden")
    private val disliked = video("disliked")
    private val profile = FeedProfile(FeedOptions(topics = setOf("Science")), listOf(watched), emptyList(),
        setOf("sub"), listOf("quantum"), mapOf(watched.url to .95f), setOf(hidden.feedId), setOf("muted"),
        setOf(disliked.feedId), mapOf(video("skip").feedId to 3), now)

    @Test fun feedbackAndCreatorDiversity() {
        val ranked = profile.rank(listOf(hidden, disliked, video("x", "muted"), video("a", "creator"),
            video("b", "creator"), video("c", "creator"), video("d", "other")))
        assertEquals(4, ranked.size)
        assertEquals("other", ranked[2].channel)
    }
    @Test fun usesLocalPreferencesAndCompletionWithoutInventingViews() {
        val plain = video("plain")
        for (v in listOf(video("s", "sub"), video("u", "creator"), video("v", title = "Quantum science")))
            assertTrue(profile.score(v) > profile.score(plain))
        assertTrue(profile.score(video("skip")) < profile.score(plain))
        assertTrue(profile.score(plain.copy(uploadedAt = now - 90L * 86_400_000)) < profile.score(plain))
        assertEquals("", formatViews(-1))
        assertFalse(profile.unseen(watched))
    }
    @Test fun alternateVideoLinksDoNotRepeatAcrossRows() {
        val alias = watched.copy(url = "https://www.youtube.com/watch?v=${watched.feedId}&t=20")
        val rows = distinctRows(listOf(VideoRow("one", listOf(watched)), VideoRow("two", listOf(alias, hidden)), VideoRow("three", listOf(alias))))
        assertEquals(listOf(watched, hidden), rows.flatMap { it.videos })
        assertEquals(2, rows.size)
    }
    @Test fun persistedMetadataAndLegacyHistory() {
        val saved = watched.copy(uploadedAt = null, uploaded = "yesterday", isLive = true)
        assertEquals(saved, videosFromJson(videosToJson(listOf(saved))).single())
        val old = videosFromJson(org.json.JSONArray("""[{"url":"url","title":"title"}]""")).single()
        assertEquals(-1L, old.views)
        assertNull(old.uploadedAt)
    }
    @Test fun localRequestLimitAndLongerRateLimit() {
        val budget = RequestWindow()
        repeat(36) { assertTrue(budget.reserve(now)) }
        assertFalse(budget.reserve(now + 59_999))
        assertTrue(budget.reserve(now + 60_000))
        budget.rateLimited(now + 60_000)
        assertFalse(budget.reserve(now + 120_000))
        assertTrue(budget.reserve(now + 360_000))
    }
    @Test fun offlineRestoreIsIsolatedAndEmptyRefreshDoesNotEraseGoodData() = runBlocking {
        val root = Files.createTempDirectory("feed-cache-test").toFile()
        try {
            val cache = FeedDisk(root, "history", FeedOptions(), 0L)
            cache.write("Home", listOf(VideoRow("Recommended", listOf(watched))))
            cache.write("Home", emptyList())
            val restored = FeedDisk(root, "history", FeedOptions(), 0L).read("Home").single().videos.single()
            assertEquals(watched.url, restored.url)
            assertEquals(watched.views, restored.views)
            assertTrue(FeedDisk(root, "other", FeedOptions(), 0L).read("Home").isEmpty())
            assertTrue(FeedDisk(root, "history", FeedOptions(region = "CA"), 0L).read("Home").isEmpty())
            assertTrue(FeedDisk(root, "history", FeedOptions(), 1L).read("Home").isEmpty())
            root.walk().first { it.name == "Home.json" }.writeText("bad data")
            assertTrue(cache.read("Home").isEmpty())
        } finally { root.deleteRecursively() }
    }
}
