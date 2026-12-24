package com.aditya.adfreetube.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.asCoroutineDispatcher
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo

const val CONTINUE_WATCHING = "Continue watching"
const val RECOMMENDED = "Recommended for you"

/** Explore tab categories. */
val EXPLORE_CATEGORIES = listOf("Trending", "Music", "Movies", "Gaming", "News", "Live", "Comedy", "Sports", "Podcasts", "Technology")

/** Topic chips shown at the top of Home, like the YouTube TV app. */
val HOME_CHIPS = listOf("All", "Music", "Gaming", "Live", "News", "Comedy", "Sports", "Technology", "Cooking", "Podcasts")

data class ChannelTab(val name: String, val handler: ListLinkHandler)

data class ChannelPage(
    val channel: Channel,
    val banner: String?,
    val description: String?,
    val tabs: List<ChannelTab>,
    val verified: Boolean = false,
)

data class PlaylistPage(val playlist: Playlist, val videos: Paged<Video>)

data class SearchResults(val videos: Paged<Video>, val channels: List<Channel>, val playlists: List<Playlist>)

/**
 * Background pool for network + parsing. Threads run at Android's background priority so
 * scrolling stays smooth on slow TV chips while YouTube data is being parsed.
 */
val Work = java.util.concurrent.Executors.newFixedThreadPool(6) { r ->
    Thread({
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
        r.run()
    }, "yt-work").apply { isDaemon = true }
}.asCoroutineDispatcher()

object YouTube {
    private val service get() = ServiceList.YouTube
    private val DEFAULT_TOPICS = listOf("hindi comedy", "bollywood songs", "technology hindi", "hindi news")
    private val SHORTS_SEEDS = listOf(
        "https://www.youtube.com/@MrBeast",
        "https://www.youtube.com/@ZachKing",
        "https://www.youtube.com/@dudeperfect",
        "https://www.youtube.com/@tseries",
    )
    private val bg = CoroutineScope(SupervisorJob() + Work)

    // ---------------------------------------------------------------- Video info (+ prefetch cache)

    private class Cached(val at: Long, val info: Deferred<StreamInfo>)

