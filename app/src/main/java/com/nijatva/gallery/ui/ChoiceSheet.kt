package com.nijatva.gallery.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/**
 * A single-choice sheet, drawn in the app's own colours.
 *
 * This replaces the framework AlertDialog the settings screen used to open: on a black
 * theme that dialog arrives as a grey slab with the system's accent, which is the one
 * place in the app where the appearance the user picked stops mattering. A ring, the
 * accent, and the same card the Appearance sheet uses costs thirty lines and keeps the
 * app looking like one thing.
 */
class ChoiceSheet(
    context: Context,
    title: String,
    labels: List<String>,
    selected: Int,
    onPick: (Int) -> Unit,
) : Dialog(context) {

    init {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Palette.surface)
                cornerRadius = context.dp(22).toFloat()
                setStroke(context.dp(1), Palette.hairline)
            }
            setPadding(context.dp(20), context.dp(20), context.dp(20), context.dp(8))
        }

        root.addView(
            label(context, title, 18f, Palette.onSurface, medium = true).apply {
                setPadding(0, 0, 0, context.dp(8))
            },
        )

        labels.forEachIndexed { index, text ->
            val chosen = index == selected
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, context.dp(13), 0, context.dp(13))
                isClickable = true
                setOnClickListener {
                    onPick(index)
                    dismiss()
                }
            }

            row.addView(RadioDot(context, chosen))
            row.addView(
                label(
                    context,
                    text,
                    15.5f,
                    if (chosen) Palette.onSurface else Palette.muted,
                    medium = chosen,
                ).apply { setPadding(context.dp(14), 0, 0, 0) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            root.addView(row)
        }

        root.addView(divider(context))
        root.addView(
            label(context, "Cancel", 14f, Palette.muted, medium = true).apply {
                gravity = Gravity.CENTER
                setPadding(0, context.dp(14), 0, context.dp(12))
                isClickable = true
                setOnClickListener { dismiss() }
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        setContentView(root)
        window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setCanceledOnTouchOutside(true)
    }

    /** A ring, filled with the accent when this is the chosen row. */
    private class RadioDot(context: Context, private val checked: Boolean) : View(context) {

        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = context.dp(2).toFloat()
            color = if (checked) Palette.accent else Palette.muted
        }

        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Palette.accent
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val size = context.dp(22)
            setMeasuredDimension(size, size)
        }

        override fun onDraw(canvas: Canvas) {
            val centreX = width / 2f
            val centreY = height / 2f
            val radius = width / 2f - context.dp(1)
            canvas.drawCircle(centreX, centreY, radius, ring)
            if (checked) canvas.drawCircle(centreX, centreY, radius * 0.55f, dot)
        }
    }
}
