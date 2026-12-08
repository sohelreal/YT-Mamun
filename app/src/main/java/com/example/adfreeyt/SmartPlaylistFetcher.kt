package com.example.adfreeyt

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.Locale

data class SmartPlaylistResult(
    val label: String,
    val tracks: List<TrackItem>,
    val detectedChannel: String = ""
)

data class WatchNextResult(
    val channelName: String,
    val tracks: List<TrackItem>
)

object SmartPlaylistFetcher {

    // YouTube search filter parameters (sp)
    const val SP_VIDEO_ONLY = "EgIQAQ%3D%3D"
    const val SP_THIS_MONTH_VIDEO = "EgQIBBAB"
    const val SP_THIS_YEAR_VIDEO = "EgQIBRAB"
    const val SP_POPULAR_ALL_TIME = "CAMSAhAB"
    const val SP_THIS_YEAR_POPULAR = "CAMSBAgFEAE%3D"
    const val SP_THIS_MONTH_POPULAR = "CAMSBAgEEAE%3D"

    private val jukeboxKeywords = listOf(
        "jukebox", "nonstop", "non-stop", "non stop", "mashup", "compilation",
        "full album", "all songs", "back to back", "back-to-back", "1 hour",
        "2 hour", "3 hour", "4 hour", "best of ", "top 10", "top 15", "top 20",
        "top 25", "top 30", "top 40", "top 50", "top 100", "playlist", "medley",
        "mixtape", "megamix", "mega mix", "hits collection", "songs collection",
        "audio jukebox", "video jukebox", "24/7", "live radio", "dj mix",
        "party mix", "lofi mix", "remix mix", "evergreen hits", "superhit songs",
        "hit songs collection", "full songs", "all hit songs", "romantic songs collection",
        "ganer jukebox", "গানগুলো একসাথে", "সব গান একসাথে", "ননস্টপ"
    )

    fun isCompilationOrJukebox(title: String, durationSec: Int): Boolean {
        if (durationSec > 540) return true // > 9 minutes is almost never a single song
        if (durationSec in 1..85) return true // Shorts / teasers / promos
        val lower = title.lowercase(Locale.ROOT)
        if (jukeboxKeywords.any { lower.contains(it) }) return true
        // Catch patterns like "10 songs", "25 hit songs", "30 min", "60 minutes"
        if (SPF_RX_0.containsMatchIn(lower)) {
            return true
        }
        return false
    }

    fun parseViewCount(viewsText: String): Long {
        if (viewsText.isBlank()) return 0L
        val lower = viewsText.lowercase(Locale.ROOT).replace(",", "").trim()
        val match = SPF_RX_1.find(lower) ?: return 0L
        val num = match.groupValues[1].toDoubleOrNull() ?: return 0L
        val mult = when (match.groupValues[2]) {
            "b" -> 1_000_000_000.0
            "m" -> 1_000_000.0
            "k" -> 1_000.0
            else -> 1.0
        }
        return (num * mult).toLong()
    }

    enum class ContentCategory(val displayName: String) {
        NATOK_DRAMA("Natok & Drama"),
        PODCAST("Podcasts"),
        MOVIE("Movies & Cinema"),
        NEWS("News"),
        ISLAMIC("Islamic & Waz"),
        COMEDY("Comedy"),
        SPORTS("Sports"),
        TECH_TUTORIAL("Tech & Tutorials"),
        MUSIC("Music")
    }

    private val genericMusicLabels = setOf(
        "youtube", "youtube music", "yt player", "t-series", "tseries",
        "sony music india", "sony music", "zee music company", "saregama music",
        "saregama bengali", "svf", "svf music", "cd choice", "g series",
        "laser vision", "eagle music", "soundtek", "coke studio bangla",
        "coke studio", "tips official", "yrf", "vevo", "official", "music",
        "popular", "trending", "top hits", "loading..."
    )

    private val genericDramaChannels = setOf(
        "youtube", "yt player", "loading...", "cd choice", "eagle music",
        "g series", "cmv", "sultan entertainment", "ntv natok", "channel i",
        "r tv", "rtv drama", "banglavision drama", "atn bangla", "cinemawala",
        "laser vision", "soundtek", "dhruba tv", "nagorik tv", "maasranga",
        "har pal geo", "hum tv", "ary digital", "goldmines", "shemaroo"
    )

    private val knownDirectors = listOf(
        "kajal arefin ome", "mizanur rahman aryan", "vicky zahed", "mostofa sarwar farooki",
        "raihan rafi", "shihab shaheen", "ashfaque nipun", "sagar jahan", "imraul rafat",
        "mahmudur rahman hime", "jakaria showkhin", "rubel hasan", "mehedi hasan hridoy",
        "mohidul mohim", "sanjay leela bhansali", "rajkumar hirani", "s. s. rajamouli",
        "ss rajamouli", "prashanth neel", "sandeep reddy vanga", "atlee", "rohit shetty",
        "karan johar", "imtiaz ali", "anurag kashyap", "christopher nolan",
        "steven spielberg", "james cameron", "denis villeneuve", "quentin tarantino",
        "martin scorsese", "ridley scott"
    )

    fun extractDirectorName(title: String, description: String = ""): String {
        val combined = "$title $description"
        val lower = combined.lowercase(Locale.ROOT)
        val matched = knownDirectors.firstOrNull { lower.contains(it) }
        if (matched != null) {
            return matched.split(" ").joinToString(" ") { w ->
                w.replaceFirstChar { it.uppercase() }
            }
        }
        val dirRegex = SPF_RX_2
        dirRegex.find(combined)?.groupValues?.getOrNull(1)?.let { candidate ->
            if (!isGenericMusicLabel(candidate) && !isGenericDramaChannel(candidate)) {
                return candidate.trim()
            }
        }
        return ""
    }

