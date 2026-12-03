package com.nijatva.gallery.ui

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import androidx.exifinterface.media.ExifInterface
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.nijatva.gallery.NijatvaMediaIntents
import com.nijatva.gallery.model.MediaItem
import com.nijatva.gallery.util.Format
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

/**
 * One photo or video at a time, swiped left and right.
 *
 * Photos are decoded at screen size off the main thread rather than handed to
 * `setImageURI`: a 50 MP photo decoded full size is 200 MB of bitmap and a crash on a
 * mid-range phone. Videos get the platform [VideoView] with its own controls, which
 * keeps a media library dependency out of the build.
 */
class ViewerPage(
    context: Context,
    private val host: Host,
    albumId: Long?,
    startIndex: Int,
    explicit: List<MediaItem>? = null,
) : FrameLayout(context) {

    private val items: List<MediaItem> = explicit ?: host.itemsFor(albumId)
    private val pager = ViewPager2(context)
    private val counter = label(context, "", 13f, 0xFFFFFFFF.toInt(), medium = true).apply {
        gravity = Gravity.CENTER
    }
    private val decoder = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private val adapter = PagerAdapter()

    /**
     * Every player a page has opened, by page index.
     *
     * Keyed, not just collected: ViewPager2 keeps the neighbouring pages alive, and two
     * live players meant the previous video's sound carried on under the new picture.
     */
    private val players = mutableMapOf<Int, MediaPlayer>()

    /** Pages whose player has reached onPrepared, so one can start on a swipe. */
    private val ready = mutableSetOf<Int>()

    private fun releasePlayers() {
        players.values.forEach { player -> runCatching { player.release() } }
        players.clear()
        ready.clear()
    }

    /** Only the page on screen may make a sound. */
    private fun stopOthers(current: Int) {
        players.forEach { (page, player) ->
            if (page == current) return@forEach
            runCatching {
                if (player.isPlaying) player.pause()
                player.seekTo(0)
            }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        releasePlayers()
        // Decrypted vault previews do not outlive the screen that showed them.
        File(context.cacheDir, "vault").listFiles()?.forEach { file -> file.delete() }
    }

    init {
        setBackgroundColor(0xFF000000.toInt())

        if (items.isEmpty()) {
            addView(
                label(context, "Nothing to show.", 14f, 0xFFA8A8AE.toInt()).apply { gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER,
                ),
            )
        } else {
            buildPager(startIndex)
        }
    }

    private fun buildPager(startIndex: Int) {
        pager.adapter = adapter
        pager.offscreenPageLimit = 1
        pager.setBackgroundColor(0xFF000000.toInt())
        addView(
            pager,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
        )
        addView(
            buildBar(),
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP),
        )
        addView(
            buildActions(),
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM),
        )

        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                showCounter(position)
                stopOthers(position)
                // Swiping onto a video that was prepared while off screen starts it here;
                // its onPrepared already ran, and only the page on screen may play.
                if (host.settings.autoplayVideos && position in ready) {
                    runCatching { players[position]?.start() }
                }
            }
        })

        val start = startIndex.coerceIn(0, max(0, items.size - 1))
        pager.setCurrentItem(start, false)
        showCounter(start)
    }

    private fun showCounter(position: Int) {
        counter.text = (position + 1).toString() + " / " + items.size
    }

    private fun current(): MediaItem? = items.getOrNull(pager.currentItem)

    /**
     * Hands the photo to the Nijatva Photo Editor, and to any other editor when that app
     * is not installed. A soft dependency: the gallery has no idea whether the editor
     * exists, and nothing here can fail the viewer.
     */
    private fun edit(item: MediaItem) {
        if (item.isVideo) {
            host.toast("The editor handles photos, not videos.")
            return
        }
        NijatvaMediaIntents.editImage(
            context,
            item.uri.toString(),
            item.mimeType.ifBlank { "image/*" },
        )
    }

    private fun buildBar(): View {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(8), context.dp(8), context.dp(8), context.dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xC0000000.toInt(), 0x00000000),
            )
        }
        bar.addView(iconButton(Glyph.Kind.BACK) { host.back() })
        bar.addView(counter, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        // A spacer keeps the counter optically centred now that the three actions
        // have moved to the bottom, where their labels have room.
        bar.addView(View(context), LinearLayout.LayoutParams(context.dp(44), context.dp(44)))
        return bar
    }

    /**
     * The actions, at the bottom and with words under the icons.
     *
     * Three unlabelled glyphs in the top bar made people guess what the pencil did;
     * a caption costs one line and answers the question before it is asked.
     */
    private fun buildActions(): View {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(context.dp(8), context.dp(10), context.dp(8), context.dp(20))
            // Near-opaque: the photo may run under it, the video's controls never do.
            background = GradientDrawable().apply { setColor(0xE6000000.toInt()) }
        }
        bar.addView(action(Glyph.Kind.SHARE, "Share") { current()?.let { host.share(it) } })
        bar.addView(action(Glyph.Kind.EDIT, "Edit") { current()?.let { edit(it) } })
        bar.addView(action(Glyph.Kind.INFO, "Details") { current()?.let { showInfo(it) } })
        return bar
    }

    private fun action(kind: Glyph.Kind, caption: String, onClick: () -> Unit): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            setPadding(0, context.dp(4), 0, 0)
            setOnClickListener { onClick() }
            // Both children are told to centre themselves: with a weighted column and a
            // wrap-content label, the caption used to sit at the column's left edge while
            // the glyph sat in the middle, so every label pointed at the wrong icon.
            addView(
                Glyph(context, kind, 0xFFFFFFFF.toInt(), 22),
                LinearLayout.LayoutParams(context.dp(22), context.dp(22)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                },
            )
            addView(
                label(context, caption, 11.5f, 0xFFFFFFFF.toInt(), medium = true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, context.dp(5), 0, 0)
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

    private fun iconButton(kind: Glyph.Kind, onClick: () -> Unit): View = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(context.dp(44), context.dp(44))
        isClickable = true
        setOnClickListener { onClick() }
        addView(
            Glyph(context, kind, 0xFFFFFFFF.toInt(), 21),
            FrameLayout.LayoutParams(context.dp(21), context.dp(21), Gravity.CENTER),
        )
    }

    private inner class PagerAdapter : RecyclerView.Adapter<PagerAdapter.PageHolder>() {

        inner class PageHolder(val frame: FrameLayout) : RecyclerView.ViewHolder(frame)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder =
            PageHolder(
                FrameLayout(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                },
            )

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            val frame = holder.frame
            frame.removeAllViews()
            val item = items[position]
            val page: View = if (item.isVideo) buildVideo(item, position) else buildPhoto(item)
            frame.addView(
                page,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
            )
        }

        override fun onViewRecycled(holder: PageHolder) {
            // The page is gone from the window: let go of its player now, not at close.
            val page = holder.frame.getChildAt(0)
            (page?.tag as? Int)?.let { index ->
                players.remove(index)?.let { player -> runCatching { player.release() } }
                ready.remove(index)
            }
            if (page != null) page.tag = null
            holder.frame.removeAllViews()
        }

        override fun getItemCount(): Int = items.size
    }

    private fun buildPhoto(item: MediaItem): View {
        val image = ZoomImageView(context)
        val key = item.uri.toString()
        image.tag = key
        image.contentDescription = item.name

        val metrics = resources.displayMetrics
        val target = max(metrics.widthPixels, metrics.heightPixels)

        decoder.execute {
            val bitmap = decode(item, target)
            main.post {
                if (image.tag == key && bitmap != null) image.setImageBitmap(bitmap)
            }
        }
        return image
    }

    /**
     * A video, played on a [TextureView] rather than a VideoView.
     *
     * Two things this fixes. A VideoView paints into its own surface layer, which is why
     * a video comes out black in a screenshot and, inside a pager, can stay black on
     * screen as well; a TextureView is an ordinary view and composites like one. And the
     * controls are ours, laid out above the action bar: the platform MediaController
     * anchors to the bottom of the video, so Share, Edit and Details were drawn on top of
     * the scrub bar.
     */
    private fun buildVideo(item: MediaItem, position: Int): View {
        val wrapper = FrameLayout(context).apply { setBackgroundColor(0xFF000000.toInt()) }

        val texture = TextureView(context)
        wrapper.addView(
            texture,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ).apply { bottomMargin = context.dp(CONTROLS_DP + ACTIONS_DP) },
        )

        val player = MediaPlayer()
        players[position] = player
        wrapper.tag = position

        var prepared = false
        var videoWidth = 0
        var videoHeight = 0

        val playGlyph = Glyph(context, Glyph.Kind.PLAY, 0xFFFFFFFF.toInt(), 20)
        val pauseGlyph = Glyph(context, Glyph.Kind.PAUSE, 0xFFFFFFFF.toInt(), 20).apply {
            visibility = View.GONE
        }
        val playPause = FrameLayout(context).apply {
            isClickable = true
            addView(playGlyph, FrameLayout.LayoutParams(context.dp(20), context.dp(20), Gravity.CENTER))
            addView(pauseGlyph, FrameLayout.LayoutParams(context.dp(20), context.dp(20), Gravity.CENTER))
        }

        val elapsed = label(context, "0:00", 11.5f, 0xFFFFFFFF.toInt(), medium = true)
        val total = label(context, "0:00", 11.5f, 0xFFFFFFFF.toInt(), medium = true)

        val seek = SeekBar(context).apply {
            max = 1000
            progressTintList = ColorStateList.valueOf(0xFFFFFFFF.toInt())
            thumbTintList = ColorStateList.valueOf(0xFFFFFFFF.toInt())
        }

        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(12), 0, context.dp(16), 0)
            addView(playPause, LinearLayout.LayoutParams(context.dp(40), context.dp(40)))
            addView(
                elapsed,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { rightMargin = context.dp(10) },
            )
            addView(seek, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(
                total,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { leftMargin = context.dp(10) },
            )
        }

        wrapper.addView(
            controls,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                context.dp(CONTROLS_DP),
                Gravity.BOTTOM,
            ).apply { bottomMargin = context.dp(ACTIONS_DP) },
        )

        fun showPlaying(playing: Boolean) {
            playGlyph.visibility = if (playing) View.GONE else View.VISIBLE
            pauseGlyph.visibility = if (playing) View.VISIBLE else View.GONE
        }

        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                player.setSurface(Surface(surface))
                applyVideoAspect(texture, videoWidth, videoHeight)
            }

            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                applyVideoAspect(texture, videoWidth, videoHeight)
            }

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                player.setSurface(null)
                return true
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }

        playPause.setOnClickListener {
            if (!prepared) return@setOnClickListener
            runCatching {
                if (player.isPlaying) player.pause() else player.start()
                showPlaying(player.isPlaying)
            }
        }

        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                if (fromUser && prepared) {
                    runCatching { player.seekTo((player.duration.toLong() * value / 1000L).toInt()) }
                }
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit

            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })

        player.setOnPreparedListener { media ->
            prepared = true
            ready += position
            total.text = Format.duration(media.duration.toLong())
            if (host.settings.autoplayVideos && position == pager.currentItem) media.start()
            showPlaying(media.isPlaying)
        }
        player.setOnVideoSizeChangedListener { _, width, height ->
            videoWidth = width
            videoHeight = height
            applyVideoAspect(texture, width, height)
        }
        player.setOnCompletionListener { showPlaying(false) }
        player.setOnErrorListener { _, _, _ ->
            host.toast("This video will not play here.")
            true
        }

        runCatching {
            player.setDataSource(context, item.uri)
            player.prepareAsync()
        }.onFailure {
            host.toast("This video will not play here.")
        }

        // A half-second tick keeps the bar honest without a listener per frame; it stops
        // itself the moment the page leaves the window.
        val ticker = object : Runnable {
            override fun run() {
                if (!wrapper.isAttachedToWindow) return
                if (prepared) {
                    runCatching {
                        val duration = player.duration.coerceAtLeast(1)
                        seek.progress = (1000L * player.currentPosition / duration).toInt()
                        elapsed.text = Format.duration(player.currentPosition.toLong())
                        showPlaying(player.isPlaying)
                    }
                }
                main.postDelayed(this, 500)
            }
        }
        main.post(ticker)

        return wrapper
    }

    /** Letterbox the picture inside the texture view instead of stretching it. */
    private fun applyVideoAspect(texture: TextureView, videoWidth: Int, videoHeight: Int) {
        if (videoWidth <= 0 || videoHeight <= 0) return
        val viewWidth = texture.width.toFloat()
        val viewHeight = texture.height.toFloat()
        if (viewWidth <= 0f || viewHeight <= 0f) return

        val ratio = min(viewWidth / videoWidth, viewHeight / videoHeight)
        val matrix = Matrix()
        matrix.setScale(ratio, ratio)
        matrix.postTranslate(
            (viewWidth - videoWidth * ratio) / 2f,
            (viewHeight - videoHeight * ratio) / 2f,
        )
        texture.setTransform(matrix)
    }

    /** Screen-sized decode: ImageDecoder downsamples while it reads, not after. */
    private fun decode(item: MediaItem, targetPx: Int): Bitmap? = try {
        // A vault item is a file in this app's cache, not a MediaStore row.
        val source = if (item.uri.scheme == "file") {
            ImageDecoder.createSource(File(item.uri.path.orEmpty()))
        } else {
            ImageDecoder.createSource(context.contentResolver, item.uri)
        }
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            val longest = max(width, height)
            if (longest > targetPx && longest > 0) {
                val ratio = targetPx.toFloat() / longest
                decoder.setTargetSize(
                    (width * ratio).toInt().coerceAtLeast(1),
                    (height * ratio).toInt().coerceAtLeast(1),
                )
            }
        }
    } catch (t: Throwable) {
        null
    }

    private fun showInfo(item: MediaItem) {
        val dialog = Dialog(context)
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(22), context.dp(20), context.dp(22), context.dp(16))
            background = rounded(context, Palette.surface, 20)
        }

        content.addView(sectionHeading(context, "Details"))
        content.addView(gap(context, 10))

        row(content, "Name", item.name)
        row(content, "Folder", item.bucketName)
        row(content, "Type", (if (item.isVideo) "Video · " else "Photo · ") + item.mimeType)
        row(content, "Size", Format.bytes(item.sizeBytes))
        row(content, "Dimensions", Format.dimensions(item.width, item.height))
        row(content, "Taken", Format.date(item.dateSeconds))
        if (item.isVideo) row(content, "Length", Format.duration(item.durationMs))
        exifRows(item).forEach { entry -> row(content, entry.first, entry.second) }

        content.addView(
            label(context, "Close", 14f, Palette.accent, medium = true).apply {
                gravity = Gravity.CENTER
                setPadding(0, context.dp(16), 0, 0)
                isClickable = true
                setOnClickListener { dialog.dismiss() }
            },
        )

        val scroll = ScrollView(context).apply { addView(content) }
        dialog.setContentView(
            scroll,
            ViewGroup.LayoutParams(context.dp(320), ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.show()
    }

    private fun row(parent: LinearLayout, key: String, value: String) {
        val line = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, context.dp(6), 0, context.dp(6))
        }
        line.addView(
            label(context, key, 13f, Palette.muted),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        line.addView(
            label(context, value, 13f, Palette.onSurface, medium = true).apply { gravity = Gravity.END },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.25f),
        )
        parent.addView(line)
    }

    /**
     * The camera settings, read from the original file. This is also the honest answer
     * to "what does stripping remove": everything listed here except the date and the
     * pixel size goes when the photo is shared.
     */
    private fun exifRows(item: MediaItem): List<Pair<String, String>> {
        if (item.isVideo) return emptyList()
        val rows = ArrayList<Pair<String, String>>()
        try {
            context.contentResolver.openInputStream(item.uri)?.use { stream ->
                val exif = ExifInterface(stream)

                val make = exif.getAttribute(ExifInterface.TAG_MAKE)
                val model = exif.getAttribute(ExifInterface.TAG_MODEL)
                if (make != null || model != null) {
                    rows += "Camera" to listOfNotNull(make, model).joinToString(" ")
                }
                exif.getAttribute(ExifInterface.TAG_LENS_MODEL)?.let { rows += "Lens" to it }
                exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { rows += "Aperture" to ("f/" + it) }
                exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.let { rows += "Shutter" to (it + " s") }
                exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)?.let { rows += "Focal length" to (it + " mm") }
                exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { rows += "ISO" to it }
                exif.getAttribute(ExifInterface.TAG_SOFTWARE)?.let { rows += "Software" to it }

                val coordinates = FloatArray(2)
                if (exif.getLatLong(coordinates)) rows += "Location" to "Present in EXIF"
            }
        } catch (t: Throwable) {
            rows += "EXIF" to "Not readable"
        }
        return rows
    }

    private companion object {
        /** Height of the video's own control row, in dp. */
        const val CONTROLS_DP = 48

        /** Height of the Share / Edit / Details bar the viewer draws itself. */
        const val ACTIONS_DP = 78
    }
}
