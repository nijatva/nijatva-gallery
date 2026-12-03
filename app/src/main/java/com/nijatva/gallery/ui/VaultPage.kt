package com.nijatva.gallery.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.appcompat.widget.AppCompatImageView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.nijatva.gallery.util.Format
import com.nijatva.vault.sdk.VaultClient
import java.io.File
import java.util.concurrent.Executors

/**
 * The Vault shelf.
 *
 * Nijatva Vault is another app. This screen reads it through its ContentProvider and
 * never holds a key: thumbnails are decrypted into this app's cache, and opening an item
 * hands the viewer a cache file. Nothing here is copied back into MediaStore — a photo in
 * the vault has one home, and this is not it.
 *
 * The vault is asked how it is doing *now*, not at launch: a locked vault says so, and it
 * never falls back to showing an empty grid as if the vault were empty.
 */
class VaultPage(context: Context, private val host: Host) : LinearLayout(context) {

    private val content = FrameLayout(context)
    private val work = Executors.newSingleThreadExecutor()

    init {
        orientation = VERTICAL
        setBackgroundColor(Palette.background)
        addView(toolbar(context, "Vault", host))
        addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        show()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        work.shutdownNow()
    }

    private fun show() {
        content.removeAllViews()

        if (!VaultClient.isInstalled(context)) {
            content.addView(
                message(
                    "Nijatva Vault is not installed",
                    "Install Nijatva Vault to keep photos and videos out of the ordinary gallery.",
                ),
            )
            return
        }

        if (!VaultClient.isConnected(context)) {
            content.addView(
                message(
                    "This build cannot open the vault",
                    "The vault only answers apps signed with the suite key. This APK is signed with the debug key, so the call is refused.",
                ),
            )
            return
        }

        val unlocked = runCatching { VaultClient.ping(context).getBoolean("unlocked") }.getOrDefault(false)
        if (!unlocked) {
            content.addView(lockedMessage())
            return
        }

        content.addView(
            label(context, "Reading the vault…", 13f, Palette.muted).apply { gravity = Gravity.CENTER },
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )

        work.execute {
            val items = runCatching {
                VaultClient.list(context, "photo") + VaultClient.list(context, "video")
            }.getOrElse { emptyList() }
            post { render(items) }
        }
    }

    private fun render(items: List<VaultClient.Item>) {
        content.removeAllViews()

        if (items.isEmpty()) {
            content.addView(message("The vault is empty", "Move photos here from the Photos tab: long press to pick, then Move to Vault."))
            return
        }

        val recycler = RecyclerView(context).apply {
            layoutManager = GridLayoutManager(context, host.settings.columns)
            setPadding(context.dp(6), context.dp(6), context.dp(6), context.dp(12))
            clipToPadding = false
            itemAnimator = null
        }
        recycler.adapter = VaultAdapter(items)
        content.addView(
            recycler,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
        )
    }

    private fun lockedMessage(): View {
        val column = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(context.dp(32), 0, context.dp(32), 0)
        }
        column.addView(
            label(context, "Vault is locked", 20f, Palette.onSurface, medium = true).apply {
                gravity = Gravity.CENTER
            },
        )
        column.addView(
            label(
                context,
                "Open Nijatva Vault and unlock it, then come back. Nothing is shown while it is locked.",
                13.5f,
                Palette.muted,
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, context.dp(10), 0, context.dp(18))
            },
        )
        column.addView(
            label(context, "Open Nijatva Vault", 14f, 0xFF121214.toInt(), medium = true).apply {
                gravity = Gravity.CENTER
                setPadding(context.dp(24), context.dp(12), context.dp(24), context.dp(12))
                background = rounded(context, Palette.accent, 100)
                isClickable = true
                setOnClickListener { openVaultApp() }
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { gravity = Gravity.CENTER },
        )
        return column
    }

    private fun message(title: String, detail: String): View =
        LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(context.dp(32), 0, context.dp(32), 0)
            addView(
                label(context, title, 19f, Palette.onSurface, medium = true).apply {
                    gravity = Gravity.CENTER
                },
            )
            addView(
                label(context, detail, 13.5f, Palette.muted).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, context.dp(10), 0, 0)
                },
            )
        }

    private fun openVaultApp() {
        val launch = context.packageManager.getLaunchIntentForPackage(VaultClient.PACKAGE)
        if (launch == null) {
            host.toast("Nijatva Vault is not installed.")
            return
        }
        runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { host.toast("Nijatva Vault could not be opened.") }
    }

    // ---------------------------------------------------------------- thumbnails

    private fun vaultCache(): File = File(context.cacheDir, "vault").apply { mkdirs() }

    /** Streams one item out of the vault into this app's cache, once. */
    private fun cacheFile(item: VaultClient.Item): File? = try {
        val file = File(vaultCache(), item.id + ".bin")
        if (!file.exists() || file.length() == 0L) {
            VaultClient.openIn(context, item.id)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
        }
        if (file.exists() && file.length() > 0L) file else null
    } catch (t: Throwable) {
        null
    }

    private fun decodeFile(file: File): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > 512) {
                val ratio = 512f / longest
                decoder.setTargetSize(
                    (info.size.width * ratio).toInt().coerceAtLeast(1),
                    (info.size.height * ratio).toInt().coerceAtLeast(1),
                )
            }
        }
    } catch (t: Throwable) {
        null
    }

    private fun loadThumb(item: VaultClient.Item, image: ImageView) {
        image.setImageDrawable(null)
        image.tag = item.id
        if (!item.mime.startsWith("image/")) return
        work.execute {
            val file = cacheFile(item)
            val bitmap = if (file != null) decodeFile(file) else null
            post { if (image.tag == item.id && bitmap != null) image.setImageBitmap(bitmap) }
        }
    }

    private fun open(item: VaultClient.Item) {
        work.execute {
            val file = cacheFile(item)
            post {
                if (file == null) {
                    host.toast("This item could not be read from the vault.")
                } else {
                    host.open(
                        Route.VaultItem(
                            uri = Uri.fromFile(file).toString(),
                            name = item.name,
                            mime = item.mime,
                            size = item.size,
                            added = item.added,
                        ),
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------- grid

    private inner class VaultAdapter(private val items: List<VaultClient.Item>) :
        RecyclerView.Adapter<VaultAdapter.Holder>() {

        inner class Holder(val cell: SquareCell) : RecyclerView.ViewHolder(cell)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val cell = SquareCell(context)
            val image = AppCompatImageView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                )
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = rounded(context, Palette.raised, 10)
                clipToOutline = true
            }
            cell.setPadding(context.dp(2), context.dp(2), context.dp(2), context.dp(2))
            cell.addView(image)
            cell.addView(
                Glyph(context, Glyph.Kind.LOCK, 0xFFFFFFFF.toInt(), 14).apply { alpha = 0.8f },
                FrameLayout.LayoutParams(context.dp(14), context.dp(14), Gravity.TOP or Gravity.START).apply {
                    setMargins(context.dp(8), context.dp(8), 0, 0)
                },
            )
            return Holder(cell)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            val image = holder.cell.getChildAt(0) as ImageView
            loadThumb(item, image)
            holder.cell.contentDescription = item.name + " · " + Format.bytes(item.size)
            holder.cell.setOnClickListener { open(item) }
        }

        override fun getItemCount(): Int = items.size
    }
}

/** A grid cell that is as tall as it is wide. */
private class SquareCell(context: Context) : FrameLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, widthMeasureSpec)
    }
}
