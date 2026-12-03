package com.nijatva.gallery.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.nijatva.gallery.settings.SortOrder
import com.nijatva.gallery.util.Format
import com.nijatva.vault.sdk.VaultClient

/**
 * The first screen: a title, the count, a sort chip, and the two tabs the reference
 * gallery has - Photos and Folders.
 *
 * Home owns no data. It asks the host for the library, so the same list feeds the
 * grid, the folder cards and the viewer's paging, and there is one answer to "how
 * many photos are there".
 */
class HomePage(context: Context, private val host: Host) : LinearLayout(context) {

    private val content = FrameLayout(context)
    private val subtitle = label(context, "", 13f, Palette.muted)
    private val sortChip = label(context, "", 12f, Palette.onSurface, medium = true)
    private val photosTab = Tab(Glyph.Kind.GRID, "Photos")
    private val foldersTab = Tab(Glyph.Kind.FOLDERS, "Folders")
    private val vaultTab = Tab(Glyph.Kind.LOCK, "Vault")

    private var showingFolders = false
    private var showingVault = false

    /** The grid on screen, so a selection can be read and cleared from up here. */
    private var grid: MediaGridView? = null

    private val selectionCount = label(context, "", 13.5f, Palette.onSurface, medium = true)

    private val selectionBar = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(20), context.dp(6), context.dp(10), context.dp(6))
        setBackgroundColor(Palette.raised)
        visibility = View.GONE
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(Palette.background)

        val header = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(context.dp(20), context.dp(18), context.dp(20), context.dp(10))
        }

        val titleRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(
            label(context, "Gallery", 27f, Palette.onSurface, medium = true),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        titleRow.addView(cameraButton())
        titleRow.addView(moreButton())
        header.addView(titleRow)

        val subRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        subRow.addView(
            subtitle,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        sortChip.apply {
            setPadding(context.dp(10), context.dp(6), context.dp(10), context.dp(6))
            background = rounded(context, 0x00000000, 100, Palette.hairline)
            isClickable = true
            setOnClickListener { cycleSort() }
        }
        subRow.addView(sortChip)
        header.addView(subRow)

        addView(header)

        // The selection bar appears only while something is picked, and "Move to Vault"
        // only when the vault can actually take it: signed with the suite key, installed.
        selectionBar.addView(
            selectionCount,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        if (VaultClient.isConnected(context)) {
            selectionBar.addView(selectionAction("Move to Vault") { moveSelectionToVault() })
        }
        selectionBar.addView(selectionAction("Cancel") { clearSelection() })
        addView(selectionBar)

        addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(divider(context))

        val bar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding(context.dp(6), context.dp(4), context.dp(6), context.dp(6))
            setBackgroundColor(Palette.surface)
        }
        bar.addView(photosTab, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(foldersTab, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(vaultTab, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(bar)

        photosTab.setOnClickListener { show(folders = false) }
        foldersTab.setOnClickListener { show(folders = true) }
        vaultTab.setOnClickListener { showVault() }

        show(folders = false)
    }

    private fun show(folders: Boolean) {
        showingFolders = folders
        showingVault = false
        photosTab.select(!folders)
        foldersTab.select(folders)
        vaultTab.select(false)
        sortChip.visibility = View.VISIBLE
        selectionBar.visibility = View.GONE

        content.removeAllViews()
        val view: View
        if (folders) {
            grid = null
            view = FoldersGrid(context, host)
        } else {
            val photos = MediaGridView(context, host, null)
            photos.onSelectionChanged = { count ->
                selectionCount.text = if (count == 1) "1 selected" else "$count selected"
                selectionBar.visibility = if (count > 0) View.VISIBLE else View.GONE
            }
            grid = photos
            view = photos
        }
        content.addView(
            view,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
        )
        updateSubtitle()
    }

    /** The vault shelf: what Nijatva Vault holds, never what MediaStore holds. */
    private fun showVault() {
        showingFolders = false
        showingVault = true
        photosTab.select(false)
        foldersTab.select(false)
        vaultTab.select(true)
        sortChip.visibility = View.GONE
        selectionBar.visibility = View.GONE
        grid = null

        content.removeAllViews()
        content.addView(
            VaultPage(context, host),
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
        )
        subtitle.text = "Read from Nijatva Vault"
    }

    private fun selectionAction(text: String, onClick: () -> Unit): View =
        label(context, text, 13f, Palette.accent, medium = true).apply {
            setPadding(context.dp(12), context.dp(6), context.dp(12), context.dp(6))
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun clearSelection() {
        grid?.clearSelection()
        selectionBar.visibility = View.GONE
    }

    private fun moveSelectionToVault() {
        val picked = grid?.selectedItems().orEmpty()
        if (picked.isEmpty()) return
        host.moveToVault(picked)
        clearSelection()
    }

    private fun updateSubtitle() {
        val items = host.items()
        subtitle.text = if (showingFolders) {
            val albums = host.albums()
            val total = albums.sumOf { it.totalBytes }
            albums.size.toString() + " folders · " + Format.bytes(total)
        } else {
            Format.itemsAndSize(items.size, items.sumOf { it.sizeBytes })
        }
        sortChip.text = shortSort(host.settings.sort)
    }

    private fun cycleSort() {
        val values = SortOrder.values()
        val next = values[(host.settings.sort.ordinal + 1) % values.size]
        host.updateSettings(host.settings.copy(sort = next))
    }

    private fun shortSort(order: SortOrder): String = when (order) {
        SortOrder.NEWEST -> "Recent"
        SortOrder.OLDEST -> "Oldest"
        SortOrder.NAME -> "Name"
        SortOrder.LARGEST -> "Largest"
    }

    /** Camera entry: the suite is meant to be used as one set of apps. */
    private fun cameraButton(): View = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(context.dp(40), context.dp(40)).apply {
            rightMargin = context.dp(2)
        }
        isClickable = true
        setOnClickListener { host.openCamera() }
        addView(
            Glyph(context, Glyph.Kind.CAMERA, Palette.onSurface, 20),
            FrameLayout.LayoutParams(context.dp(20), context.dp(20), Gravity.CENTER),
        )
    }

    private fun moreButton(): View = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(context.dp(40), context.dp(40))
        isClickable = true
        setOnClickListener { host.openSettings() }
        addView(
            Glyph(context, Glyph.Kind.MORE, Palette.onSurface, 20),
            FrameLayout.LayoutParams(context.dp(20), context.dp(20), Gravity.CENTER),
        )
    }

    /** One bottom-bar tab: glyph over caption, accent when it is the open one. */
    private inner class Tab(kind: Glyph.Kind, caption: String) : LinearLayout(context) {

        private val glyph = Glyph(context, kind, Palette.muted, 21)
        private val text = label(context, caption, 11.5f, Palette.muted, medium = true)

        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            setPadding(0, context.dp(8), 0, context.dp(6))
            addView(glyph, LinearLayout.LayoutParams(context.dp(21), context.dp(21)))
            addView(
                text,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = context.dp(5) },
            )
        }

        fun select(selected: Boolean) {
            val color = if (selected) Palette.accent else Palette.muted
            glyph.setTint(color)
            text.setTextColor(color)
        }
    }
}
