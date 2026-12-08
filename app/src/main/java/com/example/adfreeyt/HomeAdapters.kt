package com.example.adfreeyt

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

private fun trackDiff(old: List<TrackItem>, new: List<TrackItem>): DiffUtil.DiffResult =
    DiffUtil.calculateDiff(object : DiffUtil.Callback() {
        override fun getOldListSize() = old.size
        override fun getNewListSize() = new.size
        override fun areItemsTheSame(o: Int, n: Int) = old[o].videoId == new[n].videoId
        override fun areContentsTheSame(o: Int, n: Int) = old[o] == new[n]
    })

/**
 * 16:9 wide horizontal card (for Music Videos, Movies, Bangla Natok).
 */
class CarouselCardAdapter(
    private val onLoadThumb: (String, ImageView) -> Unit,
    private val formatTime: (Int) -> String,
    private val onTrackClick: (TrackItem) -> Unit
) : RecyclerView.Adapter<CarouselCardAdapter.CardVH>() {

    private var items: List<TrackItem> = emptyList()

    fun submitList(newItems: List<TrackItem>) {
        if (items == newItems) return
        val result = trackDiff(items, newItems)
        items = newItems
        result.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardVH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_recommendation_card, parent, false)
        return CardVH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: CardVH, position: Int) {
        val track = items[position]
        holder.title.text = track.title
        holder.artist.text = track.artist
        if (holder.thumb.tag != track.thumbnailUrl) holder.thumb.setImageDrawable(null)
        onLoadThumb(track.thumbnailUrl, holder.thumb)

        if (track.durationText.isNotBlank()) {
            holder.duration.text = track.durationText
            holder.duration.visibility = View.VISIBLE
        } else if (track.durationSec > 0) {
            holder.duration.text = formatTime(track.durationSec)
            holder.duration.visibility = View.VISIBLE
        } else {
            holder.duration.visibility = View.GONE
        }

        if (track.isPartiallyWatched) {
            holder.progress.progress = track.progressPercent
            holder.progress.visibility = View.VISIBLE
        } else {
            holder.progress.visibility = View.GONE
        }

        holder.itemView.setOnClickListener { onTrackClick(track) }
    }

    class CardVH(view: View) : RecyclerView.ViewHolder(view) {
        val thumb: ImageView = view.findViewById(R.id.cardThumb)
        val duration: TextView = view.findViewById(R.id.cardDuration)
        val progress: ProgressBar = view.findViewById(R.id.cardProgressBar)
        val title: TextView = view.findViewById(R.id.cardTitle)
        val artist: TextView = view.findViewById(R.id.cardArtist)
    }
}

/**
 * Square YT Music Premium album/song card (144dp x 144dp).
 */
class SquareMusicCardAdapter(
    private val onLoadThumb: (String, ImageView) -> Unit,
    private val formatTime: (Int) -> String,
    private val onTrackClick: (TrackItem) -> Unit
) : RecyclerView.Adapter<SquareMusicCardAdapter.SqVH>() {

    private var items: List<TrackItem> = emptyList()

    fun submitList(newItems: List<TrackItem>) {
        if (items == newItems) return
        val result = trackDiff(items, newItems)
        items = newItems
        result.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SqVH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_ytm_square_card, parent, false)
        return SqVH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: SqVH, position: Int) {
        val track = items[position]
        holder.title.text = track.title
        holder.artist.text = track.artist
        if (holder.thumb.tag != track.thumbnailUrl) holder.thumb.setImageDrawable(null)
        onLoadThumb(track.thumbnailUrl, holder.thumb)

        if (track.durationText.isNotBlank()) {
            holder.duration.text = track.durationText
            holder.duration.visibility = View.VISIBLE
        } else if (track.durationSec > 0) {
            holder.duration.text = formatTime(track.durationSec)
            holder.duration.visibility = View.VISIBLE
        } else {
            holder.duration.visibility = View.GONE
        }

        if (track.isPartiallyWatched) {
            holder.progress.progress = track.progressPercent
            holder.progress.visibility = View.VISIBLE
        } else {
            holder.progress.visibility = View.GONE
        }

        holder.itemView.setOnClickListener { onTrackClick(track) }
    }

    class SqVH(view: View) : RecyclerView.ViewHolder(view) {
        val thumb: ImageView = view.findViewById(R.id.sqThumb)
        val duration: TextView = view.findViewById(R.id.sqDuration)
        val progress: ProgressBar = view.findViewById(R.id.sqProgressBar)
        val title: TextView = view.findViewById(R.id.sqTitle)
        val artist: TextView = view.findViewById(R.id.sqArtist)
    }
}

