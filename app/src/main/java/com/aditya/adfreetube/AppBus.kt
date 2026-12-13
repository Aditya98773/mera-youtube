package com.aditya.adfreetube

import com.aditya.adfreetube.data.Video
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

/** App-wide requests coming from outside Compose: voice results, the phone page, casting, deep links. */
object AppBus {
    sealed interface Event {
        /** Show Search with these results (voice search, Assistant "search on Mera Youtube"). */
        data class Search(val query: String) : Event

        /** Play a video now (phone page, cast, link). [queue] plays afterwards. */
        data class Play(val video: Video, val queue: List<Video> = emptyList(), val startMs: Long = 0) : Event

        /** Start voice search (remote mic button). */
        data object Voice : Event
    }

    private val channel = Channel<Event>(Channel.BUFFERED)
    val events = channel.receiveAsFlow()

    fun send(e: Event) {
        channel.trySend(e)
    }
}
