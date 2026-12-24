package com.aditya.adfreetube

import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Video
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class LibraryTest {
    private val a = Video("https://youtu.be/abcdefghijk", "first", "creator", null, 120)
    private val b = a.copy(url = "https://youtu.be/12345678901", title = "second")
    @Before fun start() {
        History.prefs = MemPrefs()
        History.queue.load(History.prefs)
        History.history.load(History.prefs)
        History.myPlaylists.clear()
    }

    @Test fun playNextMovesInsteadOfDuplicatingAndOrderSurvivesReload() {
        History.enqueue(a); History.enqueue(b); History.enqueue(b, true)
        History.queue.load(History.prefs)
        assertEquals(listOf(b, a), History.queue.items.toList())
        History.enqueue(a.copy(url = "https://www.youtube.com/watch?v=abcdefghijk"), true)
        assertEquals(listOf("first", "second"), History.queue.items.map { it.title })
        History.setQueue(emptyList())
        History.queue.load(History.prefs)
        assertTrue(History.queue.items.isEmpty())
    }

    @Test fun playlistReorderingPreservesIdentity() {
        val playlist = History.createPlaylist("Original", a)
        History.addToPlaylist(playlist.id, b)
        History.moveVideo(playlist.id, 0, 1)
        History.renamePlaylist(playlist.id, "Renamed")
        assertEquals(listOf(a, b), History.myPlaylists.single().videos)
        assertEquals("Renamed", History.myPlaylists.single().name)
        History.removeFromPlaylist(playlist.id, a.url)
        assertEquals(listOf(b), History.myPlaylists.single().videos)
    }

    @Test fun pausedActivityDoesNotWriteAndRemovalForgetsPosition() {
        History.pauseWatch = true
        History.pauseSearch = true
        History.addWatched(a); History.addSearch("query"); History.savePosition(a.url, 20000, 120000)
        assertTrue(History.watched().isEmpty())
        assertTrue(History.recentSearches().isEmpty())
        assertFalse(History.prefs.contains("positions"))
        History.pauseWatch = false
        History.addWatched(a); History.savePosition(a.url, 20000, 120000)
        assertEquals(20000L, History.resumePosition(a.url))
        History.removeWatched(a.url)
        assertEquals(0L, History.resumePosition(a.url))
    }
}