/**
 * Signature YouTube Music Premium "Quick picks" 4-row swipeable column adapter.
 */
class QuickPicksColumnAdapter(
    private val onLoadThumb: (String, ImageView) -> Unit,
    private val onTrackClick: (TrackItem) -> Unit
) : RecyclerView.Adapter<QuickPicksColumnAdapter.ColVH>() {

    private var columns: List<List<TrackItem>> = emptyList()

    fun submitTracks(tracks: List<TrackItem>) {
        val grouped = tracks.chunked(4)
        if (columns == grouped) return
        columns = grouped
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ColVH {
        val col = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_quick_picks_column, parent, false) as LinearLayout
        return ColVH(col)
    }

    override fun getItemCount(): Int = columns.size

    override fun onBindViewHolder(holder: ColVH, position: Int) {
        val colTracks = columns[position]
        val container = holder.container
        val inflater = LayoutInflater.from(container.context)

        // Reuse existing 4 row views where possible
        while (container.childCount < colTracks.size) {
            val row = inflater.inflate(R.layout.item_quick_pick_row, container, false)
            container.addView(row)
        }
        for (i in 0 until container.childCount) {
            val row = container.getChildAt(i)
            if (i < colTracks.size) {
                val track = colTracks[i]
                row.visibility = View.VISIBLE
                val thumb = row.findViewById<ImageView>(R.id.qpThumb)
                val title = row.findViewById<TextView>(R.id.qpTitle)
                val artist = row.findViewById<TextView>(R.id.qpArtist)
                title.text = track.title
                artist.text = track.artist
                if (thumb.tag != track.thumbnailUrl) thumb.setImageDrawable(null)
                onLoadThumb(track.thumbnailUrl, thumb)
                row.setOnClickListener { onTrackClick(track) }
            } else {
                row.visibility = View.GONE
            }
        }
    }

    class ColVH(val container: LinearLayout) : RecyclerView.ViewHolder(container)
}

/**
 * YT Music Premium Home Section Adapter:
 * - RECOMMENDED_FOR_YOU -> 4-row swipeable Quick Picks grid
 * - CONTINUE_WATCHING, RECENTLY_WATCHED, TRENDING_NOW, POPULAR_MUSIC, MORE_FROM_FAVORITE_ARTISTS, YOU_MAY_ALSO_LIKE -> Square YT Music cards
 * - MUSIC_VIDEOS, BANGLA_NATOK, MOVIES, SIMILAR_CONTENT -> 16:9 Wide Video cards
 */