    private val streamCache = object : LinkedHashMap<String, Cached>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?) = size > 30
    }
    private val prefetchGate = Semaphore(1)

    private fun streamDeferred(url: String, prefetch: Boolean): Deferred<StreamInfo> = synchronized(streamCache) {
        val hit = streamCache[url]
        // Stream URLs expire after a few hours; refresh after 1h.
        if (hit != null && System.currentTimeMillis() - hit.at < 3_600_000) return hit.info
        val d = bg.async {
            try {
                if (prefetch) prefetchGate.withPermit { StreamInfo.getInfo(service, url) } else StreamInfo.getInfo(service, url)
            } catch (e: Exception) {
                // Background preloads have no caller awaiting them, so handle verification here too.
                if (isBotCheck(e)) botCheckUntil = System.currentTimeMillis() + 30 * 60_000
                synchronized(streamCache) { streamCache.remove(url) }
                throw e
            }
        }
        streamCache[url] = Cached(System.currentTimeMillis(), d)
        d
    }

    /**
     * When YouTube shows its "confirm you're not a bot" check, background loading pauses for a while,
     * so the app doesn't keep making requests that prolong the block.
     */
    @Volatile var botCheckUntil = 0L
        private set
    val botCheckActive get() = System.currentTimeMillis() < botCheckUntil

    fun isBotCheck(e: Throwable?): Boolean =
        e is org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException ||
            e?.message.orEmpty().contains("not a bot")

    @Volatile private var lastPrefetch = 0L

    /** Start loading a video in the background (called when a card is focused) so playback starts instantly. */
    fun prefetch(url: String) {
        if (botCheckActive) return
        // Gentle on YouTube: at most one background load every few seconds.
        val now = System.currentTimeMillis()
        if (now - lastPrefetch < 4_000) return
        lastPrefetch = now
        streamDeferred(url, prefetch = true)
    }

    suspend fun stream(url: String, forceFresh: Boolean = false): StreamInfo {
        if (forceFresh) synchronized(streamCache) { streamCache.remove(url) }
        return try {
            streamDeferred(url, prefetch = false).await()
        } catch (e: Exception) {
            synchronized(streamCache) { streamCache.remove(url) }
            throw e
        }
    }

    // ---------------------------------------------------------------- Home

    /**
     * Home rows, YouTube-style. Every row loads in parallel and the list is re-emitted as each one
     * arrives (in a fixed order), so the first rows show up in a couple of seconds.
     */
    fun homeRows(refresh: Boolean = false): Flow<List<VideoRow>> = channelFlow {
        val history = History.watched()
        val sources = mutableListOf<suspend () -> VideoRow?>()

        val unfinished = history.filter { !it.isShort && (History.progress[it.url] ?: 0f) in 0.01f..0.95f }
        // Both shelves need the same uploads. Fetch each channel only once per refresh.
        val uploads = async(Work) {
            if (History.subscriptions.isEmpty()) return@async emptyList<Video>()
            runCatching { subscriptionFeed(limitChannels = 25, refresh = refresh) }.getOrDefault(emptyList())
        }
        sources += { VideoRow(RECOMMENDED, Recommender.recommended(refresh) { uploads.await() }.take(40)) }
        sources += { VideoRow("Shorts", shortsFeed(refresh).take(20), shorts = true) }
        if (unfinished.isNotEmpty()) sources += { VideoRow(CONTINUE_WATCHING, unfinished) }
        if (History.subscriptions.isNotEmpty()) {
            sources += { VideoRow("Latest from your subscriptions", uploads.await().take(30)) }
        }
        val longHistory = history.filterNot { it.isShort }.distinctBy { it.channel }
        if (!botCheckActive) longHistory.take(2).forEach { v ->
            sources += { VideoRow("Because you watched ${v.title}", stream(v.url).relatedItems.toVideos()) }
        }
        sources += { VideoRow("Trending music", explore("Music", refresh).items) }
        if (History.watchLater.items.isNotEmpty()) sources += { VideoRow("Watch later", History.watchLater.items.toList()) }
        History.recentSearches().take(2).ifEmpty { DEFAULT_TOPICS.take(2) }.forEach { q ->
            sources += { VideoRow(q.replaceFirstChar { it.uppercase() }, search(q).items) }
        }
        sources += { VideoRow("Trending in gaming", explore("Gaming", refresh).items) }
        sources += { VideoRow("Live now", explore("Live", refresh).items) }

        val results = arrayOfNulls<VideoRow>(sources.size)
        val lock = Mutex()
        sources.forEachIndexed { i, load ->
            launch(Work) {
                val row = runCatching { load() }.getOrNull()?.takeIf { it.videos.isNotEmpty() } ?: return@launch
                lock.withLock {
                    results[i] = row
                    send(results.filterNotNull().distinctBy { it.title })
                }
            }
        }
    }

    private val exploreCache = mutableMapOf<String, Pair<Long, Paged<Video>>>()

    /** Explore tab categories (India, Hindi + English). Cached for 20 minutes. */
    suspend fun explore(category: String, refresh: Boolean = false): Paged<Video> = withContext(Work) {
        if (!refresh) exploreCache[category]?.let { (at, page) -> if (System.currentTimeMillis() - at < 20 * 60_000) return@withContext page }
        val page = when (category) {
            "Trending" -> search("trending india today")
            "Music" -> search("new hindi songs")
            "Movies" -> search("hindi full movie")
            "Gaming" -> kiosk("trending_gaming") ?: search("gaming hindi")
            "News" -> search("hindi news today")
            "Live" -> kiosk("live") ?: search("live now india")
            "Comedy" -> search("hindi comedy")
            "Sports" -> search("cricket highlights")
            "Podcasts" -> kiosk("trending_podcasts_episodes") ?: search("hindi podcast")
            "Technology" -> search("technology hindi")
            else -> search(category)
        }
        exploreCache[category] = System.currentTimeMillis() to page
        page
    }

    /** Content for a Home chip other than "All". */
    suspend fun chip(name: String): Paged<Video> = explore(name)

    private fun kiosk(id: String): Paged<Video>? = runCatching {
        val ex = service.kioskList.getExtractorById(id, null)
        ex.fetchPage()
        val page = ex.initialPage
        Paged(page.items.toVideos(), null)
    }.getOrNull()?.takeIf { it.items.isNotEmpty() }

    // ---------------------------------------------------------------- Search

    private fun <T> paged(page: InfoItemsPage<InfoItem>, map: (List<InfoItem>) -> List<T>, next: (Page) -> InfoItemsPage<InfoItem>): Paged<T> {
        val nextPage: Page? = page.nextPage
        return Paged(
            map(page.items),
            if (nextPage != null && Page.isValid(nextPage)) ({ withContext(Work) { paged(next(nextPage), map, next) } }) else null,
        )
    }

    suspend fun search(query: String, includeShorts: Boolean = false): Paged<Video> = withContext(Work) {
        val handler = service.searchQHFactory.fromQuery(query, listOf("videos"), "")
        val info = SearchInfo.getInfo(service, handler)
        val first = InfoItemsPage(info.relatedItems, info.nextPage, info.errors)
        paged(first, { it.toVideos(keepShorts = includeShorts) }) { p -> SearchInfo.getMoreItems(service, handler, p) }
    }

    /** Videos + matching channels + playlists, like YouTube's mixed results. */
    suspend fun searchAll(query: String): SearchResults = withContext(Work) {
        coroutineScope {
            val videos = async { search(query, includeShorts = com.aditya.adfreetube.AppInfo.isTv) }
            val channels = async {
                runCatching {
                    SearchInfo.getInfo(service, service.searchQHFactory.fromQuery(query, listOf("channels"), ""))
                        .relatedItems.toChannels().take(6)
                }.getOrDefault(emptyList())
            }
            val playlists = async {
                runCatching {
                    SearchInfo.getInfo(service, service.searchQHFactory.fromQuery(query, listOf("playlists"), ""))
                        .relatedItems.toPlaylists().take(12)
                }.getOrDefault(emptyList())
            }
            SearchResults(videos.await(), channels.await(), playlists.await())
        }
    }

    suspend fun suggestions(query: String): List<String> = withContext(Work) {
        runCatching { service.suggestionExtractor.suggestionList(query) }.getOrDefault(emptyList())
    }

    // ---------------------------------------------------------------- Comments

    /** Comments under a video (first page + loader for more). Replies load with [replies]. */
    suspend fun comments(videoUrl: String): Pair<Int, Paged<Comment>> = withContext(Work) {
        val info = org.schabi.newpipe.extractor.comments.CommentsInfo.getInfo(service, videoUrl)
        if (info.isCommentsDisabled) return@withContext 0 to Paged(emptyList<Comment>(), null)
        fun page(items: List<org.schabi.newpipe.extractor.comments.CommentsInfoItem>, next: Page?): Paged<Comment> =
            Paged(items.map { it.toComment() }, if (next != null && Page.isValid(next)) ({
                withContext(Work) {
                    val p = org.schabi.newpipe.extractor.comments.CommentsInfo.getMoreItems(service, info, next)
                    page(p.items, p.nextPage)
                }
            }) else null)
        info.commentsCount to page(info.relatedItems, info.nextPage)
    }

    suspend fun replies(videoUrl: String, comment: Comment): List<Comment> = withContext(Work) {
        val page = comment.repliesPage ?: return@withContext emptyList()
        org.schabi.newpipe.extractor.comments.CommentsInfo.getMoreItems(service, videoUrl, page).items.map { it.toComment() }
    }

    private fun org.schabi.newpipe.extractor.comments.CommentsInfoItem.toComment() = Comment(
        author = uploaderName.orEmpty(),
        avatar = uploaderAvatars.best(68),
        text = runCatching { android.text.Html.fromHtml(commentText.content, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim() }.getOrDefault(""),
        likes = textualLikeCount?.takeIf { it.isNotBlank() } ?: likeCount.takeIf { it >= 0 }?.let { formatCount(it.toLong()) }.orEmpty(),
        time = textualUploadDate.orEmpty(),
        replyCount = replyCount.coerceAtLeast(0),
        pinned = isPinned,
        hearted = isHeartedByUploader,
        repliesPage = replies,
    )

    // ---------------------------------------------------------------- Channels & playlists

    private val channelCache = java.util.concurrent.ConcurrentHashMap<String, ChannelPage>()
    private val tabCache = java.util.concurrent.ConcurrentHashMap<String, Paged<Any>>()

    suspend fun channel(url: String): ChannelPage = channelCache[url] ?: withContext(Work) {
        val info = ChannelInfo.getInfo(service, url)
        val ch = Channel(info.url, info.name, info.avatars.best(176), info.subscriberCount)
        val names = mapOf(
            ChannelTabs.VIDEOS to "Videos",
            ChannelTabs.SHORTS to "Shorts",
            ChannelTabs.LIVESTREAMS to "Live",
            ChannelTabs.PLAYLISTS to "Playlists",
            ChannelTabs.PODCASTS to "Podcasts",
        )
        val tabs = info.tabs.mapNotNull { t ->
            val f = t.contentFilters.firstOrNull() ?: return@mapNotNull null
            names[f]?.let { ChannelTab(it, t) }
        }.sortedBy { names.values.indexOf(it.name) }
        ChannelPage(ch, info.banners.maxByOrNull { it.width }?.url ?: info.banners.best(400), info.description, tabs, runCatching { info.isVerified }.getOrDefault(false))
            .also { channelCache[url] = it }
    }

    /** Items of a channel tab: [Video]s for videos/shorts/live, [Playlist]s for playlists. */
    @Suppress("UNCHECKED_CAST")
    suspend fun channelTab(page: ChannelPage, tab: ChannelTab, refresh: Boolean = false): Paged<Any> {
        val key = page.channel.url + "#" + tab.name
        if (!refresh) tabCache[key]?.let { return it }
        return withContext(Work) {
            val info = ChannelTabInfo.getInfo(service, tab.handler)
            val shorts = tab.name == "Shorts"
            val map: (List<InfoItem>) -> List<Any> = { items ->
                val vids = items.toVideos(page.channel, keepShorts = true).map { if (shorts) it.copy(isShort = true) else it }
                vids + items.toPlaylists()
            }
            paged(InfoItemsPage(info.relatedItems, info.nextPage, info.errors), map) { p ->
                ChannelTabInfo.getMoreItems(service, tab.handler, p)
            }.also { tabCache[key] = it }
        }
    }

    suspend fun playlist(url: String): PlaylistPage = withContext(Work) {
        val info = PlaylistInfo.getInfo(service, url)
        val pl = Playlist(info.url, info.name, info.uploaderName.orEmpty(), info.thumbnails.best(), info.streamCount)
        val first = InfoItemsPage(info.relatedItems.map { it as InfoItem }, info.nextPage, info.errors)
        PlaylistPage(pl, paged(first, { it.toVideos(keepShorts = true) }) { p ->
            @Suppress("UNCHECKED_CAST")
            PlaylistInfo.getMoreItems(service, url, p) as InfoItemsPage<InfoItem>
        })
    }

    // ---------------------------------------------------------------- Subscriptions & Shorts

    private var avatarJob: kotlinx.coroutines.Job? = null

    /** Imported subscriptions have no picture yet; fetch them quietly, a few at a time. */
    fun fillMissingAvatars() {
        if (avatarJob?.isActive == true) return
        avatarJob = bg.launch {
            val gate = Semaphore(2)
            coroutineScope {
                History.subscriptions.filter { it.avatar == null }.take(150).map { ch ->
                    async {
                        gate.withPermit {
                            runCatching { ChannelInfo.getInfo(service, ch.url).avatars.best(176) }.getOrNull()?.let { url ->
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { History.updateChannelAvatar(ch.url, url) }
                            }
                        }
                    }
                }.awaitAll()
            }
        }
    }

    @Volatile private var feedCache: Triple<List<String>, Long, List<Video>>? = null

    /** Newest uploads from subscribed channels, via their lightweight RSS feeds. Cached for 10 minutes. */
    suspend fun subscriptionFeed(limitChannels: Int = Int.MAX_VALUE, refresh: Boolean = false): List<Video> = withContext(Work) {
        val channels = History.subscriptions.take(limitChannels).toList()
        val key = channels.map { it.url }
        if (!refresh) feedCache?.let { (k, at, videos) ->
            if (k == key && System.currentTimeMillis() - at < 10 * 60_000) return@withContext videos
        }
        uploads(channels).also { if (it.isNotEmpty()) feedCache = Triple(key, System.currentTimeMillis(), it) }
    }

    private val rssGate = Semaphore(4)
    internal suspend fun uploads(channels: List<Channel>): List<Video> = withContext(Work) {
        coroutineScope {
            channels.map { ch ->
                async {
                    rssGate.withPermit {
                        runCatching {
                            val ex = service.getFeedExtractor(ch.url)
                            ex.fetchPage()
                            ex.initialPage.items.toVideos(ch, keepShorts = true).map { it.copy(avatar = it.avatar ?: ch.avatar) }
                        }.getOrDefault(emptyList())
                    }
                }
            }.awaitAll().flatten()
        }.filterNot { it.url.contains("/shorts/") }
            .sortedByDescending { it.uploadedAt ?: 0L }
    }

    @Volatile private var shortsCache: Triple<Int, Long, List<Video>>? = null

    fun trimCaches() {
        channelCache.clear()
        tabCache.clear()
        synchronized(streamCache) { streamCache.entries.removeAll { it.value.info.isCompleted } }
        shortsCache = null
        feedCache = null
        Recommender.invalidate()
    }

    /**
     * Shorts mixed from the Shorts tabs of your subscriptions, channels you watched, and a few popular channels.
     * (YouTube search doesn't return Shorts, but channel Shorts tabs do.)
     */
    private fun shortsChannels() = (
            History.subscriptions.map { it.url } +
                History.watched().mapNotNull { it.channelUrl } +
                SHORTS_SEEDS
            ).filter { it.isNotBlank() }.distinct()

    fun shortsPager(initial: List<Video>) = ShortsPager(initial, shortsChannels()) { url ->
        val page = channel(url)
        val tab = page.tabs.firstOrNull { it.name == "Shorts" } ?: return@ShortsPager null
        channelTab(page, tab)
    }

    suspend fun shortsFeed(refresh: Boolean = false): List<Video> = withContext(Work) {
        val profile = History.generation
        if (!refresh) shortsCache?.let { (gen, at, list) -> if (gen == profile && System.currentTimeMillis() - at < 15 * 60_000) return@withContext list }
        val channels = shortsChannels().take(6)
        val gate = Semaphore(3)
        val perChannel = coroutineScope {
            channels.map { url ->
                async {
                    gate.withPermit {
                        runCatching {
                            val page = channel(url)
                            val tab = page.tabs.firstOrNull { it.name == "Shorts" } ?: return@runCatching emptyList()
                            channelTab(page, tab, refresh).items.filterIsInstance<Video>().take(12)
                        }.getOrDefault(emptyList())
                    }
                }
            }.awaitAll()
        }
        // Round-robin so one channel doesn't dominate, then lightly shuffle.
        val mixed = mutableListOf<Video>()
        val max = perChannel.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) perChannel.forEach { list -> list.getOrNull(i)?.let { mixed += it } }
        mixed.distinctBy { it.url }.chunked(6).flatMap { it.shuffled() }
            .map { it.copy(isShort = true) }
            .also { if (it.isNotEmpty()) shortsCache = Triple(profile, System.currentTimeMillis(), it) }
    }

    private fun prettyKioskName(id: String) =
        id.split('_').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
}
