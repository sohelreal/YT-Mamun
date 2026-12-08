package com.example.adfreeyt

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import kotlin.math.log10

enum class HomeSectionType(val order: Int, val displayTitle: String) {
    CONTINUE_WATCHING(0, "Continue Watching"),
    RECENTLY_WATCHED(1, "Recently Watched"),
    RECOMMENDED_FOR_YOU(2, "Recommended for You"),
    TRENDING_NOW(3, "Trending Now"),
    POPULAR_MUSIC(4, "Popular Music"),
    BANGLA_NATOK(5, "Bangla Natok"),
    MOVIES(6, "Movies"),
    MUSIC_VIDEOS(7, "Music Videos"),
    MORE_FROM_FAVORITE_ARTISTS(8, "More from Your Favorite Artists"),
    SIMILAR_CONTENT(9, "Similar Content"),
    YOU_MAY_ALSO_LIKE(10, "You May Also Like")
}

enum class PlayerSectionType(val order: Int, val title: String) {
    ALL(0, "All"),
    RECOMMENDED_FOR_YOU(1, "Recommended for You"),
    MORE_FROM_THIS_ARTIST(2, "More from This Artist"),
    MORE_FROM_THIS_ACTOR(3, "More from This Actor"),
    SIMILAR_MOVIES(4, "Similar Movies"),
    SIMILAR_NATOKS(5, "Similar Natoks"),
    RELATED_MUSIC(6, "Related Music"),
    BECAUSE_YOU_WATCHED(7, "Because You Watched"),
    TRENDING_NOW(8, "Trending Now"),
    YOU_MAY_ALSO_LIKE(9, "You May Also Like")
}

data class HomeCarouselSection(
    val type: HomeSectionType,
    val title: String,
    val subtitle: String,
    val tracks: List<TrackItem>
)

data class LocalUserProfile(
    val categoryWeights: Map<String, Double>,
    val genreWeights: Map<String, Double>,
    val artistWeights: Map<String, Double>,
    val actorWeights: Map<String, Double>,
    val directorWeights: Map<String, Double>,
    val keywordWeights: Map<String, Double>,
    val topLanguage: String,
    val topCategory: String,
    val topArtists: List<String>,
    val topActors: List<String>,
    val topDirectors: List<String>,
    val recentAnchor: TrackItem?,
    val watchedIds: Set<String>,
    val favoriteIds: Set<String>
)

/**
 * Local-First 11-Signal Recommendation Engine:
 * Signals:
 *   1. Category matching
 *   2. Genre matching
 *   3. Artist matching
 *   4. Actor matching
 *   5. Director matching
 *   6. Title similarity (tokenized Jaccard)
 *   7. Description keywords overlap
 *   8. Local watch history (recency-decayed)
 *   9. User favorites (saved & liked high affinity)
 *  10. Content freshness (published recency score)
 *  11. Available popularity metadata (log-scaled view count)
 */
object LocalRecommendationEngine {

    private const val PREFS_NAME = "yt_player_prefs"
    private const val CATALOG_KEY = "local_catalog_v16"
    private const val MAX_CATALOG_SIZE = 320
    private const val CACHE_TTL_MS = 5 * 60 * 1000L

    private data class CacheEntry(val ts: Long, val tracks: List<TrackItem>)

    private val localCatalog = CopyOnWriteArrayList<TrackItem>()
    private val networkCache = ConcurrentHashMap<String, CacheEntry>()

    // Bumped on every home load; queued tasks from an older load skip their (expensive) network work
    @Volatile private var homeGeneration = 0

    private fun java.util.concurrent.ExecutorService.executeIfCurrent(gen: Int, block: () -> Unit) {
        execute { if (gen == homeGeneration) block() }
    }

    private val stopWords = setOf(
        "the", "and", "for", "with", "from", "this", "that", "your", "official",
        "video", "audio", "song", "songs", "full", "new", "hd", "4k", "music",
        "lyrics", "status", "feat", "ft", "by", "in", "on", "of", "to", "a", "an",
        "2024", "2025", "2026", "youtube", "yt", "player", "movie", "natok", "drama"
    )

    private const val RECENT_SEARCHES_KEY = "recent_searches_v164"
    private const val LIKED_IDS_KEY = "liked_ids_v164"
    private const val DISLIKED_IDS_KEY = "disliked_ids_v164"
    private const val SHOWN_IDS_KEY = "recently_shown_ids_v164"
    private const val MAX_SHOWN_MEMORY = 240

    @Volatile private var refreshNonce: Int = (System.currentTimeMillis() % 1000L).toInt()
    private val recentlyShownMemory = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val dislikedIdsMemory = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val recentSearchesMemory = java.util.Collections.synchronizedList(mutableListOf<String>())

    fun clearCache() {
        networkCache.clear()
        refreshNonce++
    }

    fun recordSearch(context: Context, query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        synchronized(recentSearchesMemory) {
            recentSearchesMemory.removeAll { it.equals(clean, ignoreCase = true) }
            recentSearchesMemory.add(0, clean)
            while (recentSearchesMemory.size > 30) recentSearchesMemory.removeAt(recentSearchesMemory.lastIndex)
            val arr = JSONArray(recentSearchesMemory)
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(RECENT_SEARCHES_KEY, arr.toString()).apply()
        }
    }

    fun getRecentSearches(context: Context): List<String> {
        synchronized(recentSearchesMemory) {
            if (recentSearchesMemory.isEmpty()) {
                val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(RECENT_SEARCHES_KEY, null)
                if (!raw.isNullOrBlank()) {
                    try {
                        val arr = JSONArray(raw)
                        for (i in 0 until arr.length()) {
                            val s = arr.optString(i).trim()
                            if (s.isNotBlank()) recentSearchesMemory.add(s)
                        }
                    } catch (_: Exception) { }
                }
            }
            return recentSearchesMemory.toList()
        }
    }

    fun removeRecentSearch(context: Context, query: String) {
        synchronized(recentSearchesMemory) {
            recentSearchesMemory.removeAll { it.equals(query, ignoreCase = true) }
            val arr = JSONArray(recentSearchesMemory)
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(RECENT_SEARCHES_KEY, arr.toString()).apply()
        }
    }

    fun clearRecentSearches(context: Context) {
        synchronized(recentSearchesMemory) {
            recentSearchesMemory.clear()
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().remove(RECENT_SEARCHES_KEY).apply()
        }
    }