class HomeSectionAdapter(
    private val onLoadThumb: (String, ImageView) -> Unit,
    private val formatTime: (Int) -> String,
    private val onTrackClick: (TrackItem) -> Unit
) : RecyclerView.Adapter<HomeSectionAdapter.SectionVH>() {

    companion object {
        private const val STYLE_QUICK_PICKS = 0
        private const val STYLE_SQUARE = 1
        private const val STYLE_WIDE = 2
    }

    private val sections = mutableListOf<HomeCarouselSection>()
    private val widePool = RecyclerView.RecycledViewPool().apply { setMaxRecycledViews(0, 20) }
    private val squarePool = RecyclerView.RecycledViewPool().apply { setMaxRecycledViews(0, 24) }

    fun clearSections() {
        sections.clear()
        notifyDataSetChanged()
    }

    fun upsertSection(section: HomeCarouselSection) {
        val existingIdx = sections.indexOfFirst { it.type == section.type }
        if (existingIdx != -1) {
            val old = sections[existingIdx]
            if (old.title == section.title && old.subtitle == section.subtitle && old.tracks == section.tracks) return
            sections[existingIdx] = section
            notifyItemChanged(existingIdx)
        } else {
            var insertIdx = sections.size
            for (i in sections.indices) {
                if (sections[i].type.order > section.type.order) {
                    insertIdx = i
                    break
                }
            }
            sections.add(insertIdx, section)
            notifyItemInserted(insertIdx)
        }
    }

    override fun getItemViewType(position: Int): Int {
        return when (sections[position].type) {
            HomeSectionType.RECOMMENDED_FOR_YOU -> STYLE_QUICK_PICKS
            HomeSectionType.CONTINUE_WATCHING,
            HomeSectionType.RECENTLY_WATCHED,
            HomeSectionType.TRENDING_NOW,
            HomeSectionType.POPULAR_MUSIC,
            HomeSectionType.MORE_FROM_FAVORITE_ARTISTS,
            HomeSectionType.YOU_MAY_ALSO_LIKE -> STYLE_SQUARE
            else -> STYLE_WIDE
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SectionVH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_recommendation_section, parent, false)
        val pool = when (viewType) {
            STYLE_SQUARE -> squarePool
            STYLE_WIDE -> widePool
            else -> null
        }
        return SectionVH(v, viewType, pool, onLoadThumb, formatTime, onTrackClick)
    }

    override fun getItemCount(): Int = sections.size

    override fun onBindViewHolder(holder: SectionVH, position: Int) {
        holder.bind(sections[position])
    }

    class SectionVH(
        view: View,
        private val style: Int,
        pool: RecyclerView.RecycledViewPool?,
        onLoadThumb: (String, ImageView) -> Unit,
        formatTime: (Int) -> String,
        onTrackClick: (TrackItem) -> Unit
    ) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.sectionTitle)
        private val subtitle: TextView = view.findViewById(R.id.sectionSubtitle)
        private val recycler: RecyclerView = view.findViewById(R.id.sectionCarouselRecycler)

        private val quickPicksAdapter = if (style == STYLE_QUICK_PICKS) {
            QuickPicksColumnAdapter(onLoadThumb, onTrackClick)
        } else null

        private val squareAdapter = if (style == STYLE_SQUARE) {
            SquareMusicCardAdapter(onLoadThumb, formatTime, onTrackClick)
        } else null

        private val wideAdapter = if (style == STYLE_WIDE) {
            CarouselCardAdapter(onLoadThumb, formatTime, onTrackClick)
        } else null

        init {
            recycler.layoutManager = LinearLayoutManager(view.context, LinearLayoutManager.HORIZONTAL, false).apply {
                initialPrefetchItemCount = 4
            }
            if (pool != null) recycler.setRecycledViewPool(pool)
            recycler.setHasFixedSize(false)
            recycler.setItemViewCacheSize(6)
            recycler.itemAnimator = null
            recycler.adapter = quickPicksAdapter ?: squareAdapter ?: wideAdapter
        }

        fun bind(section: HomeCarouselSection) {
            title.text = section.title
            if (section.subtitle.isNotBlank()) {
                subtitle.text = section.subtitle
                subtitle.visibility = View.VISIBLE
            } else {
                subtitle.visibility = View.GONE
            }
            quickPicksAdapter?.submitTracks(section.tracks)
            squareAdapter?.submitList(section.tracks)
            wideAdapter?.submitList(section.tracks)
        }
    }
}

class VerticalVideoAdapter(
    private val onLoadThumb: (String, ImageView) -> Unit,
    private val formatTime: (Int) -> String,
    private val onTrackClick: (TrackItem) -> Unit
) : RecyclerView.Adapter<VerticalVideoAdapter.VideoVH>() {

    private var items: List<TrackItem> = emptyList()

    fun submitList(newItems: List<TrackItem>) {
        if (items == newItems) return
        val result = trackDiff(items, newItems)
        items = newItems
        result.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VideoVH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_suggested_video, parent, false)
        return VideoVH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VideoVH, position: Int) {
        bindVideoHolder(holder, items[position], onLoadThumb, formatTime, onTrackClick)
    }

    class VideoVH(view: View) : RecyclerView.ViewHolder(view) {
        val thumb: ImageView = view.findViewById(R.id.sugThumb)
        val duration: TextView = view.findViewById(R.id.sugDuration)
        val avatar: TextView = view.findViewById(R.id.sugAvatarInitial)
        val title: TextView = view.findViewById(R.id.sugTitle)
        val meta: TextView = view.findViewById(R.id.sugMeta)
    }
}