    fun detectGenre(title: String, description: String = ""): String {
        val lower = "$title $description".lowercase(Locale.ROOT)
        return when {
            listOf("romantic", "love", "valobasha", "ভালোবাসা", "prem", "ishq").any { lower.contains(it) } -> "Romantic"
            listOf("comedy", "funny", "hasir", "কমেডি", "laugh", "parody").any { lower.contains(it) } -> "Comedy"
            listOf("action", "fight", "stunt", "war", "gangster").any { lower.contains(it) } -> "Action"
            listOf("thriller", "mystery", "suspense", "crime", "horror", "detective").any { lower.contains(it) } -> "Thriller"
            listOf("folk", "coke studio", "baul", "lalon", "fusion", "rabindra", "nazrul").any { lower.contains(it) } -> "Folk & Fusion"
            listOf("acoustic", "unplugged", "chill", "relax", "lofi", "melody", "soft").any { lower.contains(it) } -> "Acoustic & Chill"
            listOf("hip hop", "rap", "pop", "dance", "edm", "club", "party").any { lower.contains(it) } -> "Pop & Hip-Hop"
            listOf("eid", "ঈদ", "festival", "special").any { lower.contains(it) } -> "Eid Special"
            listOf("waz", "quran", "gojol", "nasheed", "islamic", "ওয়াজ").any { lower.contains(it) } -> "Islamic"
            listOf("podcast", "interview", "talk show").any { lower.contains(it) } -> "Talk & Podcast"
            else -> "Popular"
        }
    }

    fun computeFreshnessScore(publishedText: String): Double {
        if (publishedText.isBlank()) return 0.5
        val lower = publishedText.lowercase(Locale.ROOT)
        val num = SPF_RX_3.find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
        return when {
            lower.contains("live") || lower.contains("stream") || lower.contains("minute") || lower.contains("hour") -> 1.0
            lower.contains("day") -> (0.98 - num * 0.015).coerceIn(0.82, 0.98)
            lower.contains("week") -> (0.86 - num * 0.03).coerceIn(0.70, 0.86)
            lower.contains("month") -> (0.72 - num * 0.03).coerceIn(0.42, 0.72)
            lower.contains("year") -> (0.40 - num * 0.05).coerceIn(0.10, 0.40)
            else -> 0.5
        }
    }

    fun enrichTrack(track: TrackItem): TrackItem {
        val cat = if (track.category.isNotBlank()) track.category else detectCategoryForTrack(track.title, track.artist).name
        val lang = if (track.language.isNotBlank()) track.language else detectLanguageForTrack(track.title, track.artist)
        val genre = if (track.genre.isNotBlank()) track.genre else detectGenre(track.title, track.descriptionSnippet)
        val actor = if (track.actor.isNotBlank()) track.actor else extractActorName(track.title, "${track.artist} ${track.descriptionSnippet}").orEmpty()
        val director = if (track.director.isNotBlank()) track.director else extractDirectorName(track.title, track.descriptionSnippet)
        val freshness = if (track.publishedText.isNotBlank()) computeFreshnessScore(track.publishedText) else track.freshnessScore
        return track.copy(
            category = cat,
            language = lang,
            genre = genre,
            actor = actor,
            director = director,
            freshnessScore = freshness
        )
    }

    private val knownActors = listOf(
        "mosharraf karim", "afran nisho", "ziaul faruq apurba", "apurba",
        "farhan ahmed jovan", "jovan", "mushfiq r farhan", "tawsif mahbub",
        "niloy alamgir", "tahsan", "chanchal chowdhury", "shakib khan",
        "mehazabien", "mehazabien chowdhury", "tanjin tisha", "tasnia farin",
        "sabila nur", "keya payel", "tanjim saiyara totini", "totini",
        "shamim hasan sarkar", "kajal arefin ome", "siam ahmed", "arifin shuvoo",
        "jaya ahsan", "pori moni", "nusraat faria", "bidya sinha mim",
        "khairul basar", "yash rohan", "sadia ayman", "samira khan mahi",
        "shah rukh khan", "salman khan", "aamir khan", "ranbir kapoor",
        "hrithik roshan", "akshay kumar", "ajay devgn", "prabhas",
        "allu arjun", "vijay thalapathy", "mahesh babu", "ram charan",
        "jr ntr", "yash", "rajinikanth", "amitabh bachchan", "ranveer singh",
        "vicky kaushal", "kartik aaryan", "deepika padukone", "alia bhatt",
        "priyanka chopra", "katrina kaif", "kareena kapoor", "rashmika mandanna",
        "shraddha kapoor", "kiara advani", "nayanthara", "samantha",
        "wahaj ali", "yumna zaidi", "fawad khan", "mahira khan", "bilal abbas",
        "danish taimoor", "feroze khan", "hania aamir", "sajal aly", "ayeza khan",
        "lee min ho", "hyun bin", "song joong ki", "park seo joon", "ji chang wook",
        "gong yoo", "kim soo hyun", "cha eun woo", "bae suzy", "park shin hye",
        "tom cruise", "leonardo dicaprio", "brad pitt", "robert downey jr",
        "chris hemsworth", "keanu reeves", "dwayne johnson", "jason statham",
        "tom holland", "cillian murphy", "scarlett johansson", "zendaya",
        "margot robbie", "emma stone", "johnny depp", "will smith"
    )

