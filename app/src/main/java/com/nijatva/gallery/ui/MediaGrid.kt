package com.nijatva.gallery.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.appcompat.widget.AppCompatImageView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.nijatva.gallery.library.Thumbnails
import com.nijatva.gallery.model.MediaItem
import com.nijatva.gallery.util.Format

/**
 * The square grid of photos and videos.
 *
 * It is used twice: for the whole library and for one album. The only difference is
 * the [albumId] handed to the viewer, so the two screens cannot drift apart.
 */
class MediaGridView(
    context: Context,
    private val host: Host,
    private val albumId: Long?,
) : FrameLayout(context) {

    private val recycler = RecyclerView(context).apply {
        layoutManager = GridLayoutManager(context, host.settings.columns)
        setBackgroundColor(Palette.background)
        setPadding(context.dp(6), context.dp(6), context.dp(6), context.dp(12))
        clipToPadding = false
        setHasFixedSize(true)
        itemAnimator = null
    }

    /**
     * Long press starts a selection; a tap then toggles. With nothing selected a tap
     * opens the viewer, which is what a tap should always mean when nothing is picked.
     */
    private val selected = linkedSetOf<Long>()

    private val adapter = MediaGridAdapter(
        context = context,
        thumbs = host.thumbs(),
        onClick = { index -> if (selected.isEmpty()) host.openViewer(albumId, index) else toggle(index) },
        onLongClick = { index -> toggle(index) },
    )

    /** Told the number of picked items whenever the selection changes. */
    var onSelectionChanged: ((Int) -> Unit)? = null

    private val empty = label(context, "", 14f, Palette.muted).apply {
        gravity = Gravity.CENTER
        setPadding(context.dp(32), 0, context.dp(32), 0)
    }

    init {
        addView(recycler, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        addView(empty, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        recycler.adapter = adapter
        refresh()
    }

    /** The picked items, in the order the grid shows them. */
    fun selectedItems(): List<MediaItem> = adapter.items().filter { it.id in selected }

    fun clearSelection() {
        selected.clear()
        adapter.showSelection(selected)
        onSelectionChanged?.invoke(0)
    }

    private fun toggle(index: Int) {
        val item = adapter.items().getOrNull(index) ?: return
        if (!selected.add(item.id)) selected.remove(item.id)
        adapter.showSelection(selected)
        onSelectionChanged?.invoke(selected.size)
    }

    fun refresh() {
        selected.clear()
        adapter.showSelection(selected)
        onSelectionChanged?.invoke(0)
        val items = host.itemsFor(albumId)
        adapter.submit(items)
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        empty.text = when {
            host.isLibraryLoading() -> "Reading your library…"
            albumId == null && !host.settings.includeVideos -> "No photos yet. Videos are hidden in Settings."
            else -> "Nothing here yet."
        }
    }
}

private class MediaGridAdapter(
    private val context: Context,
    private val thumbs: Thumbnails,
    private val onClick: (Int) -> Unit,
    private val onLongClick: (Int) -> Unit,
) : RecyclerView.Adapter<MediaGridAdapter.Holder>() {

    private var items: List<MediaItem> = emptyList()
    private var selected: Set<Long> = emptySet()

    fun submit(next: List<MediaItem>) {
        items = next
        notifyDataSetChanged()
    }

    fun items(): List<MediaItem> = items

    fun showSelection(ids: Set<Long>) {
        selected = ids.toSet()
        notifyDataSetChanged()
    }

    class Holder(val cell: MediaCell) : RecyclerView.ViewHolder(cell)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(MediaCell(context, thumbs))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.cell.bind(
            item = item,
            selected = item.id in selected,
            onClick = { onClick(position) },
            onLongClick = { onLongClick(position) },
        )
    }

    override fun getItemCount(): Int = items.size
}

/**
 * One square cell: the thumbnail, a play glyph on videos, and the length in the
 * corner. The cell measures itself square from the width the grid gives it, so the
 * columns setting needs no other change.
 */
private class MediaCell(context: Context, private val thumbs: Thumbnails) : FrameLayout(context) {

    private val image = AppCompatImageView(context).apply {
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = rounded(context, Palette.raised, 10)
        clipToOutline = true
    }

    private val play = Glyph(context, Glyph.Kind.PLAY, 0xFFFFFFFF.toInt(), 22).apply {
        alpha = 0.9f
    }

    private val length = chip(context, "", 0x99000000.toInt(), 0xFFFFFFFF.toInt())

    private val checkChip = FrameLayout(context).apply {
        background = rounded(context, Palette.accent, 100)
        visibility = View.GONE
        addView(
            Glyph(context, Glyph.Kind.CHECK, 0xFF121214.toInt(), 12),
            FrameLayout.LayoutParams(context.dp(12), context.dp(12), Gravity.CENTER),
        )
    }

    init {
        setPadding(context.dp(2), context.dp(2), context.dp(2), context.dp(2))
        addView(image)
        addView(
            play,
            FrameLayout.LayoutParams(context.dp(22), context.dp(22), Gravity.CENTER),
        )
        addView(
            checkChip,
            FrameLayout.LayoutParams(context.dp(22), context.dp(22), Gravity.TOP or Gravity.END).apply {
                setMargins(0, context.dp(6), context.dp(6), 0)
            },
        )
        addView(
            length,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END,
            ).apply { setMargins(0, 0, context.dp(6), context.dp(6)) },
        )
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Square: the height is whatever width the grid column handed over.
        super.onMeasure(widthMeasureSpec, widthMeasureSpec)
    }

    fun bind(item: MediaItem, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
        thumbs.load(item, context.dp(260), image)

        image.background = rounded(context, Palette.raised, 10, if (selected) Palette.accent else null)
        checkChip.visibility = if (selected) View.VISIBLE else View.GONE

        if (item.isVideo) {
            play.visibility = View.VISIBLE
            length.visibility = View.VISIBLE
            length.text = Format.duration(item.durationMs)
        } else {
            play.visibility = View.GONE
            length.visibility = View.GONE
        }

        contentDescription = item.name
        setOnClickListener { onClick() }
        setOnLongClickListener {
            onLongClick()
            true
        }
    }
}