private fun bindVideoHolder(
    holder: VerticalVideoAdapter.VideoVH,
    track: TrackItem,
    onLoadThumb: (String, ImageView) -> Unit,
    formatTime: (Int) -> String,
    onTrackClick: (TrackItem) -> Unit
) {
    holder.title.text = track.title
    holder.meta.text = track.metaText.ifBlank { track.artist }
    holder.avatar.text = track.artist.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "Y"
    if (holder.thumb.tag != track.thumbnailUrl) holder.thumb.setImageDrawable(null)
    onLoadThumb(track.thumbnailUrl, holder.thumb)

    if (track.durationText.isNotBlank()) {
        holder.duration.text = track.durationText
        holder.duration.visibility = View.VISIBLE
    } else if (track.durationSec > 0) {
        holder.duration.text = formatTime(track.durationSec)
        holder.duration.visibility = View.VISIBLE
    } else {
        holder.duration.visibility = View.GONE
    }

    holder.itemView.setOnClickListener { onTrackClick(track) }
}

/**
 * Fast RecyclerView adapter for unified Library (History / Saved / Continue Watching).
 */
class LibraryTrackAdapter(
    private val onLoadThumb: (String, ImageView) -> Unit,
    private val onTrackClick: (TrackItem) -> Unit,
    private val onRemoveClick: (TrackItem) -> Unit
) : RecyclerView.Adapter<LibraryTrackAdapter.LibVH>() {

    private var items: List<TrackItem> = emptyList()

    fun submitList(newItems: List<TrackItem>) {
        if (items == newItems) return
        val result = trackDiff(items, newItems)
        items = newItems
        result.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LibVH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_saved_track, parent, false)
        return LibVH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: LibVH, position: Int) {
        val track = items[position]
        holder.title.text = track.title
        holder.artist.text = track.artist
        if (holder.thumb.tag != track.thumbnailUrl) holder.thumb.setImageDrawable(null)
        onLoadThumb(track.thumbnailUrl, holder.thumb)

        if (track.isPartiallyWatched) {
            holder.progress.progress = track.progressPercent
            holder.progress.visibility = View.VISIBLE
        } else {
            holder.progress.visibility = View.GONE
        }

        holder.itemView.setOnClickListener { onTrackClick(track) }
        holder.removeBtn.setOnClickListener { onRemoveClick(track) }
    }

    class LibVH(view: View) : RecyclerView.ViewHolder(view) {
        val thumb: ImageView = view.findViewById(R.id.itemThumb)
        val progress: ProgressBar = view.findViewById(R.id.itemProgressBar)
        val title: TextView = view.findViewById(R.id.itemTitle)
        val artist: TextView = view.findViewById(R.id.itemArtist)
        val removeBtn: ImageView = view.findViewById(R.id.itemRemove)
    }
}

/**
 * Unified single-RecyclerView adapter for the Player screen (header is never recycled or detached).
 */
class PlayerFeedAdapter(
    private val headerView: View,
    private val onLoadThumb: (String, ImageView) -> Unit,
    private val formatTime: (Int) -> String,
    private val onTrackClick: (TrackItem) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_VIDEO = 1
    }

    private var items: List<TrackItem> = emptyList()

    fun submitList(newItems: List<TrackItem>) {
        if (items == newItems) return
        val oldSize = items.size
        items = newItems
        if (oldSize > 0) {
            notifyItemRangeRemoved(1, oldSize)
        }
        if (newItems.isNotEmpty()) {
            notifyItemRangeInserted(1, newItems.size)
        }
    }

    fun videoCount(): Int = items.size

    override fun getItemCount(): Int = 1 + items.size

    override fun getItemViewType(position: Int): Int = if (position == 0) TYPE_HEADER else TYPE_VIDEO

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == TYPE_HEADER) {
            (headerView.parent as? ViewGroup)?.removeView(headerView)
            object : RecyclerView.ViewHolder(headerView) {}.apply { setIsRecyclable(false) }
        } else {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_suggested_video, parent, false)
            VerticalVideoAdapter.VideoVH(v)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (position > 0 && holder is VerticalVideoAdapter.VideoVH) {
            bindVideoHolder(holder, items[position - 1], onLoadThumb, formatTime, onTrackClick)
        }
    }
}