    /**
     * Fetches standard YouTube algorithmic watch-next recommendations directly from
     * https://www.youtube.com/watch?v=<videoId> (supports both compactVideoRenderer
     * and modern lockupViewModel renderers) and extracts the real channel name.
     */
    private data class WatchNextCacheEntry(val ts: Long, val result: WatchNextResult)
    private val watchNextCache = ConcurrentHashMap<String, WatchNextCacheEntry>()
    private const val WATCH_NEXT_TTL_MS = 5 * 60 * 1000L

    fun fetchYouTubeWatchNext(
        videoId: String,
        currentTitle: String = "",
        maxItems: Int = 25
    ): WatchNextResult {
        if (videoId.length != 11) return WatchNextResult("", emptyList())
        val cached = watchNextCache[videoId]
        if (cached != null && System.currentTimeMillis() - cached.ts < WATCH_NEXT_TTL_MS) {
            return cached.result.copy(tracks = cached.result.tracks.take(maxItems))
        }
        val rawTracks = mutableListOf<TrackItem>()
        var detectedChannel = ""

        var conn: HttpURLConnection? = null
        try {
            val url = URL("https://www.youtube.com/watch?v=$videoId")
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 6000
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                )
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                setRequestProperty("Cookie", "CONSENT=YES+cb; SOCS=CAI")
            }