    fun recordLike(context: Context, track: TrackItem) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val likes = (prefs.getStringSet(LIKED_IDS_KEY, emptySet()) ?: emptySet()).toMutableSet()
        val dislikes = (prefs.getStringSet(DISLIKED_IDS_KEY, emptySet()) ?: emptySet()).toMutableSet()
        likes.add(track.videoId)
        dislikes.remove(track.videoId)
        dislikedIdsMemory.remove(track.videoId)
        prefs.edit().putStringSet(LIKED_IDS_KEY, likes).putStringSet(DISLIKED_IDS_KEY, dislikes).apply()
        indexIntoLocalCatalog(context, listOf(track))
    }

    fun recordDislike(context: Context, track: TrackItem) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val likes = (prefs.getStringSet(LIKED_IDS_KEY, emptySet()) ?: emptySet()).toMutableSet()
        val dislikes = (prefs.getStringSet(DISLIKED_IDS_KEY, emptySet()) ?: emptySet()).toMutableSet()
        dislikes.add(track.videoId)
        likes.remove(track.videoId)
        dislikedIdsMemory.add(track.videoId)
        prefs.edit().putStringSet(LIKED_IDS_KEY, likes).putStringSet(DISLIKED_IDS_KEY, dislikes).apply()
    }

    private fun loadUserSignals(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val dislikes = prefs.getStringSet(DISLIKED_IDS_KEY, emptySet()) ?: emptySet()
        dislikedIdsMemory.clear()
        dislikedIdsMemory.addAll(dislikes)

        val rawSearches = prefs.getString(RECENT_SEARCHES_KEY, null)
        if (!rawSearches.isNullOrBlank()) {
            try {
                val arr = JSONArray(rawSearches)
                synchronized(recentSearchesMemory) {
                    recentSearchesMemory.clear()
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i).trim()
                        if (s.isNotBlank()) recentSearchesMemory.add(s)
                    }
                }
            } catch (_: Exception) { }
        }

        val rawShown = prefs.getString(SHOWN_IDS_KEY, null)
        if (!rawShown.isNullOrBlank()) {
            try {
                val arr = JSONArray(rawShown)
                synchronized(recentlyShownMemory) {
                    recentlyShownMemory.clear()
                    for (i in 0 until arr.length()) {
                        val id = arr.optString(i).trim()
                        if (id.length == 11) recentlyShownMemory.add(id)
                    }
                }
            } catch (_: Exception) { }
        }
    }

    private fun markShown(context: Context, tracks: List<TrackItem>) {
        if (tracks.isEmpty()) return
        val ids = tracks.map { it.videoId }.filter { it.length == 11 }
        if (ids.isEmpty()) return
        synchronized(recentlyShownMemory) {
            recentlyShownMemory.removeAll(ids.toSet())
            recentlyShownMemory.addAll(0, ids)
            while (recentlyShownMemory.size > MAX_SHOWN_MEMORY) {
                recentlyShownMemory.removeAt(recentlyShownMemory.lastIndex)
            }
            val arr = JSONArray(recentlyShownMemory)
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(SHOWN_IDS_KEY, arr.toString()).apply()
        }
    }

    fun matchesStrictLanguage(track: TrackItem, tabKey: String): Boolean {
        val text = "${track.title} ${track.artist} ${track.descriptionSnippet}"
        val lower = text.lowercase(Locale.ROOT)
        return when (tabKey) {
            "BENGALI" -> {
                val hasBengaliScript = text.any { it in 'ঀ'..'৿' }
                val hasDevanagari = text.any { it in 'ऀ'..'ॿ' }
                if (hasDevanagari && !hasBengaliScript) return false
                val nonBnReject = listOf(
                    "bhojpuri", "haryanvi", "punjabi", "pramod premi", "khesari", "pawan singh",
                    "pranjal dahiya", "kya baat hai", "sapna choudhary", "bollywood", "t-series apna punjab"
                )
                if (!hasBengaliScript && nonBnReject.any { it in lower }) return false
                val bnSignals = listOf(
                    "bangla", "bengali", "natok", "dhaka", "kolkata", "coke studio bangla",
                    "chorki", "hoichoi", "cmv", "cinemawala", "rangon", "svf", "g series",
                    "eagle music", "sangeeta", "cd choice", "laser vision", "soundtek",
                    "afran nisho", "apurba", "mosharraf karim", "tawsif", "yash rohan", "tahsan", "habib wahid", "imran"
                )
                hasBengaliScript || track.language == "Bengali" || bnSignals.any { it in lower }
            }
            "HINDI" -> {
                val hasDevanagari = text.any { it in 'ऀ'..'ॿ' }
                val hasBengaliScript = text.any { it in 'ঀ'..'৿' }
                if (hasBengaliScript && !hasDevanagari) return false
                val hiSignals = listOf(
                    "hindi", "bollywood", "t-series", "zee music", "tips official", "yrf",
                    "sony music india", "saregama", "arijit", "shreya ghoshal", "pritam", "jubin", "atif"
                )
                hasDevanagari || track.language == "Hindi" || hiSignals.any { it in lower }
            }
            "ENGLISH" -> {
                val hasIndic = text.any { it in 'ऀ'..'৿' }
                !hasIndic && (track.language.isBlank() || track.language == "English")
            }
            else -> true
        }
    }

    private fun applyFreshnessAndAntiRepeat(
        context: Context,
        candidates: List<TrackItem>,
        strictTabKey: String? = null,
        excludeIds: Set<String> = emptySet(),
        limit: Int = 16
    ): List<TrackItem> {
        val shownSet = synchronized(recentlyShownMemory) { recentlyShownMemory.toSet() }
        val dislikedSet = synchronized(dislikedIdsMemory) { dislikedIdsMemory.toSet() }
        val seen = HashSet<String>(excludeIds).apply { addAll(dislikedSet) }

        val uniqueValid = candidates.filter { item ->
            item.videoId.length == 11 && seen.add(item.videoId)
        }
        val strictFiltered = if (strictTabKey != null) {
            uniqueValid.filter { matchesStrictLanguage(it, strictTabKey) }
        } else uniqueValid
        // Never leave a tab blank if YouTube returned Romanized titles without explicit language keywords
        val filtered = if (strictFiltered.size >= 3) strictFiltered else uniqueValid

        val fresh = filtered.filter { it.videoId !in shownSet }.toMutableList()
        val repeated = filtered.filter { it.videoId in shownSet }.toMutableList()

        if (fresh.size > 3) {
            val shift = (refreshNonce and 0x7fffffff) % fresh.size
            val rotated = fresh.drop(shift) + fresh.take(shift)
            fresh.clear()
            fresh.addAll(rotated)
        }

        val combined = (fresh + repeated).take(limit)
        markShown(context, combined)
        return combined
    }

    private fun pickRotated(options: List<String>, salt: Int = 0): String {
        val idx = ((refreshNonce + salt) and 0x7fffffff) % options.size
        return options[idx]
    }

    fun loadLocalCatalog(context: Context) {
        loadUserSignals(context)
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(CATALOG_KEY, null) ?: return
        try {
            val arr = JSONArray(raw)
            val loaded = mutableListOf<TrackItem>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("id")
                val title = o.optString("title")
                if (id.length == 11 && title.isNotBlank()) {
                    loaded.add(
                        TrackItem(
                            videoId = id,
                            title = title,
                            artist = o.optString("artist", "YouTube"),
                            durationSec = o.optInt("dur", 0),
                            category = o.optString("cat", ""),
                            language = o.optString("lang", ""),
                            genre = o.optString("genre", ""),
                            actor = o.optString("actor", ""),
                            director = o.optString("dir", ""),
                            descriptionSnippet = o.optString("desc", ""),
                            publishedText = o.optString("pub", ""),
                            freshnessScore = o.optDouble("fresh", 0.5),
                            durationText = o.optString("durTxt", ""),
                            metaText = o.optString("meta", ""),
                            viewCount = o.optLong("views", 0L)
                        )
                    )
                }
            }
            localCatalog.clear()
            localCatalog.addAll(loaded)
        } catch (_: Exception) {
        }
    }

    @Volatile private var lastCatalogPersistMs = 0L

    @Synchronized
    fun indexIntoLocalCatalog(context: Context, items: List<TrackItem>) {
        if (items.isEmpty()) return
        val existingById = LinkedHashMap<String, TrackItem>()
        for (item in localCatalog) {
            existingById[item.videoId] = item
        }
        for (raw in items) {
            if (raw.videoId.length != 11 || raw.title.isBlank() || raw.title.equals("Loading...", true)) continue
            val enriched = SmartPlaylistFetcher.enrichTrack(raw)
            existingById.remove(enriched.videoId)
            existingById[enriched.videoId] = enriched
        }
        val merged = existingById.values.toList().takeLast(MAX_CATALOG_SIZE)
        localCatalog.clear()
        localCatalog.addAll(merged)
        val now = System.currentTimeMillis()
        if (now - lastCatalogPersistMs > 3000L) {
            lastCatalogPersistMs = now
            persistLocalCatalog(context, merged)
        }
    }

    private fun persistLocalCatalog(context: Context, items: List<TrackItem>) {
        try {
            val arr = JSONArray()
            for (t in items) {
                val o = JSONObject()
                o.put("id", t.videoId)
                o.put("title", t.title)
                o.put("artist", t.artist)
                o.put("dur", t.durationSec)
                o.put("cat", t.category)
                o.put("lang", t.language)
                o.put("genre", t.genre)
                o.put("actor", t.actor)
                o.put("dir", t.director)
                o.put("desc", t.descriptionSnippet.take(140))
                o.put("pub", t.publishedText)
                o.put("fresh", t.freshnessScore)
                o.put("durTxt", t.durationText)
                o.put("meta", t.metaText)
                o.put("views", t.viewCount)
                arr.put(o)
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(CATALOG_KEY, arr.toString())
                .apply()
        } catch (_: Exception) {
        }
    }

    fun buildUserProfile(
        currentTrack: TrackItem?,
        history: List<TrackItem>,
        favorites: List<TrackItem>,
        continueWatching: List<TrackItem>
    ): LocalUserProfile {
        val catW = HashMap<String, Double>()
        val genreW = HashMap<String, Double>()
        val artistW = HashMap<String, Double>()
        val actorW = HashMap<String, Double>()
        val directorW = HashMap<String, Double>()
        val keywordW = HashMap<String, Double>()
        val langW = HashMap<String, Double>()

        fun absorb(raw: TrackItem, weight: Double) {
            if (raw.title.isBlank() || raw.title.equals("Loading...", true)) return
            val t = SmartPlaylistFetcher.enrichTrack(raw)
            if (t.category.isNotBlank()) catW[t.category] = (catW[t.category] ?: 0.0) + weight
            if (t.genre.isNotBlank()) genreW[t.genre] = (genreW[t.genre] ?: 0.0) + weight
            if (t.language.isNotBlank()) langW[t.language] = (langW[t.language] ?: 0.0) + weight

            SmartPlaylistFetcher.extractArtistOrChannel(t.title, t.artist)?.let { artist ->
                artistW[artist] = (artistW[artist] ?: 0.0) + weight * 1.2
            }
            if (t.actor.isNotBlank()) {
                actorW[t.actor] = (actorW[t.actor] ?: 0.0) + weight * 1.4
            }
            if (t.director.isNotBlank()) {
                directorW[t.director] = (directorW[t.director] ?: 0.0) + weight * 1.3
            }
            for (kw in tokenize("${t.title} ${t.descriptionSnippet}")) {
                keywordW[kw] = (keywordW[kw] ?: 0.0) + weight * 0.4
            }
        }

        // Weighted local signals: Current > Continue Watching > Favorites > Recency-decayed History
        currentTrack?.let { absorb(it, 4.5) }
        continueWatching.take(10).forEachIndexed { idx, t ->
            absorb(t, (3.2 - idx * 0.18).coerceAtLeast(1.4))
        }
        favorites.take(30).forEach { absorb(it, 3.0) }
        history.take(40).forEachIndexed { idx, t ->
            absorb(t, (2.4 - idx * 0.05).coerceAtLeast(0.4))
        }

        val anchor = currentTrack?.takeIf { !it.title.equals("Loading...", true) }
            ?: continueWatching.firstOrNull()
            ?: history.firstOrNull()
            ?: favorites.firstOrNull()

        return LocalUserProfile(
            categoryWeights = catW,
            genreWeights = genreW,
            artistWeights = artistW,
            actorWeights = actorW,
            directorWeights = directorW,
            keywordWeights = keywordW,
            topLanguage = langW.maxByOrNull { it.value }?.key ?: "English",
            topCategory = catW.maxByOrNull { it.value }?.key ?: SmartPlaylistFetcher.ContentCategory.MUSIC.name,
            topArtists = artistW.entries.sortedByDescending { it.value }.map { it.key }.take(6),
            topActors = actorW.entries.sortedByDescending { it.value }.map { it.key }.take(6),
            topDirectors = directorW.entries.sortedByDescending { it.value }.map { it.key }.take(4),
            recentAnchor = anchor?.let { SmartPlaylistFetcher.enrichTrack(it) },
            watchedIds = history.map { it.videoId }.toSet(),
            favoriteIds = favorites.map { it.videoId }.toSet()
        )
    }

    /**
     * Computes a unified local-first relevance score combining all 11 signals.
     */
    fun scoreCandidate(
        rawCandidate: TrackItem,
        anchor: TrackItem?,
        profile: LocalUserProfile
    ): Double {
        val c = SmartPlaylistFetcher.enrichTrack(rawCandidate)
        var score = 0.0

        // 1. Category matching
        val catAffinity = profile.categoryWeights[c.category] ?: 0.0
        score += (catAffinity.coerceAtMost(10.0) * 0.30)
        if (anchor != null && anchor.category == c.category) score += 2.2

        // 2. Genre matching
        val genreAffinity = profile.genreWeights[c.genre] ?: 0.0
        score += (genreAffinity.coerceAtMost(10.0) * 0.25)
        if (anchor != null && anchor.genre.isNotBlank() && anchor.genre == c.genre) score += 1.8

        // 3. Artist matching
        val cArtist = SmartPlaylistFetcher.extractArtistOrChannel(c.title, c.artist)
        if (cArtist != null) {
            val artistAffinity = profile.artistWeights[cArtist] ?: 0.0
            score += (artistAffinity.coerceAtMost(12.0) * 0.35)
            val aArtist = anchor?.let { SmartPlaylistFetcher.extractArtistOrChannel(it.title, it.artist) }
            if (aArtist != null && aArtist.equals(cArtist, ignoreCase = true)) score += 3.0
        }

        // 4. Actor matching
        if (c.actor.isNotBlank()) {
            val actorAffinity = profile.actorWeights[c.actor] ?: 0.0
            score += (actorAffinity.coerceAtMost(12.0) * 0.35)
            if (anchor != null && anchor.actor.equals(c.actor, ignoreCase = true)) score += 3.2
        }

        // 5. Director matching
        if (c.director.isNotBlank()) {
            val dirAffinity = profile.directorWeights[c.director] ?: 0.0
            score += (dirAffinity.coerceAtMost(10.0) * 0.35)
            if (anchor != null && anchor.director.equals(c.director, ignoreCase = true)) score += 2.8
        }

        // 6. Title similarity (tokenized Jaccard with anchor)
        if (anchor != null) {
            val jaccard = jaccardSimilarity(tokenize(anchor.title), tokenize(c.title))
            // Reward meaningful similarity without rewarding exact duplicate re-uploads
            score += if (jaccard in 0.12..0.72) jaccard * 3.5 else 0.0
        }

        // 7. Description keywords matching
        val descTokens = tokenize("${c.title} ${c.descriptionSnippet}")
        var kwScore = 0.0
        for (tok in descTokens) {
            kwScore += (profile.keywordWeights[tok] ?: 0.0).coerceAtMost(2.0)
        }
        score += kwScore.coerceAtMost(3.0)

        // 8. Local watch history & 9. User favorites
        if (profile.favoriteIds.contains(c.videoId)) {
            score += 1.2
        } else if (profile.watchedIds.contains(c.videoId)) {
            // Slightly demote already-watched items in discovery shelves so fresh items rise
            score -= 1.8
        }

        // 10. Content freshness
        score += c.freshnessScore * 2.2

        // 11. Popularity metadata (log10 view count)
        if (c.viewCount > 0L) {
            score += log10(c.viewCount.toDouble() + 1.0) * 0.35
        }

        return score
    }

    fun rankCandidates(
        candidates: List<TrackItem>,
        anchor: TrackItem?,
        profile: LocalUserProfile,
        excludeIds: Set<String> = emptySet(),
        limit: Int = 16
    ): List<TrackItem> {
        val dislikedSet = synchronized(dislikedIdsMemory) { dislikedIdsMemory.toSet() }
        val shownSet = synchronized(recentlyShownMemory) { recentlyShownMemory.toSet() }
        val seen = HashSet(excludeIds).apply { addAll(dislikedSet) }
        val unique = mutableListOf<TrackItem>()
        for (item in candidates) {
            if (item.videoId.length == 11 && seen.add(item.videoId)) {
                unique.add(item)
            }
        }
        return unique
            .map { item ->
                var s = scoreCandidate(item, anchor, profile)
                if (item.videoId in shownSet) s -= 4.5
                s += ((item.videoId.hashCode() xor refreshNonce) and 0xFF) / 255.0 * 1.4
                item to s
            }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    /**
     * Generates all 11 Home screen carousels with a local-first instant pass
     * followed by concurrent fresh YouTube enrichment.
     */
    fun loadHomeCarousels(
        context: Context,
        tabKey: String,
        executor: ExecutorService,
        currentTrack: TrackItem?,
        history: List<TrackItem>,
        favorites: List<TrackItem>,
        continueWatching: List<TrackItem>,
        forceRefresh: Boolean = false,
        onSectionReady: (HomeCarouselSection) -> Unit,
        onAllFailed: () -> Unit
    ) {
        val gen = ++homeGeneration
        val profile = buildUserProfile(currentTrack, history, favorites, continueWatching)
        val excludeCurrent = currentTrack?.videoId?.let { setOf(it) } ?: emptySet()

        if (tabKey != "ALL") {
            loadLanguageOrMusicCarousels(context, tabKey, executor, profile, forceRefresh, onSectionReady, onAllFailed)
            return
        }

        // === INSTANT LOCAL-FIRST PASS ===
        val cwTracks = continueWatching.filter { it.isPartiallyWatched }.sortedByDescending { it.lastPlayedAt }.take(12)
        if (cwTracks.isNotEmpty()) {
            onSectionReady(HomeCarouselSection(HomeSectionType.CONTINUE_WATCHING, "Continue Watching", "Pick up where you left off", cwTracks))
        }

        if (history.isNotEmpty()) {
            onSectionReady(HomeCarouselSection(HomeSectionType.RECENTLY_WATCHED, "Recently Watched", "Your latest plays", history.take(12)))
        }

        if (localCatalog.size >= 4) {
            val localRec = rankCandidates(localCatalog, profile.recentAnchor, profile, excludeCurrent, 14)
            if (localRec.isNotEmpty()) {
                onSectionReady(HomeCarouselSection(HomeSectionType.RECOMMENDED_FOR_YOU, "Recommended for You", "Personalized from your history & favorites", localRec))
            }
            val localSim = rankCandidates(localCatalog, profile.recentAnchor, profile, excludeCurrent + profile.watchedIds, 12)
            if (localSim.isNotEmpty()) {
                onSectionReady(HomeCarouselSection(HomeSectionType.SIMILAR_CONTENT, "Similar Content", "Matched by category, genre & keywords", localSim))
            }
        }

        // === CONCURRENT NETWORK ENRICHMENT PASS (5 focused tasks to keep UI fast & avoid throttling) ===
        var anyDelivered = cwTracks.isNotEmpty() || history.isNotEmpty() || localCatalog.isNotEmpty()
        var completedTasks = 0
        val totalTasks = 5
        val lock = Any()

        fun markTaskDone(delivered: Boolean) {
            synchronized(lock) {
                if (delivered) anyDelivered = true
                completedTasks++
                if (completedTasks >= totalTasks && !anyDelivered) {
                    onAllFailed()
                }
            }
        }

        if (forceRefresh) refreshNonce++

        // 1. Recommended for You (Watch history + recent searches + likes + favorites)
        executor.executeIfCurrent(gen) {
            val anchor = profile.recentAnchor
            val raw = mutableListOf<TrackItem>()
            if (anchor != null && anchor.videoId.length == 11) {
                raw.addAll(SmartPlaylistFetcher.fetchYouTubeWatchNext(anchor.videoId, anchor.title, 16).tracks)
            }
            val recentSearch = synchronized(recentSearchesMemory) {
                if (recentSearchesMemory.isNotEmpty()) pickRotated(recentSearchesMemory, 1) else null
            }
            val langPrefix = if (profile.topLanguage == "English") "" else "${profile.topLanguage} "
            val q = recentSearch
                ?: if (profile.topArtists.isNotEmpty()) "${pickRotated(profile.topArtists, 2)} official video"
                else "${langPrefix}official music video 2026"
            raw.addAll(cachedSingleTracks("rec_for_you|$q", q, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 16, forceRefresh))
            raw.addAll(localCatalog)
            indexIntoLocalCatalog(context, raw)
            val ranked = rankCandidates(raw, anchor, profile, excludeCurrent, 16)
            markShown(context, ranked)
            if (ranked.isNotEmpty()) {
                onSectionReady(HomeCarouselSection(HomeSectionType.RECOMMENDED_FOR_YOU, "Recommended for You", "Tailored to your taste", ranked))
            }
            markTaskDone(ranked.isNotEmpty())
        }

        // 2. Trending Videos
        executor.executeIfCurrent(gen) {
            val q = pickRotated(listOf(
                "official music video 2026 trending vevo",
                "new hit music video 2026 official",
                "trending songs 2026 official video"
            ), 1)
            val raw = cachedSingleTracks("tr_now_main|$q", q, SmartPlaylistFetcher.SP_THIS_MONTH_POPULAR, 20, forceRefresh)
            val fresh = applyFreshnessAndAntiRepeat(context, raw, limit = 16)
            indexIntoLocalCatalog(context, fresh)
            if (fresh.isNotEmpty()) {
                onSectionReady(HomeCarouselSection(HomeSectionType.TRENDING_NOW, "Trending Videos", "Fresh trending worldwide", fresh))
            }
            markTaskDone(fresh.isNotEmpty())
        }

        // 3. Popular Music
        executor.executeIfCurrent(gen) {
            val q = pickRotated(listOf(
                "bollywood bangla english hit music video official",
                "popular official music video t-series vevo",
                "coke studio official music video hits"
            ), 2)
            val raw = cachedSingleTracks("pop_mus_main|$q", q, SmartPlaylistFetcher.SP_POPULAR_ALL_TIME, 20, forceRefresh, sortByViews = true)
            val fresh = applyFreshnessAndAntiRepeat(context, raw, limit = 16)
            indexIntoLocalCatalog(context, fresh)
            if (fresh.isNotEmpty()) {
                onSectionReady(HomeCarouselSection(HomeSectionType.POPULAR_MUSIC, "Popular Music", "Top hits now & forever", fresh))
            }
            markTaskDone(fresh.isNotEmpty())
        }

        // 4. Bangla Natok & Dramas
        executor.executeIfCurrent(gen) {
            val q = pickRotated(listOf(
                "new bangla natok 2026 full drama cinemawala cmv",
                "bangla new natok 2026 afran nisho apurba yash rohan",
                "বাংলা নতুন নাটক ২০২৬ full drama"
            ), 3)
            val raw = cachedLongForm("home_bn_natok|$q", q, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 900, 18, forceRefresh, sortByViews = true)
            val fresh = applyFreshnessAndAntiRepeat(context, raw, strictTabKey = "BENGALI", limit = 16)
            indexIntoLocalCatalog(context, fresh)
            if (fresh.isNotEmpty()) {
                onSectionReady(HomeCarouselSection(HomeSectionType.BANGLA_NATOK, "Bangla Natok", "Trending 2026 & top-rated dramas", fresh))
            }
            markTaskDone(fresh.isNotEmpty())
        }

        // 5. Movies & Music Videos
        executor.executeIfCurrent(gen) {
            val q = pickRotated(listOf(
                "bollywood hollywood full movie hd 2026",
                "superhit action full movie hindi english hd",
                "bangla hindi blockbuster full movie hd 2026"
            ), 4)
            val raw = cachedLongForm("home_mov_main|$q", q, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 2400, 18, forceRefresh)
            val fresh = applyFreshnessAndAntiRepeat(context, raw, limit = 16)
            indexIntoLocalCatalog(context, fresh)
            if (fresh.isNotEmpty()) {
                onSectionReady(HomeCarouselSection(HomeSectionType.MOVIES, "Movies", "Full-length features", fresh))
            }
            markTaskDone(fresh.isNotEmpty())
        }
    }

    private fun loadLanguageOrMusicCarousels(
        context: Context,
        tabKey: String,
        executor: ExecutorService,
        profile: LocalUserProfile,
        forceRefresh: Boolean,
        onSectionReady: (HomeCarouselSection) -> Unit,
        onAllFailed: () -> Unit
    ) {
        val gen = homeGeneration
        if (forceRefresh) refreshNonce++
        val strictLangPre = if (tabKey in setOf("BENGALI", "HINDI", "ENGLISH")) tabKey else null
        val localMatches = if (localCatalog.isNotEmpty()) {
            localCatalog.filter { item ->
                (strictLangPre == null || matchesStrictLanguage(item, strictLangPre)) &&
                    item.category == SmartPlaylistFetcher.ContentCategory.MUSIC.name &&
                    (item.durationSec == 0 || item.durationSec in 90..540) &&
                    !SmartPlaylistFetcher.isCompilationOrJukebox(item.title, item.durationSec)
            }.take(14)
        } else emptyList()
        var anyDelivered = false
        if (localMatches.size >= 4) {
            anyDelivered = true
            val quickTitle = when (tabKey) {
                "BENGALI" -> "Latest Bengali Songs"
                "HINDI" -> "Latest Hindi Songs"
                "ENGLISH" -> "Latest English Songs"
                else -> "Latest Releases"
            }
            onSectionReady(HomeCarouselSection(HomeSectionType.TRENDING_NOW, quickTitle, "Fresh official releases", localMatches))
        }
        var done = 0
        val total = 5
        val lock = Any()
        fun finish(ok: Boolean) {
            synchronized(lock) {
                if (ok) anyDelivered = true
                done++
                if (done >= total && !anyDelivered) onAllFailed()
            }
        }

        val strictLang = if (tabKey in setOf("BENGALI", "HINDI", "ENGLISH")) tabKey else null

        data class TabQueries(
            val langLabel: String,
            val newSongQ: String,
            val foreverSongQ: String,
            val mvQ: String,
            val fourthQ: String,
            val fifthQ: String
        )

        val qSet = when (tabKey) {
            "BENGALI" -> TabQueries(
                "Bengali",
                pickRotated(listOf(
                    "বাংলা নতুন গান ২০২৬ official music video",
                    "new bangla song 2026 official music video",
                    "latest bengali song 2026 official video svf cmv"
                ), 1),
                pickRotated(listOf(
                    "coke studio bangla official song",
                    "bangla hit music video tahsan habib wahid imran",
                    "kolkata bengali romantic song official video arijit singh"
                ), 2),
                pickRotated(listOf(
                    "bangla official music video 2026 eagle music g series",
                    "new bangla romantic music video 2026",
                    "trending bangla music video dhaka kolkata 2026"
                ), 3),
                pickRotated(listOf(
                    "new bangla natok 2026 full drama cinemawala cmv",
                    "bangla new natok 2026 afran nisho apurba yash rohan",
                    "বাংলা নতুন নাটক ২০২৬ full drama rangon"
                ), 4),
                pickRotated(listOf(
                    "bangla full movie hd 2026 dhaka kolkata",
                    "new bengali full movie 2026 official",
                    "popular bangla telefilm full drama 2026"
                ), 5)
            )
            "HINDI" -> TabQueries(
                "Hindi",
                pickRotated(listOf(
                    "new bollywood official video song 2026 t-series",
                    "latest hindi song 2026 official music video zee music",
                    "trending hindi romantic song 2026 official"
                ), 1),
                pickRotated(listOf(
                    "bollywood official video song t-series yrf sony music india",
                    "arijit singh shreya ghoshal hindi hit songs official video",
                    "superhit bollywood music videos all time"
                ), 2),
                pickRotated(listOf(
                    "bollywood top music videos 2026 official",
                    "new hindi party dance song 2026 official video",
                    "hindi indie pop music video 2026 official"
                ), 3),
                pickRotated(listOf(
                    "bollywood full movie hindi hd 2026",
                    "new hindi dubbed blockbuster full movie 2026",
                    "latest bollywood movie official trailer 2026"
                ), 4),
                pickRotated(listOf(
                    "popular hindi web series full episode 2026",
                    "trending hindi comedy drama full episode 2026",
                    "hindi podcast interview full episode 2026"
                ), 5)
            )
            "ENGLISH" -> TabQueries(
                "English",
                pickRotated(listOf(
                    "official music video 2026 vevo pop",
                    "new english songs 2026 official music video",
                    "billboard hot hits 2026 official video"
                ), 1),
                pickRotated(listOf(
                    "official music video vevo greatest hits",
                    "global pop rock hits official music video",
                    "top english songs of all time official video"
                ), 2),
                pickRotated(listOf(
                    "trending english music videos 2026 4k",
                    "new hip hop r&b official music video 2026",
                    "indie acoustic english music video 2026"
                ), 3),
                pickRotated(listOf(
                    "english podcast full episode interview 2026",
                    "popular motivational tech podcast full episode 2026",
                    "trending english talk podcast full episode"
                ), 4),
                pickRotated(listOf(
                    "hollywood full movie english hd action thriller",
                    "english official movie trailers 2026",
                    "popular english documentary full hd"
                ), 5)
            )
            else -> TabQueries(
                "Global Music",
                pickRotated(listOf(
                    "new music releases 2026 official music video",
                    "latest official music video 2026 vevo",
                    "fresh global songs 2026 official video"
                ), 1),
                pickRotated(listOf(
                    "official music video vevo t-series global hits",
                    "worldwide top songs official music video",
                    "greatest global pop hits official video"
                ), 2),
                pickRotated(listOf(
                    "global trending songs 2026 official video",
                    "international music videos 2026 chart",
                    "coke studio official live music video"
                ), 3),
                pickRotated(listOf(
                    "music podcast interview full episode 2026",
                    "trending podcasts full episode 2026",
                    "tiny desk concert acoustic live session"
                ), 4),
                pickRotated(listOf(
                    "acoustic unplugged official music video",
                    "live concert performance official hd",
                    "chill lo-fi acoustic session official"
                ), 5)
            )
        }

        // Section 1: Latest Releases / Latest Language Songs (with automatic fallback if monthly pool is sparse)
        executor.executeIfCurrent(gen) {
            var raw = cachedSingleTracks("tab_new|$tabKey|${qSet.newSongQ}", qSet.newSongQ, SmartPlaylistFetcher.SP_THIS_MONTH_POPULAR, 22, forceRefresh)
            if (raw.size < 4) {
                raw = cachedSingleTracks("tab_new_yr|$tabKey|${qSet.newSongQ}", qSet.newSongQ, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 22, forceRefresh)
            }
            val t = applyFreshnessAndAntiRepeat(context, raw, strictTabKey = strictLang, limit = 16)
            indexIntoLocalCatalog(context, t)
            val title = if (tabKey == "MUSIC") "Latest Releases" else "Latest ${qSet.langLabel} Songs"
            if (t.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.TRENDING_NOW, title, "Fresh official releases", t))
            finish(t.isNotEmpty())
        }

        // Section 2: Trending / Popular Music
        executor.executeIfCurrent(gen) {
            val raw = cachedSingleTracks("tab_pop|$tabKey|${qSet.foreverSongQ}", qSet.foreverSongQ, SmartPlaylistFetcher.SP_POPULAR_ALL_TIME, 22, forceRefresh, sortByViews = true)
            val t = applyFreshnessAndAntiRepeat(context, raw, strictTabKey = strictLang, limit = 16)
            indexIntoLocalCatalog(context, t)
            val title = when (tabKey) {
                "MUSIC" -> "Trending & Global Music"
                "ENGLISH" -> "Global Hits"
                "HINDI" -> "Bollywood Popular Music"
                else -> "Popular ${qSet.langLabel} Music"
            }
            if (t.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.POPULAR_MUSIC, title, "Top hits & fan favorites", t))
            finish(t.isNotEmpty())
        }

        // Section 3: Top Music Videos
        executor.executeIfCurrent(gen) {
            val raw = cachedSingleTracks("tab_mv|$tabKey|${qSet.mvQ}", qSet.mvQ, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 22, forceRefresh, sortByViews = true)
            val t = applyFreshnessAndAntiRepeat(context, raw, strictTabKey = strictLang, limit = 16)
            indexIntoLocalCatalog(context, t)
            val title = if (tabKey == "MUSIC") "Popular Music Videos" else "Top ${qSet.langLabel} Music Videos"
            if (t.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.MUSIC_VIDEOS, title, "Most watched music videos", t))
            finish(t.isNotEmpty())
        }

        // Section 4: Natok (Bengali) / Podcasts (Music & English) / Movies (Hindi)
        executor.executeIfCurrent(gen) {
            val minDur = when (tabKey) {
                "HINDI" -> 1800
                "BENGALI" -> 900
                else -> 600
            }
            val raw = cachedLongForm("tab_4th|$tabKey|${qSet.fourthQ}", qSet.fourthQ, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, minDur, 20, forceRefresh)
            val t = applyFreshnessAndAntiRepeat(context, raw, strictTabKey = strictLang, limit = 16)
            indexIntoLocalCatalog(context, t)
            val (secType, title, sub) = when (tabKey) {
                "BENGALI" -> Triple(HomeSectionType.BANGLA_NATOK, "Bangla Natok & Dramas", "Latest full episodes")
                "HINDI" -> Triple(HomeSectionType.MOVIES, "Hindi Movies & Trailers", "Bollywood cinema")
                "ENGLISH" -> Triple(HomeSectionType.BANGLA_NATOK, "English Podcasts", "Trending full episodes")
                else -> Triple(HomeSectionType.MOVIES, "Podcasts & Live Sessions", "Trending episodes & concerts")
            }
            if (t.isNotEmpty()) onSectionReady(HomeCarouselSection(secType, title, sub, t))
            finish(t.isNotEmpty())
        }

        // Section 5: Trending Extras
        executor.executeIfCurrent(gen) {
            val raw = if (tabKey == "MUSIC") {
                cachedSingleTracks("tab_5th|$tabKey|${qSet.fifthQ}", qSet.fifthQ, SmartPlaylistFetcher.SP_POPULAR_ALL_TIME, 20, forceRefresh, sortByViews = true)
            } else {
                cachedLongForm("tab_5th|$tabKey|${qSet.fifthQ}", qSet.fifthQ, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 900, 20, forceRefresh)
            }
            val t = applyFreshnessAndAntiRepeat(context, raw, strictTabKey = strictLang, limit = 16)
            indexIntoLocalCatalog(context, t)
            val (secType, title, sub) = when (tabKey) {
                "BENGALI" -> Triple(HomeSectionType.MOVIES, "Trending Bengali Movies & Telefilms", "Popular full-length")
                "HINDI" -> Triple(HomeSectionType.BANGLA_NATOK, "Trending Hindi Videos & Shows", "Popular in Hindi")
                "ENGLISH" -> Triple(HomeSectionType.MOVIES, "Popular English Movies & Docs", "Featured full-length")
                else -> Triple(HomeSectionType.BANGLA_NATOK, "Acoustic & Unplugged", "Relaxing live sessions")
            }
            if (t.isNotEmpty()) onSectionReady(HomeCarouselSection(secType, title, sub, t))
            finish(t.isNotEmpty())
        }
    }

    /**
     * Standard YouTube-style vertical Home feed for ALL and every Home category chip
     * (ALL, BENGALI, HINDI, ENGLISH, MOVIES, DRAMA, PODCASTS, NEWS).
     */
    fun loadHomeVerticalFeed(
        context: Context,
        chipKey: String,
        executor: ExecutorService,
        currentTrack: TrackItem?,
        history: List<TrackItem>,
        favorites: List<TrackItem>,
        continueWatching: List<TrackItem>,
        forceRefresh: Boolean = false,
        onItemsReady: (List<TrackItem>, Boolean) -> Unit,
        onError: () -> Unit
    ) {
        val gen = ++homeGeneration
        if (forceRefresh) refreshNonce++
        val profile = buildUserProfile(currentTrack, history, favorites, continueWatching)
        val excludeCurrent = currentTrack?.videoId?.let { setOf(it) } ?: emptySet()

        if (localCatalog.size >= 4) {
            val localPool = when (chipKey) {
                "BENGALI", "HINDI", "ENGLISH" -> localCatalog.filter { matchesStrictLanguage(it, chipKey) }
                "MOVIES" -> localCatalog.filter { it.category == SmartPlaylistFetcher.ContentCategory.MOVIE.name }
                "DRAMA" -> localCatalog.filter { it.category == SmartPlaylistFetcher.ContentCategory.NATOK_DRAMA.name }
                "PODCASTS" -> localCatalog.filter { it.category == SmartPlaylistFetcher.ContentCategory.PODCAST.name }
                "NEWS" -> localCatalog.filter { it.category == SmartPlaylistFetcher.ContentCategory.NEWS.name }
                else -> localCatalog.toList()
            }
            val instant = rankCandidates(localPool, profile.recentAnchor, profile, excludeCurrent, 20)
            if (instant.size >= 4) {
                onItemsReady(instant, true)
            }
        }

        executor.executeIfCurrent(gen) {
            val fresh: List<TrackItem> = when (chipKey) {
                "ALL" -> {
                    val anchor = profile.recentAnchor
                    val personalized = mutableListOf<TrackItem>()
                    if (anchor != null && anchor.videoId.length == 11) {
                        personalized.addAll(SmartPlaylistFetcher.fetchYouTubeWatchNext(anchor.videoId, anchor.title, 12).tracks)
                    }
                    val recentSearch = synchronized(recentSearchesMemory) {
                        if (recentSearchesMemory.isNotEmpty()) pickRotated(recentSearchesMemory, 1) else null
                    }
                    val trendQ = recentSearch ?: pickRotated(listOf(
                        "official music video 2026 trending vevo",
                        "new hit songs 2026 official music video",
                        "popular official music video t-series vevo"
                    ), 1)
                    val trending = cachedSingleTracks("home_v_trend|$trendQ", trendQ, SmartPlaylistFetcher.SP_THIS_MONTH_POPULAR, 14, forceRefresh)
                    val natokQ = pickRotated(listOf(
                        "new bangla natok 2026 full drama cinemawala cmv",
                        "bangla new natok 2026 afran nisho apurba yash rohan"
                    ), 2)
                    val dramas = cachedLongForm("home_v_drama|$natokQ", natokQ, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 900, 10, forceRefresh)
                    val movieQ = pickRotated(listOf(
                        "bollywood hollywood full movie hd 2026",
                        "superhit action full movie hindi english hd"
                    ), 3)
                    val movies = cachedLongForm("home_v_movie|$movieQ", movieQ, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 2400, 8, forceRefresh)
                    val combined = interleave(personalized, trending, dramas, movies)
                    val ranked = rankCandidates(combined + localCatalog, anchor, profile, excludeCurrent, 28)
                    applyFreshnessAndAntiRepeat(context, if (ranked.size >= 8) ranked else combined, excludeIds = excludeCurrent, limit = 26)
                }
                "BENGALI" -> {
                    val q1 = pickRotated(listOf("বাংলা নতুন গান ২০২৬ official music video", "new bangla song 2026 official music video"), 1)
                    val q2 = pickRotated(listOf("new bangla natok 2026 full drama cinemawala cmv", "bangla new natok 2026 afran nisho apurba"), 2)
                    val q3 = "coke studio bangla official song"
                    val songs = cachedSingleTracks("home_v_bn_s|$q1", q1, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 12, forceRefresh)
                    val natoks = cachedLongForm("home_v_bn_n|$q2", q2, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 900, 10, forceRefresh)
                    val hits = cachedSingleTracks("home_v_bn_h|$q3", q3, SmartPlaylistFetcher.SP_POPULAR_ALL_TIME, 8, forceRefresh, sortByViews = true)
                    val merged = interleave(songs, natoks, hits)
                    applyFreshnessAndAntiRepeat(context, merged, strictTabKey = "BENGALI", excludeIds = excludeCurrent, limit = 26)
                }
                "HINDI" -> {
                    val q1 = pickRotated(listOf("new bollywood official video song 2026 t-series", "latest hindi song 2026 official music video"), 1)
                    val q2 = pickRotated(listOf("bollywood full movie hindi hd 2026", "arijit singh shreya ghoshal hindi hit songs official video"), 2)
                    val s1 = cachedSingleTracks("home_v_hi_1|$q1", q1, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 14, forceRefresh)
                    val s2 = cachedSearch("home_v_hi_2|$q2", q2, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 12, forceRefresh)
                    val merged = interleave(s1, s2)
                    applyFreshnessAndAntiRepeat(context, merged, strictTabKey = "HINDI", excludeIds = excludeCurrent, limit = 26)
                }
                "ENGLISH" -> {
                    val q1 = pickRotated(listOf("official music video 2026 vevo pop", "billboard hot hits 2026 official video"), 1)
                    val q2 = pickRotated(listOf("hollywood action full movie english hd", "official music video vevo greatest hits"), 2)
                    val s1 = cachedSingleTracks("home_v_en_1|$q1", q1, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 14, forceRefresh)
                    val s2 = cachedSearch("home_v_en_2|$q2", q2, SmartPlaylistFetcher.SP_POPULAR_ALL_TIME, 12, forceRefresh)
                    val merged = interleave(s1, s2)
                    applyFreshnessAndAntiRepeat(context, merged, strictTabKey = "ENGLISH", excludeIds = excludeCurrent, limit = 26)
                }
                else -> fetchCategoryList(context, chipKey, forceRefresh)
            }

            if (gen != homeGeneration) return@executeIfCurrent
            if (fresh.isNotEmpty()) {
                indexIntoLocalCatalog(context, fresh)
                onItemsReady(fresh, false)
            } else {
                onError()
            }
        }
    }

    /**
     * Dedicated YT Music hub tab with horizontal carousels for:
     * MUSIC (All Music), BENGALI, HINDI, ENGLISH, RELAX, WORKOUT.
     */
    /**
     * Powers the default YouTube Music Premium-style Home page:
     * - Quick picks (4-row swipeable song grid)
     * - Listen again (partially watched + recent history)
     * - Trending hits & Popular music (square YT Music cards)
     * - Recommended music videos, Bangla Natok, Movies (16:9 shelves)
     * Supports all mood/category pills: ALL, RELAX, ENERGIZE, WORKOUT, BENGALI, HINDI, ENGLISH, PODCASTS, DRAMA, MOVIES.
     */
    fun loadYtMusicPremiumHome(
        context: Context,
        chipKey: String,
        executor: ExecutorService,
        currentTrack: TrackItem?,
        history: List<TrackItem>,
        favorites: List<TrackItem>,
        continueWatching: List<TrackItem>,
        forceRefresh: Boolean = false,
        onSectionReady: (HomeCarouselSection) -> Unit,
        onAllFailed: () -> Unit
    ) {
        when (chipKey) {
            "ALL" -> {
                val gen = ++homeGeneration
                val profile = buildUserProfile(currentTrack, history, favorites, continueWatching)
                val excludeCurrent = currentTrack?.videoId?.let { setOf(it) } ?: emptySet()

                // 1. Instant Listen Again (Continue + History combined like YT Music Premium)
                val cwTracks = continueWatching.filter { it.isPartiallyWatched }.sortedByDescending { it.lastPlayedAt }
                val listenAgain = (cwTracks + history).distinctBy { it.videoId }.take(14)
                if (listenAgain.isNotEmpty()) {
                    onSectionReady(
                        HomeCarouselSection(
                            HomeSectionType.CONTINUE_WATCHING,
                            "Listen again",
                            "JUMP BACK IN",
                            listenAgain
                        )
                    )
                }

                // Instant local Quick Picks while fresh tracks load
                if (localCatalog.size >= 4) {
                    val localQuick = rankCandidates(localCatalog, profile.recentAnchor, profile, excludeCurrent, 16)
                    if (localQuick.size >= 4) {
                        onSectionReady(
                            HomeCarouselSection(
                                HomeSectionType.RECOMMENDED_FOR_YOU,
                                "Quick picks",
                                "START RADIO FROM A SONG",
                                localQuick
                            )
                        )
                    }
                }

                var anyDelivered = listenAgain.isNotEmpty() || localCatalog.size >= 4
                var completedTasks = 0
                val totalTasks = 5
                val lock = Any()
                fun markDone(ok: Boolean) {
                    synchronized(lock) {
                        if (ok) anyDelivered = true
                        completedTasks++
                        if (completedTasks >= totalTasks && !anyDelivered) onAllFailed()
                    }
                }

                if (forceRefresh) refreshNonce++

                // Task 1: Quick Picks (personalized mix of WatchNext + top artists + popular singles)
                executor.executeIfCurrent(gen) {
                    val anchor = profile.recentAnchor
                    val raw = mutableListOf<TrackItem>()
                    if (anchor != null && anchor.videoId.length == 11) {
                        raw.addAll(
                            SmartPlaylistFetcher.fetchYouTubeWatchNext(anchor.videoId, anchor.title, 16)
                                .tracks.filter { !SmartPlaylistFetcher.isCompilationOrJukebox(it.title, it.durationSec) }
                        )
                    }
                    val recentSearch = synchronized(recentSearchesMemory) {
                        if (recentSearchesMemory.isNotEmpty()) pickRotated(recentSearchesMemory, 1) else null
                    }
                    val langPrefix = if (profile.topLanguage == "English") "" else "${profile.topLanguage} "
                    val q = recentSearch
                        ?: if (profile.topArtists.isNotEmpty()) "${pickRotated(profile.topArtists, 2)} official song"
                        else "${langPrefix}hit songs 2026 official music video"
                    raw.addAll(cachedSingleTracks("ytm_qp|$q", q, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 16, forceRefresh))
                    raw.addAll(localCatalog.filter { !SmartPlaylistFetcher.isCompilationOrJukebox(it.title, it.durationSec) })
                    indexIntoLocalCatalog(context, raw)
                    val ranked = rankCandidates(raw, anchor, profile, excludeCurrent, 16)
                    markShown(context, ranked)
                    if (ranked.isNotEmpty()) {
                        onSectionReady(
                            HomeCarouselSection(
                                HomeSectionType.RECOMMENDED_FOR_YOU,
                                "Quick picks",
                                "START RADIO FROM A SONG",
                                ranked
                            )
                        )
                    }
                    markDone(ranked.isNotEmpty())
                }

                // Task 2: Trending Hits (Square YT Music cards)
                executor.executeIfCurrent(gen) {
                    val q = pickRotated(listOf(
                        "trending songs 2026 official music video",
                        "new hit songs 2026 official video vevo t-series",
                        "top global music hits 2026 official"
                    ), 1)
                    val raw = cachedSingleTracks("ytm_trend|$q", q, SmartPlaylistFetcher.SP_THIS_MONTH_POPULAR, 18, forceRefresh)
                    val fresh = applyFreshnessAndAntiRepeat(context, raw, limit = 14)
                    indexIntoLocalCatalog(context, fresh)
                    if (fresh.isNotEmpty()) {
                        onSectionReady(
                            HomeCarouselSection(
                                HomeSectionType.TRENDING_NOW,
                                "Trending songs",
                                "CHARTS & NEW RELEASES",
                                fresh
                            )
                        )
                    }
                    markDone(fresh.isNotEmpty())
                }

                // Task 3: Popular Hits (Bangla, Hindi & English mix — Square cards)
                executor.executeIfCurrent(gen) {
                    val q = pickRotated(listOf(
                        "bollywood bangla english hit song official video",
                        "coke studio bangla arijit singh official music video",
                        "superhit romantic songs official music video"
                    ), 2)
                    val raw = cachedSingleTracks("ytm_pop|$q", q, SmartPlaylistFetcher.SP_POPULAR_ALL_TIME, 18, forceRefresh, sortByViews = true)
                    val fresh = applyFreshnessAndAntiRepeat(context, raw, limit = 14)
                    indexIntoLocalCatalog(context, fresh)
                    if (fresh.isNotEmpty()) {
                        onSectionReady(
                            HomeCarouselSection(
                                HomeSectionType.POPULAR_MUSIC,
                                "Mixed for you",
                                "POPULAR HITS",
                                fresh
                            )
                        )
                    }
                    markDone(fresh.isNotEmpty())
                }

                // Task 4: Recommended Music Videos (16:9 wide cards)
                executor.executeIfCurrent(gen) {
                    val q = pickRotated(listOf(
                        "official music video 4k 2026 vevo t-series",
                        "new bangla hindi english official music video 2026"
                    ), 3)
                    val raw = cachedSingleTracks("ytm_mv|$q", q, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 16, forceRefresh)
                    val fresh = applyFreshnessAndAntiRepeat(context, raw, limit = 14)
                    indexIntoLocalCatalog(context, fresh)
                    if (fresh.isNotEmpty()) {
                        onSectionReady(
                            HomeCarouselSection(
                                HomeSectionType.MUSIC_VIDEOS,
                                "Recommended music videos",
                                "WATCH OFFICIAL VIDEOS",
                                fresh
                            )
                        )
                    }
                    markDone(fresh.isNotEmpty())
                }

                // Task 5: Bangla Natok & Movies shelf (16:9 wide cards)
                executor.executeIfCurrent(gen) {
                    val q = pickRotated(listOf(
                        "new bangla natok 2026 full drama cinemawala cmv",
                        "bangla new natok 2026 afran nisho apurba"
                    ), 4)
                    val raw = cachedLongForm("ytm_natok|$q", q, SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 900, 14, forceRefresh, sortByViews = true)
                    val fresh = applyFreshnessAndAntiRepeat(context, raw, strictTabKey = "BENGALI", limit = 12)
                    indexIntoLocalCatalog(context, fresh)
                    if (fresh.isNotEmpty()) {
                        onSectionReady(
                            HomeCarouselSection(
                                HomeSectionType.BANGLA_NATOK,
                                "Bangla Natok & Dramas",
                                "TRENDING EPISODES",
                                fresh
                            )
                        )
                    }
                    markDone(fresh.isNotEmpty())
                }
            }
            "ENERGIZE" -> {
                val gen = ++homeGeneration
                if (forceRefresh) refreshNonce++
                var done = 0
                var delivered = false
                val lock = Any()
                fun mark(ok: Boolean) {
                    synchronized(lock) {
                        if (ok) delivered = true
                        done++
                        if (done >= 3 && !delivered) onAllFailed()
                    }
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedSingleTracks("ytm_en_1", "upbeat feel good pop party official music video", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 16, forceRefresh)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.RECOMMENDED_FOR_YOU, "Energize quick picks", "FEEL GOOD VIBES", list))
                    mark(list.isNotEmpty())
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedSingleTracks("ytm_en_2", "bollywood punjabi upbeat dance song official video", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 16, forceRefresh)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.TRENDING_NOW, "Party & Dance Hits", "BOOST YOUR MOOD", list))
                    mark(list.isNotEmpty())
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedSingleTracks("ytm_en_3", "pop rock energetic hits official music video vevo", SmartPlaylistFetcher.SP_POPULAR_ALL_TIME, 16, forceRefresh, sortByViews = true)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.MUSIC_VIDEOS, "High-Energy Videos", "NON-STOP RHYTHM", list))
                    mark(list.isNotEmpty())
                }
            }
            "PODCASTS" -> {
                val gen = ++homeGeneration
                if (forceRefresh) refreshNonce++
                var done = 0
                var delivered = false
                val lock = Any()
                fun mark(ok: Boolean) {
                    synchronized(lock) {
                        if (ok) delivered = true
                        done++
                        if (done >= 2 && !delivered) onAllFailed()
                    }
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedLongForm("ytm_pod_1", "popular podcast interview full episode 2026", SmartPlaylistFetcher.SP_THIS_MONTH_POPULAR, 600, 16, forceRefresh)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.RECOMMENDED_FOR_YOU, "Top podcasts", "POPULAR EPISODES", list))
                    mark(list.isNotEmpty())
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedLongForm("ytm_pod_2", "motivational career tech podcast interview full episode", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 600, 14, forceRefresh)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.MUSIC_VIDEOS, "Deep dives & talks", "LEARN & GROW", list))
                    mark(list.isNotEmpty())
                }
            }
            "DRAMA" -> {
                val gen = ++homeGeneration
                if (forceRefresh) refreshNonce++
                var done = 0
                var delivered = false
                val lock = Any()
                fun mark(ok: Boolean) {
                    synchronized(lock) {
                        if (ok) delivered = true
                        done++
                        if (done >= 2 && !delivered) onAllFailed()
                    }
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedLongForm("ytm_dra_1", "new bangla natok 2026 full drama cinemawala cmv", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 900, 16, forceRefresh)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.BANGLA_NATOK, "Trending Bangla Natok", "FULL EPISODES", list))
                    mark(list.isNotEmpty())
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedLongForm("ytm_dra_2", "latest pakistani korean drama full episode 2026", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 900, 14, forceRefresh)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.MOVIES, "Popular Asian Dramas", "WATCH NOW", list))
                    mark(list.isNotEmpty())
                }
            }
            "MOVIES" -> {
                val gen = ++homeGeneration
                if (forceRefresh) refreshNonce++
                var done = 0
                var delivered = false
                val lock = Any()
                fun mark(ok: Boolean) {
                    synchronized(lock) {
                        if (ok) delivered = true
                        done++
                        if (done >= 2 && !delivered) onAllFailed()
                    }
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedLongForm("ytm_mov_1", "bollywood superhit full movie hindi hd 2026", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 2400, 14, forceRefresh)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.MOVIES, "Bollywood Full Movies", "FULL-LENGTH HD", list))
                    mark(list.isNotEmpty())
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedLongForm("ytm_mov_2", "hollywood action full movie english hd", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 2400, 14, forceRefresh)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.SIMILAR_CONTENT, "Hollywood & Action", "FEATURE FILMS", list))
                    mark(list.isNotEmpty())
                }
            }
            else -> {
                // RELAX, WORKOUT, BENGALI, HINDI, ENGLISH -> reuse dedicated music carousels
                loadMusicCarousels(
                    context = context,
                    musicChipKey = chipKey,
                    executor = executor,
                    currentTrack = currentTrack,
                    history = history,
                    favorites = favorites,
                    continueWatching = continueWatching,
                    forceRefresh = forceRefresh,
                    onSectionReady = onSectionReady,
                    onAllFailed = onAllFailed
                )
            }
        }
    }

    fun loadMusicCarousels(
        context: Context,
        musicChipKey: String,
        executor: ExecutorService,
        currentTrack: TrackItem?,
        history: List<TrackItem>,
        favorites: List<TrackItem>,
        continueWatching: List<TrackItem>,
        forceRefresh: Boolean = false,
        onSectionReady: (HomeCarouselSection) -> Unit,
        onAllFailed: () -> Unit
    ) {
        val gen = ++homeGeneration
        val profile = buildUserProfile(currentTrack, history, favorites, continueWatching)
        when (musicChipKey) {
            "RELAX" -> {
                if (forceRefresh) refreshNonce++
                var done = 0
                var delivered = false
                val lock = Any()
                fun mark(ok: Boolean) {
                    synchronized(lock) {
                        if (ok) delivered = true
                        done++
                        if (done >= 3 && !delivered) onAllFailed()
                    }
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedSingleTracks("mus_relax_1", "acoustic chill official music video song", SmartPlaylistFetcher.SP_POPULAR_ALL_TIME, 16, forceRefresh, sortByViews = true)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.TRENDING_NOW, "Acoustic & Chill", "Soft melodies to unwind", list))
                    mark(list.isNotEmpty())
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedSingleTracks("mus_relax_2", "unplugged romantic song bangla hindi english official", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 16, forceRefresh)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.POPULAR_MUSIC, "Unplugged Sessions", "Calm vocal performances", list))
                    mark(list.isNotEmpty())
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedSingleTracks("mus_relax_3", "lofi soft instrumental relaxing music video", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 16, forceRefresh)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.MUSIC_VIDEOS, "Lo-Fi & Soft Beats", "Background focus & calm", list))
                    mark(list.isNotEmpty())
                }
            }
            "WORKOUT" -> {
                if (forceRefresh) refreshNonce++
                var done = 0
                var delivered = false
                val lock = Any()
                fun mark(ok: Boolean) {
                    synchronized(lock) {
                        if (ok) delivered = true
                        done++
                        if (done >= 3 && !delivered) onAllFailed()
                    }
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedSingleTracks("mus_work_1", "energetic hip hop pop workout official music video", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 16, forceRefresh, sortByViews = true)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.TRENDING_NOW, "High Energy Hits", "Power up your session", list))
                    mark(list.isNotEmpty())
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedSingleTracks("mus_work_2", "edm electronic dance hit official music video", SmartPlaylistFetcher.SP_POPULAR_ALL_TIME, 16, forceRefresh, sortByViews = true)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.POPULAR_MUSIC, "Cardio & Running Beats", "Fast tempo anthems", list))
                    mark(list.isNotEmpty())
                }
                executor.executeIfCurrent(gen) {
                    val list = cachedSingleTracks("mus_work_3", "bollywood punjabi party dance hit official video", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 16, forceRefresh)
                    if (list.isNotEmpty()) onSectionReady(HomeCarouselSection(HomeSectionType.MUSIC_VIDEOS, "Desi Pump-Up Mix", "High-tempo Bollywood & Punjabi", list))
                    mark(list.isNotEmpty())
                }
            }
            else -> {
                loadLanguageOrMusicCarousels(
                    context = context,
                    tabKey = musicChipKey,
                    executor = executor,
                    profile = profile,
                    forceRefresh = forceRefresh,
                    onSectionReady = onSectionReady,
                    onAllFailed = onAllFailed
                )
            }
        }
    }

    fun fetchCategoryList(context: Context, key: String, forceRefresh: Boolean = false): List<TrackItem> {
        val list = when (key) {
            "MOVIES" -> interleave(
                cachedLongForm("cat_mov_en", "hollywood action full movie english hd", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 2400, 8, forceRefresh),
                cachedLongForm("cat_mov_hi", "bollywood superhit full movie hindi hd 2026", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 2400, 8, forceRefresh),
                cachedLongForm("cat_mov_bn", "bangla full movie hd 2026", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 2400, 8, forceRefresh)
            ).take(22)
            "DRAMA" -> interleave(
                cachedLongForm("cat_dra_bn", "new bangla natok 2026 full drama", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 900, 10, forceRefresh),
                cachedLongForm("cat_dra_pk", "latest pakistani drama 2026 full episode", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 900, 6, forceRefresh),
                cachedLongForm("cat_dra_kr", "korean drama full episode english sub", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 900, 6, forceRefresh)
            ).take(22)
            "PODCASTS" -> cachedLongForm("cat_pod", "popular podcast interview full episode 2026", SmartPlaylistFetcher.SP_THIS_MONTH_POPULAR, 600, 20, forceRefresh)
            "NEWS" -> cachedSearch("cat_news", "breaking world news bangla news today", SmartPlaylistFetcher.SP_THIS_MONTH_VIDEO, 20, forceRefresh)
            "RELAX" -> cachedSingleTracks("cat_relax", "acoustic chill official music video song", SmartPlaylistFetcher.SP_POPULAR_ALL_TIME, 20, forceRefresh, sortByViews = true)
            "WORKOUT" -> cachedSingleTracks("cat_workout", "energetic hip hop pop workout official music video", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 20, forceRefresh, sortByViews = true)
            else -> cachedSingleTracks("cat_def", "official music video 2026", SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, 20, forceRefresh)
        }
        indexIntoLocalCatalog(context, list)
        return list
    }

    /**
     * Powers all 9 Player recommendation sections + standard YouTube Watch-Next ("ALL").
     */
    fun fetchPlayerSection(
        context: Context,
        type: PlayerSectionType,
        anchorRaw: TrackItem?,
        history: List<TrackItem>,
        favorites: List<TrackItem>,
        continueWatching: List<TrackItem>,
        scrapedRelated: List<TrackItem>
    ): List<TrackItem> {
        val anchor = anchorRaw?.let { SmartPlaylistFetcher.enrichTrack(it) }
        val profile = buildUserProfile(anchor, history, favorites, continueWatching)
        val videoId = anchor?.videoId.orEmpty()
        val title = anchor?.title.orEmpty()
        val artist = anchor?.artist.orEmpty()
        val exclude = if (videoId.isNotBlank()) setOf(videoId) else emptySet()
        val lang = anchor?.language?.ifBlank { profile.topLanguage } ?: profile.topLanguage
        val langPrefix = if (lang == "English") "" else "$lang "

        val fetched = when (type) {
            PlayerSectionType.ALL -> {
                val wn = if (videoId.length == 11) SmartPlaylistFetcher.fetchYouTubeWatchNext(videoId, title, 20).tracks else emptyList()
                val q = anchor?.let { SmartPlaylistFetcher.buildSmartQuery(it.title, it.artist).second } ?: "official music video 2026"
                val isMusic = anchor?.category == SmartPlaylistFetcher.ContentCategory.MUSIC.name
                val topicMatches = if (wn.size < 10) {
                    SmartPlaylistFetcher.searchYouTube(q, exclude, 14, singleTrackOnly = isMusic)
                } else emptyList()
                val merged = SmartPlaylistFetcher.filterDuplicateSongTitles(title, wn + scrapedRelated + topicMatches)
                applyFreshnessAndAntiRepeat(context, merged, excludeIds = exclude, limit = 20)
            }

            PlayerSectionType.RECOMMENDED_FOR_YOU -> {
                val q = if (profile.topArtists.isNotEmpty()) "${profile.topArtists.first()} official music video" else "${langPrefix}official music video 2026"
                val net = SmartPlaylistFetcher.searchYouTube(q, exclude, 16, sp = SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, singleTrackOnly = true)
                rankCandidates(net + localCatalog, anchor, profile, exclude, 18)
            }

            PlayerSectionType.MORE_FROM_THIS_ARTIST -> {
                val artistName = anchor?.let { SmartPlaylistFetcher.extractArtistOrChannel(it.title, it.artist) }
                    ?: profile.topArtists.firstOrNull()
                    ?: "Popular Artists"
                val net = SmartPlaylistFetcher.searchYouTube("$artistName official music video", exclude, 18, singleTrackOnly = true, sortByViews = true)
                SmartPlaylistFetcher.filterDuplicateSongTitles(title, net)
            }

            PlayerSectionType.MORE_FROM_THIS_ACTOR -> {
                val actorName = anchor?.actor?.ifBlank { null } ?: profile.topActors.firstOrNull()
                val q = if (actorName != null) {
                    when (lang) {
                        "Bengali" -> "$actorName new bangla natok full drama"
                        "Hindi" -> "$actorName bollywood full movie scenes"
                        "Korean" -> "$actorName korean drama full episode"
                        else -> "$actorName movie drama full"
                    }
                } else {
                    when (lang) {
                        "Bengali" -> "Afran Nisho Mosharraf Karim Apurba new bangla natok 2026"
                        "Hindi" -> "Shah Rukh Khan Ranbir Kapoor bollywood movie"
                        else -> "popular movie actors best drama"
                    }
                }
                SmartPlaylistFetcher.searchYouTube(q, exclude, 18, sp = SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR)
            }

            PlayerSectionType.SIMILAR_MOVIES -> {
                val genre = anchor?.genre?.takeIf { it.isNotBlank() && it != "Popular" }.orEmpty()
                val q = when (lang) {
                    "Bengali" -> "$genre bangla full movie hd 2026".trim()
                    "Hindi" -> "$genre bollywood full movie hindi hd 2026".trim()
                    else -> "$genre hollywood full movie english hd".trim()
                }
                SmartPlaylistFetcher.searchYouTube(q, exclude, 18, sp = SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, minDurationSec = 2400)
            }

            PlayerSectionType.SIMILAR_NATOKS -> {
                val actorOrDir = anchor?.actor?.ifBlank { anchor.director }.orEmpty()
                val q = if (actorOrDir.isNotBlank()) "$actorOrDir new bangla natok 2026 full drama" else "new bangla natok 2026 full drama"
                SmartPlaylistFetcher.searchYouTube(q, exclude, 18, sp = SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, minDurationSec = 900)
            }

            PlayerSectionType.RELATED_MUSIC -> {
                val q = if (artist.isNotBlank() && !artist.equals("YT Player", true)) {
                    "$artist ${langPrefix}official music video"
                } else {
                    "${langPrefix}official music video 2026"
                }
                val net = SmartPlaylistFetcher.searchYouTube(q, exclude, 18, singleTrackOnly = true)
                SmartPlaylistFetcher.filterDuplicateSongTitles(title, net)
            }

            PlayerSectionType.BECAUSE_YOU_WATCHED -> {
                val recent = history.firstOrNull { it.videoId != videoId } ?: anchor
                val q = recent?.let { SmartPlaylistFetcher.buildSmartQuery(it.title, it.artist).second } ?: "${langPrefix}official music video 2026"
                val isMusic = recent?.category == SmartPlaylistFetcher.ContentCategory.MUSIC.name
                val net = SmartPlaylistFetcher.searchYouTube(q, exclude, 16, singleTrackOnly = isMusic)
                rankCandidates(net + localCatalog, recent, profile, exclude, 18)
            }

            PlayerSectionType.TRENDING_NOW -> {
                val cat = anchor?.category ?: profile.topCategory
                val isMusic = cat == SmartPlaylistFetcher.ContentCategory.MUSIC.name
                val q = when (cat) {
                    SmartPlaylistFetcher.ContentCategory.NATOK_DRAMA.name -> "new bangla natok 2026 full drama"
                    SmartPlaylistFetcher.ContentCategory.MOVIE.name -> "new ${langPrefix}full movie hd 2026"
                    else -> "${langPrefix}official music video 2026"
                }
                SmartPlaylistFetcher.searchYouTube(q, exclude, 18, sp = SmartPlaylistFetcher.SP_THIS_MONTH_POPULAR, singleTrackOnly = isMusic)
            }

            PlayerSectionType.YOU_MAY_ALSO_LIKE -> {
                val q = "${langPrefix}official music video 2026"
                val net = SmartPlaylistFetcher.searchYouTube(q, exclude, 16, sp = SmartPlaylistFetcher.SP_THIS_YEAR_POPULAR, singleTrackOnly = true)
                rankCandidates(net + localCatalog, anchor, profile, exclude + profile.watchedIds, 18)
            }
        }

        indexIntoLocalCatalog(context, fetched)
        return fetched
    }

    private val tokenCache = ConcurrentHashMap<String, Set<String>>()

    private fun tokenize(text: String): Set<String> {
        if (text.isBlank()) return emptySet()
        tokenCache[text]?.let { return it }
        if (tokenCache.size > 3000) tokenCache.clear()
        return tokenizeUncached(text).also { tokenCache[text] = it }
    }

    private fun tokenizeUncached(text: String): Set<String> {
        return text.lowercase(Locale.ROOT)
            .replace(LRE_RX_0, " ")
            .split(LRE_RX_1)
            .filter { it.length >= 3 && !stopWords.contains(it) }
            .toSet()
    }

    private fun jaccardSimilarity(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val inter = a.intersect(b).size
        if (inter == 0) return 0.0
        val union = a.size + b.size - inter
        return inter.toDouble() / union.toDouble()
    }

    private fun cachedSingleTracks(
        key: String,
        query: String,
        sp: String,
        maxItems: Int,
        forceRefresh: Boolean,
        sortByViews: Boolean = false
    ): List<TrackItem> {
        if (!forceRefresh) getCached(key)?.let { return it }
        val res = SmartPlaylistFetcher.searchYouTube(query, maxItems = maxItems, sp = sp, singleTrackOnly = true, sortByViews = sortByViews)
        if (res.isNotEmpty()) putCache(key, res)
        return res
    }

    private fun cachedLongForm(
        key: String,
        query: String,
        sp: String,
        minDurationSec: Int,
        maxItems: Int,
        forceRefresh: Boolean,
        sortByViews: Boolean = false
    ): List<TrackItem> {
        if (!forceRefresh) getCached(key)?.let { return it }
        val res = SmartPlaylistFetcher.searchYouTube(query, maxItems = maxItems, sp = sp, minDurationSec = minDurationSec, sortByViews = sortByViews)
        if (res.isNotEmpty()) putCache(key, res)
        return res
    }

    private fun cachedSearch(
        key: String,
        query: String,
        sp: String,
        maxItems: Int,
        forceRefresh: Boolean,
        singleTrackOnly: Boolean = false
    ): List<TrackItem> {
        if (!forceRefresh) getCached(key)?.let { return it }
        val res = SmartPlaylistFetcher.searchYouTube(query, maxItems = maxItems, sp = sp, singleTrackOnly = singleTrackOnly)
        if (res.isNotEmpty()) putCache(key, res)
        return res
    }

    private fun interleave(vararg lists: List<TrackItem>): List<TrackItem> {
        val out = mutableListOf<TrackItem>()
        val seen = HashSet<String>()
        val maxLen = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxLen) {
            for (list in lists) {
                if (i < list.size) {
                    val item = list[i]
                    if (seen.add(item.videoId)) out.add(item)
                }
            }
        }
        return out
    }

    private fun getCached(key: String): List<TrackItem>? {
        val entry = networkCache[key] ?: return null
        return if (System.currentTimeMillis() - entry.ts < CACHE_TTL_MS) entry.tracks else null
    }

    private fun putCache(key: String, tracks: List<TrackItem>) {
        networkCache[key] = CacheEntry(System.currentTimeMillis(), tracks)
    }
}

// Pre-compiled regexes (compiling a Regex per call was a hot spot while ranking)
private val LRE_RX_0 = Regex("""[^\p{L}\p{N}\s]""")
private val LRE_RX_1 = Regex("""\s+""")
