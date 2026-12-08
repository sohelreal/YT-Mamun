package com.example.adfreeyt

data class TrackItem(
    val videoId: String,
    val title: String,
    val artist: String,
    val lastPositionSec: Int = 0,
    val durationSec: Int = 0,
    val category: String = "",
    val language: String = "",
    val genre: String = "",
    val actor: String = "",
    val director: String = "",
    val descriptionSnippet: String = "",
    val publishedText: String = "",
    val freshnessScore: Double = 0.5,
    val reasonTag: String = "",
    val lastPlayedAt: Long = 0L,
    val durationText: String = "",
    val metaText: String = "",
    val viewCount: Long = 0L
) {
    val thumbnailUrl: String
        get() = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg"

    val highResThumbUrl: String
        get() = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

    val progressPercent: Int
        get() = if (durationSec > 0) {
            ((lastPositionSec.toDouble() / durationSec.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else 0

    val isPartiallyWatched: Boolean
        get() = lastPositionSec >= 15 && durationSec > 30 && progressPercent in 3..91
}