            val html = conn.inputStream.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
            }

            val marker = "var ytInitialData = "
            val startIdx = html.indexOf(marker)
            if (startIdx != -1) {
                val jsonStart = startIdx + marker.length
                val endIdx = html.indexOf(";</script>", jsonStart)
                if (endIdx != -1) {
                    val root = JSONObject(html.substring(jsonStart, endIdx))
                    detectedChannel = extractOwnerChannelName(root)
                    val seen = HashSet<String>().apply { add(videoId) }
                    extractWatchNextRenderers(root, seen, rawTracks, maxItems = maxItems + 8)
                }
            }
        } catch (_: Exception) {
        } finally {
            conn?.disconnect()
        }

        val filtered = filterDuplicateSongTitles(currentTitle, rawTracks)
        val fullResult = WatchNextResult(detectedChannel, filtered.take(30))
        if (fullResult.tracks.isNotEmpty()) {
            watchNextCache[videoId] = WatchNextCacheEntry(System.currentTimeMillis(), fullResult)
        }
        return fullResult.copy(tracks = fullResult.tracks.take(maxItems))
    }

    /**
     * Prevents flooding Up Next with covers/re-uploads of the exact same song title
     * (e.g., playing "Bulbuli | Coke Studio Bangla" should recommend diverse songs,
     * not 15 copies of "Bulbuli").
     */
    fun filterDuplicateSongTitles(currentTitle: String, candidates: List<TrackItem>): List<TrackItem> {
        if (candidates.isEmpty() || currentTitle.isBlank()) return candidates
        val corePhrase = extractCoreSongTitle(currentTitle)
        if (corePhrase.length < 4) return candidates

        val diverse = mutableListOf<TrackItem>()
        val sameSong = mutableListOf<TrackItem>()
        for (item in candidates) {
            val tLower = item.title.lowercase(Locale.ROOT)
            if (tLower.contains(corePhrase)) {
                sameSong.add(item)
            } else {
                diverse.add(item)
            }
        }
        return if (diverse.size >= 5) diverse else (diverse + sameSong)
    }

    private fun extractCoreSongTitle(title: String): String {
        val cleaned = title
            .replace(SPF_RX_4, " ")
            .replace(SPF_RX_5, " ")
            .trim()
        val firstPart = cleaned.split(SPF_RX_6)
            .firstOrNull { it.trim().length >= 3 }
            ?.trim()
            ?: cleaned
        val words = firstPart.lowercase(Locale.ROOT)
            .replace(SPF_RX_7, " ")
            .trim()
            .split(SPF_RX_8)
            .filter { it.length >= 3 }
        return words.take(2).joinToString(" ").trim()
    }

    private fun extractOwnerChannelName(node: Any?): String {
        if (node == null) return ""
        when (node) {
            is JSONObject -> {
                if (node.has("videoOwnerRenderer")) {
                    val owner = node.optJSONObject("videoOwnerRenderer")
                    val name = readRunsText(owner?.optJSONObject("title"))
                    if (name.isNotBlank()) return name
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = extractOwnerChannelName(node.opt(keys.next()))
                    if (found.isNotBlank()) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = extractOwnerChannelName(node.opt(i))
                    if (found.isNotBlank()) return found
                }
            }
        }
        return ""
    }

    private fun extractWatchNextRenderers(
        node: Any?,
        seen: HashSet<String>,
        out: MutableList<TrackItem>,
        maxItems: Int
    ) {
        if (out.size >= maxItems || node == null) return
        when (node) {
            is JSONObject -> {
                // 1. Classic compactVideoRenderer
                if (node.has("compactVideoRenderer")) {
                    val cvr = node.optJSONObject("compactVideoRenderer")
                    if (cvr != null) {
                        val id = cvr.optString("videoId")
                        if (id.length == 11 && !seen.contains(id)) {
                            val title = readRunsText(cvr.optJSONObject("title"))
                            val channel = readRunsText(cvr.optJSONObject("shortBylineText"))
                                .ifBlank { readRunsText(cvr.optJSONObject("longBylineText")) }
                                .ifBlank { "YouTube" }
                            val durText = readRunsText(cvr.optJSONObject("lengthText"))
                            val views = readRunsText(cvr.optJSONObject("shortViewCountText"))
                                .ifBlank { readRunsText(cvr.optJSONObject("viewCountText")) }
                            val published = readRunsText(cvr.optJSONObject("publishedTimeText"))
                            val meta = listOf(channel, views, published).filter { it.isNotBlank() }.joinToString(" • ")

                            if (title.isNotBlank()) {
                                seen.add(id)
                                out.add(
                                    enrichTrack(
                                        TrackItem(
                                            videoId = id,
                                            title = title,
                                            artist = channel,
                                            durationSec = parseDurationText(durText),
                                            publishedText = published,
                                            durationText = durText,
                                            metaText = meta,
                                            viewCount = parseViewCount(views)
                                        )
                                    )
                                )
                            }
                        }
                    }
                }

                // 2. Modern 2025/2026 lockupViewModel
                if (node.has("lockupViewModel")) {
                    val lvm = node.optJSONObject("lockupViewModel")
                    if (lvm != null) {
                        val id = lvm.optString("contentId")
                        val contentType = lvm.optString("contentType")
                        val isVideo = contentType.isBlank() || contentType.contains("VIDEO", ignoreCase = true)
                        if (isVideo && id.length == 11 && !seen.contains(id)) {
                            val metaVm = lvm.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
                            val title = metaVm?.optJSONObject("title")?.optString("content").orEmpty().trim()
                            val metaRows = metaVm?.optJSONObject("metadata")
                                ?.optJSONObject("contentMetadataViewModel")
                                ?.optJSONArray("metadataRows")

                            val metaParts = mutableListOf<String>()
                            if (metaRows != null) {
                                for (r in 0 until metaRows.length()) {
                                    val parts = metaRows.optJSONObject(r)?.optJSONArray("metadataParts") ?: continue
                                    for (p in 0 until parts.length()) {
                                        val txt = parts.optJSONObject(p)?.optJSONObject("text")?.optString("content").orEmpty().trim()
                                        if (txt.isNotBlank()) metaParts.add(txt)
                                    }
                                }
                            }
                            val channel = metaParts.firstOrNull().orEmpty().ifBlank { "YouTube" }
                            val meta = metaParts.joinToString(" • ")
                            val durText = extractDurationFromLockup(lvm)

                            if (title.isNotBlank()) {
                                seen.add(id)
                                out.add(
                                    TrackItem(
                                        videoId = id,
                                        title = title,
                                        artist = channel,
                                        durationSec = parseDurationText(durText),
                                        durationText = durText,
                                        metaText = meta
                                    )
                                )
                            }
                        }
                    }
                }

                val keys = node.keys()
                while (keys.hasNext() && out.size < maxItems) {
                    val k = keys.next()
                    extractWatchNextRenderers(node.opt(k), seen, out, maxItems)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= maxItems) break
                    extractWatchNextRenderers(node.opt(i), seen, out, maxItems)
                }
            }
        }
    }

    private fun extractDurationFromLockup(lvm: JSONObject): String {
        val overlays = lvm.optJSONObject("contentImage")
            ?.optJSONObject("thumbnailViewModel")
            ?.optJSONArray("overlays") ?: return ""
        for (i in 0 until overlays.length()) {
            val badges = overlays.optJSONObject(i)
                ?.optJSONObject("thumbnailOverlayBadgeViewModel")
                ?.optJSONArray("thumbnailBadges") ?: continue
            for (j in 0 until badges.length()) {
                val txt = badges.optJSONObject(j)
                    ?.optJSONObject("thumbnailBadgeViewModel")
                    ?.optString("text").orEmpty().trim()
                if (txt.contains(":")) return txt
            }
        }
        return ""
    }

    fun buildSmartQuery(title: String, artist: String): Pair<String, String> {
        val cleanTitle = title.trim()
        val cleanArtist = cleanArtistName(artist)
        val combined = "$cleanTitle $cleanArtist"
        val lower = combined.lowercase(Locale.ROOT)

        val language = detectLanguage(combined, lower)
        val category = detectCategory(combined, lower)

        return when (category) {
            ContentCategory.NATOK_DRAMA -> buildNatokDramaQuery(cleanTitle, cleanArtist, language, lower)
            ContentCategory.PODCAST -> buildPodcastQuery(cleanTitle, cleanArtist, language)
            ContentCategory.MOVIE -> buildMovieQuery(language)
            ContentCategory.NEWS -> buildNewsQuery(language)
            ContentCategory.ISLAMIC -> buildIslamicQuery(cleanTitle, cleanArtist, language, lower)
            ContentCategory.COMEDY -> buildComedyQuery(cleanArtist, language)
            ContentCategory.SPORTS -> "Sports Highlights" to "latest sports match highlights"
            ContentCategory.TECH_TUTORIAL -> buildTechQuery(cleanTitle, cleanArtist)
            ContentCategory.MUSIC -> buildMusicQuery(cleanTitle, cleanArtist, language, lower)
        }
    }

    fun cleanArtistName(artist: String): String {
        return artist
            .replace(" - Topic", "", ignoreCase = true)
            .replace("VEVO", "", ignoreCase = true)
            .replace("Official", "", ignoreCase = true)
            .trim()
    }

    fun detectCategoryForTrack(title: String, artist: String): ContentCategory {
        val combined = "${title.trim()} ${cleanArtistName(artist)}"
        return detectCategory(combined, combined.lowercase(Locale.ROOT))
    }

    fun detectLanguageForTrack(title: String, artist: String): String {
        val combined = "${title.trim()} ${cleanArtistName(artist)}"
        return detectLanguage(combined, combined.lowercase(Locale.ROOT))
    }

    fun extractActorName(title: String, artist: String): String? {
        val lower = "$title $artist".lowercase(Locale.ROOT)
        val matched = knownActors.firstOrNull { lower.contains(it) }
        if (matched != null) {
            return matched.split(" ").joinToString(" ") { w ->
                w.replaceFirstChar { it.uppercase() }
            }
        }
        val starringRegex = SPF_RX_9
        starringRegex.find(title)?.groupValues?.getOrNull(1)?.let { candidate ->
            if (!isGenericMusicLabel(candidate) && !isGenericDramaChannel(candidate)) {
                return candidate.trim()
            }
        }
        return null
    }

    fun extractArtistOrChannel(title: String, artist: String): String? {
        val cleanArtist = cleanArtistName(artist)
        if (cleanArtist.length in 3..36 && !isGenericMusicLabel(cleanArtist) && !isGenericDramaChannel(cleanArtist)) {
            return cleanArtist
        }
        val singer = extractSingerName(title, cleanArtist)
        if (singer != null) return singer
        return null
    }

    private fun detectCategory(raw: String, lower: String): ContentCategory {
        val natokKeywords = listOf(
            "natok", "নাটক", "telefilm", "টেলিফিল্ম", "bangla drama", "drama",
            "serial", "সিরিয়াল", "web series", "short film", "শর্ট ফিল্ম",
            "eid natok", "ঈদ নাটক", "comedy natok", "romantic natok", "ost natok",
            "pakistani drama", "korean drama", "kdrama", "k-drama", "turkish drama",
            "full drama", "new natok", "full episode", "bachelor point"
        )
        if (natokKeywords.any { lower.contains(it) }) return ContentCategory.NATOK_DRAMA

        val podcastKeywords = listOf(
            "podcast", "পডকাস্ট", "talk show", "talkshow", "interview", "সাক্ষাৎকার",
            "joe rogan", "lex fridman", "huberman", "diary of a ceo", "raj shamani",
            "ranveer show", "trs clips", "beer biceps", "full interview", "roundtable"
        )
        if (podcastKeywords.any { lower.contains(it) }) return ContentCategory.PODCAST

        val movieKeywords = listOf(
            "full movie", "hindi dubbed", "bangla movie", "bangla cinema", "বাংলা মুভি",
            "বাংলা সিনেমা", "bollywood movie", "hollywood movie", "south movie",
            "action movie", "thriller movie", "full film", "cinema hall", "movie scene",
            "official trailer", "teaser"
        )
        if (movieKeywords.any { lower.contains(it) }) return ContentCategory.MOVIE

        val newsKeywords = listOf(
            "breaking news", "live news", "news bulletin", "headline", "সংবাদ",
            "নিউজ", "খবর", "somoy tv", "jamuna tv", "ekattor tv", "independent tv",
            "channel 24", "dbc news", "bbc news", "cnn", "al jazeera", "aaj tak",
            "ndtv", "abp news", "news today", "world news"
        )
        if (newsKeywords.any { lower.contains(it) }) return ContentCategory.NEWS

        val islamicKeywords = listOf(
            "waz", "ওয়াজ", "ওয়াজ", "quran", "কোরআন", "tilawat", "তেলাওয়াত",
            "surah", "সূরা", "gojol", "গজল", "nasheed", "hamd", "naat",
            "mizanur rahman", "azhari", "zakir naik", "mufti menk", "nouman ali",
            "islamic lecture", "tafsir", "দাওয়াহ", "বিদ'আত", "হাদীস"
        )
        if (islamicKeywords.any { lower.contains(it) }) return ContentCategory.ISLAMIC

        val comedyKeywords = listOf(
            "stand up comedy", "stand-up", "standup", "comedy show", "funny video",
            "prank", "roast", "kapil sharma", "mirakkel", "কমেডি"
        )
        if (comedyKeywords.any { lower.contains(it) }) return ContentCategory.COMEDY

        val sportsKeywords = listOf(
            "highlights", "cricket", "football", "soccer", "ipl", "bpl", "fifa",
            "champions league", "nba", "ufc", "match review", "world cup"
        )
        if (sportsKeywords.any { lower.contains(it) }) return ContentCategory.SPORTS

        val techKeywords = listOf(
            "unboxing", "review", "tutorial", "how to", "coding", "programming",
            "iphone", "samsung galaxy", "android studio", "tech news"
        )
        if (techKeywords.any { lower.contains(it) }) return ContentCategory.TECH_TUTORIAL

        return ContentCategory.MUSIC
    }

    private fun buildNatokDramaQuery(title: String, artist: String, language: String, lower: String): Pair<String, String> {
        val matchedActor = extractActorName(title, artist)
        return when {
            language == "Bengali" || lower.contains("natok") || lower.contains("নাটক") -> {
                if (matchedActor != null) "$matchedActor Bangla Natok" to "$matchedActor new bangla natok full"
                else "Bangla Natok" to "new bangla natok full drama"
            }
            lower.contains("pakistani") -> "Pakistani Drama" to "latest pakistani drama full episode"
            lower.contains("korean") || lower.contains("kdrama") || lower.contains("k-drama") ->
                "Korean Drama" to "popular korean drama full episode"
            language == "Hindi" -> "Hindi Drama" to "popular hindi drama full episode"
            else -> {
                val safeChannel = if (artist.length in 3..30 && !isGenericDramaChannel(artist)) artist else null
                if (safeChannel != null) "$safeChannel Drama" to "$safeChannel full drama episode"
                else "Drama & Series" to "popular drama full episode"
            }
        }
    }

    private fun buildPodcastQuery(title: String, artist: String, language: String): Pair<String, String> {
        val validHost = artist.length in 3..32 && !isGenericMusicLabel(artist)
        if (validHost) return "$artist Podcast" to "$artist podcast full episode"
        return when (language) {
            "Bengali" -> "Bangla Podcast" to "popular bangla podcast full episode"
            "Hindi" -> "Hindi Podcast" to "popular hindi podcast full episode"
            else -> "Popular Podcasts" to "popular english podcast full episode"
        }
    }

    private fun buildMovieQuery(language: String): Pair<String, String> = when (language) {
        "Bengali" -> "Bangla Full Movies" to "bangla full movie hd"
        "Hindi" -> "Hindi Full Movies" to "bollywood hindi full movie hd"
        else -> "Full Movies" to "english full movie hd"
    }

    private fun buildNewsQuery(language: String): Pair<String, String> = when (language) {
        "Bengali" -> "Bangla News" to "latest bangla news today"
        "Hindi" -> "Hindi News" to "latest hindi breaking news today"
        else -> "World News" to "latest breaking news today"
    }

    private fun buildIslamicQuery(title: String, artist: String, language: String, lower: String): Pair<String, String> {
        if (lower.contains("quran") || lower.contains("tilawat") || lower.contains("surah") || lower.contains("কোরআন")) {
            return "Quran Tilawat" to "beautiful quran tilawat recitation"
        }
        if (lower.contains("gojol") || lower.contains("গজল") || lower.contains("nasheed")) {
            return if (language == "Bengali") "Bangla Gojol" to "popular bangla islamic gojol"
            else "Islamic Nasheed" to "beautiful islamic nasheed"
        }
        val speaker = if (artist.length in 3..30 && !isGenericMusicLabel(artist)) artist else null
        return if (speaker != null) "$speaker Waz" to "$speaker new waz lecture"
        else if (language == "Bengali") "Bangla Waz" to "new bangla waz mahfil"
        else "Islamic Lectures" to "popular islamic lecture"
    }

    private fun buildComedyQuery(artist: String, language: String): Pair<String, String> = when (language) {
        "Bengali" -> "Bangla Comedy" to "bangla funny comedy show"
        "Hindi" -> "Hindi Comedy" to "hindi stand up comedy"
        else -> if (artist.length in 3..28 && !isGenericMusicLabel(artist)) "$artist Comedy" to "$artist stand up comedy"
        else "Stand-Up Comedy" to "best stand up comedy"
    }

    private fun buildTechQuery(title: String, artist: String): Pair<String, String> {
        val clean = title.replace(SPF_RX_10, "").trim()
        val keywords = clean.split(SPF_RX_11).take(4).joinToString(" ")
        return if (artist.length in 3..28 && !isGenericMusicLabel(artist)) "$artist Tech" to "$artist $keywords"
        else "Related Tech Videos" to "$keywords tutorial review"
    }

    private fun buildMusicQuery(cleanTitle: String, cleanArtist: String, language: String, lower: String): Pair<String, String> {
        if (lower.contains("coke studio bangla")) {
            return "Coke Studio Bangla & Bangla Fusion" to "coke studio bangla songs bangla folk fusion hits"
        }
        if (lower.contains("coke studio")) {
            return "Coke Studio Mix" to "coke studio best hit songs"
        }

        val detectedSinger = extractSingerName(cleanTitle, cleanArtist)
        if (detectedSinger != null) {
            val query = when (language) {
                "Bengali" -> "$detectedSinger popular bengali songs"
                "Hindi" -> "$detectedSinger popular hindi songs"
                "Korean" -> "$detectedSinger kpop songs"
                "Spanish" -> "$detectedSinger popular spanish songs"
                "Arabic" -> "$detectedSinger popular arabic songs"
                else -> "$detectedSinger best hit songs"
            }
            return "$detectedSinger Mix" to query
        }

        return when (language) {
            "Bengali" -> "Popular Bengali Songs" to "popular bengali hit songs playlist"
            "Hindi" -> "Popular Hindi Songs" to "popular hindi bollywood hit songs playlist"
            "Korean" -> "K-Pop Hits" to "popular kpop hit songs"
            "Spanish" -> "Latin Hits" to "popular spanish latin hit songs"
            "Arabic" -> "Arabic Hits" to "popular arabic hit songs"
            else -> "Popular Hit Songs" to "latest popular trending hit songs"
        }
    }

    fun extractSingerName(title: String, artist: String): String? {
        val cleanArtist = cleanArtistName(artist)
        if (cleanArtist.length in 3..32 && !isGenericMusicLabel(cleanArtist) && !isGenericDramaChannel(cleanArtist)) {
            return cleanArtist
        }
        // Only split on dash separators (NOT "|", which in Bangla/Hindi titles puts the song name first)
        if (!title.contains("|")) {
            val separators = listOf(" - ", " – ", " — ")
            for (sep in separators) {
                if (title.contains(sep)) {
                    val left = title.substringBefore(sep)
                        .replace(SPF_RX_12, "")
                        .trim()
                    if (left.length in 3..30 && !isGenericMusicLabel(left) && !isGenericDramaChannel(left)) {
                        return left
                    }
                }
            }
        }
        return null
    }

    fun isGenericMusicLabel(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT).trim()
        if (genericMusicLabels.any { lower == it || lower.contains(it) }) return true
        if (lower.startsWith("best ") || lower.startsWith("top ") || lower.startsWith("latest ")) return true
        return false
    }

    fun isGenericDramaChannel(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT).trim()
        return genericDramaChannels.any { lower == it || lower.contains(it) }
    }

    private fun detectLanguage(raw: String, lower: String): String {
        if (raw.any { it in 'ঀ'..'৿' }) return "Bengali"
        if (raw.any { it in 'ऀ'..'ॿ' }) return "Hindi"
        if (raw.any { it in '가'..'힯' }) return "Korean"
        if (raw.any { it in '؀'..'ۿ' }) return "Arabic"

        val bengaliHints = listOf(
            "bangla", "bengali", "natok", "kolkata", "dhaka", "rabindra", "nazrul",
            "anupam roy", "habib wahid", "tahsan", "artcell", "shironamhin",
            "imran mahmudul", "minar", "balam", "arnob", "nachiketa", "lalon",
            "mosharraf karim", "afran nisho", "apurba", "jovan", "mehazabien",
            "tanjin tisha", "tasnia farin", "niloy alamgir", "somoy tv", "jamuna tv",
            "ekattor", "cmv", "banglavision", "rtv", "ntv", "cinemawala", "coke studio bangla"
        )
        if (bengaliHints.any { lower.contains(it) }) return "Bengali"

        val hindiHints = listOf(
            "hindi", "bollywood", "punjabi", "arijit", "atif aslam", "shreya ghoshal",
            "jubin nautiyal", "sonu nigam", "kishore kumar", "lata mangeshkar",
            "ar rahman", "pritam", "neha kakkar", "darshan raval", "armaan malik",
            "diljit", "badshah", "t-series", "zee music", "saregama", "aaj tak",
            "ranveer show", "raj shamani", "kapil sharma"
        )
        if (hindiHints.any { lower.contains(it) }) return "Hindi"

        val kpopHints = listOf("kpop", "k-pop", "kdrama", "k-drama", "bts", "blackpink", "twice", "stray kids", "newjeans")
        if (kpopHints.any { lower.contains(it) }) return "Korean"

        val spanishHints = listOf("reggaeton", "bad bunny", "karol g", "shakira", "maluma", "bad gyal", "latino")
        if (spanishHints.any { lower.contains(it) }) return "Spanish"

        return "English"
    }

    /**
     * Primary Up Next builder: uses real YouTube watch-page algorithmic recommendations first,
     * falling back to semantic smart search only if watch-next is unavailable.
     */
    fun fetchPlaylist(currentVideoId: String, title: String, artist: String): SmartPlaylistResult {
        val watchNext = fetchYouTubeWatchNext(currentVideoId, title, maxItems = 30)
        val effectiveArtistCheck = watchNext.channelName.ifBlank { artist }
        val isMusicTrack = detectCategoryForTrack(title, effectiveArtistCheck) == ContentCategory.MUSIC
        val cleanWatchNext = if (isMusicTrack) {
            val singleSongs = watchNext.tracks.filter { !isCompilationOrJukebox(it.title, it.durationSec) }
            if (singleSongs.size >= 4) singleSongs else watchNext.tracks
        } else {
            watchNext.tracks
        }
        if (cleanWatchNext.size >= 4) {
            val label = if (watchNext.channelName.isNotBlank()) {
                "Up Next • ${watchNext.channelName}"
            } else {
                "YouTube Up Next"
            }
            return SmartPlaylistResult(label, cleanWatchNext.take(24), watchNext.channelName)
        }

        val effectiveArtist = watchNext.channelName.ifBlank { artist }
        val isMusic = detectCategoryForTrack(title, effectiveArtist) == ContentCategory.MUSIC
        val (label, query) = buildSmartQuery(title, effectiveArtist)
        val exclude = if (currentVideoId.isNotBlank()) setOf(currentVideoId) else emptySet()
        val searched = searchYouTube(
            query = query,
            excludeIds = exclude,
            maxItems = 25,
            singleTrackOnly = isMusic
        )
        val filtered = filterDuplicateSongTitles(title, searched)
        return SmartPlaylistResult(label, filtered, watchNext.channelName)
    }

    fun searchYouTube(
        query: String,
        excludeIds: Set<String> = emptySet(),
        maxItems: Int = 16,
        reasonTag: String = "",
        sp: String = SP_VIDEO_ONLY,
        singleTrackOnly: Boolean = false,
        minDurationSec: Int = 0,
        maxDurationSec: Int = 0,
        sortByViews: Boolean = false
    ): List<TrackItem> {
        val rawTracks = mutableListOf<TrackItem>()
        var conn: HttpURLConnection? = null
        try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val spPart = if (sp.isNotBlank()) "&sp=$sp" else ""
            val url = URL("https://www.youtube.com/results?search_query=$encoded$spPart")
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 6000
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                )
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                setRequestProperty("Cookie", "CONSENT=YES+cb; SOCS=CAI")
            }

            val html = conn.inputStream.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
            }

            val marker = "var ytInitialData = "
            val startIdx = html.indexOf(marker)
            if (startIdx != -1) {
                val jsonStart = startIdx + marker.length
                val endIdx = html.indexOf(";</script>", jsonStart)
                if (endIdx != -1) {
                    val jsonStr = html.substring(jsonStart, endIdx)
                    val root = JSONObject(jsonStr)
                    val seen = HashSet<String>(excludeIds)
                    val fetchCap = if (singleTrackOnly || minDurationSec > 0 || maxDurationSec > 0) maxItems * 3 else maxItems + 6
                    extractVideoRenderers(root, seen, rawTracks, maxItems = fetchCap, reasonTag = reasonTag)
                }
            }
        } catch (_: Exception) {
        } finally {
            conn?.disconnect()
        }

        val filtered = rawTracks.filter { item ->
            if (singleTrackOnly && isCompilationOrJukebox(item.title, item.durationSec)) return@filter false
            if (minDurationSec > 0 && item.durationSec > 0 && item.durationSec < minDurationSec) return@filter false
            if (maxDurationSec > 0 && item.durationSec > maxDurationSec) return@filter false
            true
        }

        val ordered = if (sortByViews) {
            filtered.sortedByDescending { it.viewCount }
        } else {
            // Keep relevance while pushing genuinely popular items above 0-view/spam uploads
            val popular = filtered.filter { it.viewCount >= 20_000L }
            val rest = filtered.filter { it.viewCount < 20_000L }
            if (popular.size >= 4) popular + rest else filtered
        }

        return ordered.take(maxItems)
    }

    private fun extractVideoRenderers(
        node: Any?,
        seen: HashSet<String>,
        out: MutableList<TrackItem>,
        maxItems: Int,
        reasonTag: String
    ) {
        if (out.size >= maxItems || node == null) return
        when (node) {
            is JSONObject -> {
                if (node.has("videoRenderer")) {
                    val vr = node.optJSONObject("videoRenderer")
                    if (vr != null) {
                        val id = vr.optString("videoId")
                        if (id.length == 11 && !seen.contains(id)) {
                            val t = readRunsText(vr.optJSONObject("title"))
                            val a = readRunsText(vr.optJSONObject("ownerText"))
                                .ifBlank { readRunsText(vr.optJSONObject("longBylineText")) }
                                .ifBlank { "YT Player" }
                            val durText = readRunsText(vr.optJSONObject("lengthText"))
                            val views = readRunsText(vr.optJSONObject("shortViewCountText"))
                                .ifBlank { readRunsText(vr.optJSONObject("viewCountText")) }
                            val published = readRunsText(vr.optJSONObject("publishedTimeText"))
                            val meta = listOf(a, views, published).filter { it.isNotBlank() }.joinToString(" • ")
                            val desc = readDescriptionSnippet(vr)

                            if (t.isNotBlank()) {
                                seen.add(id)
                                out.add(
                                    enrichTrack(
                                        TrackItem(
                                            videoId = id,
                                            title = t,
                                            artist = a,
                                            durationSec = parseDurationText(durText),
                                            descriptionSnippet = desc,
                                            publishedText = published,
                                            reasonTag = reasonTag,
                                            durationText = durText,
                                            metaText = meta,
                                            viewCount = parseViewCount(views)
                                        )
                                    )
                                )
                            }
                        }
                    }
                }
                val keys = node.keys()
                while (keys.hasNext() && out.size < maxItems) {
                    val k = keys.next()
                    extractVideoRenderers(node.opt(k), seen, out, maxItems, reasonTag)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= maxItems) break
                    extractVideoRenderers(node.opt(i), seen, out, maxItems, reasonTag)
                }
            }
        }
    }

    private fun parseDurationText(text: String): Int {
        if (text.isBlank() || !text.contains(":")) return 0
        val parts = text.trim().split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0
        }
    }

    private fun readDescriptionSnippet(vr: JSONObject): String {
        val direct = readRunsText(vr.optJSONObject("descriptionSnippet"))
        if (direct.isNotBlank()) return direct
        val snippets = vr.optJSONArray("detailedMetadataSnippets") ?: return ""
        for (i in 0 until snippets.length()) {
            val txt = readRunsText(snippets.optJSONObject(i)?.optJSONObject("snippetText"))
            if (txt.isNotBlank()) return txt
        }
        return ""
    }

    private fun readRunsText(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText")
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim()
    }
}

// Pre-compiled regexes (compiling a Regex per call was a hot spot while ranking)
private val SPF_RX_0 = Regex("""\b\d{2,3}\s*(?:songs|hits|tracks|mins|minutes|hours|hrs)\b""")
private val SPF_RX_1 = Regex("""([0-9]+(?:\.[0-9]+)?)\s*([kmb])?""")
private val SPF_RX_2 = Regex("""(?:directed by|director|dir\.?)\s*[:\-]?\s*([A-Z][a-z]+(?:\s+[A-Z][a-z]+){1,2})""")
private val SPF_RX_3 = Regex("""(\d+)""")
private val SPF_RX_4 = Regex("""\(.*?\)|\[.*?]""")
private val SPF_RX_5 = Regex("""official|video|audio|lyrics|hd|4k|full song|mv|season\s*\d+""", RegexOption.IGNORE_CASE)
private val SPF_RX_6 = Regex("""\s*[|\-–—]\s*""")
private val SPF_RX_7 = Regex("""[^\p{L}\p{N}\s]""")
private val SPF_RX_8 = Regex("""\s+""")
private val SPF_RX_9 = Regex("""(?:starring|cast|feat\.?)\s+([A-Z][a-z]+(?:\s+[A-Z][a-z]+){1,2})""")
private val SPF_RX_10 = Regex("""\(.*?\)|\[.*?]""")
private val SPF_RX_11 = Regex("""\s+""")
private val SPF_RX_12 = Regex("""\(.*?\)|\[.*?]""")
