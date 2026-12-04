package com.capmotion.studio

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable

object AppTheme {
    // Master Specification Design System Colors
    const val BG_MAIN = "#101114"
    const val BG_SECONDARY = "#18191D"
    const val BG_TOOLBAR = "#202126"
    const val BG_CARD = "#25262B"
    const val BORDER = "#34353B"
    const val TEXT_PRIMARY = "#FFFFFF"
    const val TEXT_SECONDARY = "#A1A2AA"
    const val ACCENT = "#20D9C5"
    const val ACCENT_SECONDARY = "#36A8FF"
    const val DANGER = "#FF5252"

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun roundedBg(
        context: Context,
        colorHex: String,
        radiusDp: Int = 10,
        strokeHex: String? = null,
        strokeDp: Int = 1
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(colorHex))
            cornerRadius = dp(context, radiusDp).toFloat()
            if (strokeHex != null) {
                setStroke(dp(context, strokeDp), Color.parseColor(strokeHex))
            }
        }
    }

    fun gradientBg(
        context: Context,
        startHex: String,
        endHex: String,
        radiusDp: Int = 12
    ): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor(startHex), Color.parseColor(endHex))
        ).apply {
            cornerRadius = dp(context, radiusDp).toFloat()
        }
    }
}

/**
 * Clean Custom Vector Icons (No Emojis)
 */
enum class IconType {
    PLUS, HOME, TEMPLATES, INBOX, PROFILE, SETTINGS, BELL,
    VIDEO, AI_SPARK, FOLDER, MORE_VERT, TRASH, RESTORE,
    BACK, UNDO, REDO, PLAY, PAUSE, SEARCH
}

class VectorIconDrawable(
    private val type: IconType,
    private val tintHex: String = AppTheme.TEXT_PRIMARY,
    private val strokeWidthPx: Float = 4.2f
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor(tintHex)
        style = Paint.Style.STROKE
        strokeWidth = strokeWidthPx
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor(tintHex)
        style = Paint.Style.FILL
    }

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(w, h) * 0.36f

        when (type) {
            IconType.PLUS -> {
                canvas.drawLine(cx - r, cy, cx + r, cy, paint)
                canvas.drawLine(cx, cy - r, cx, cy + r, paint)
            }
            IconType.HOME -> {
                val p = Path().apply {
                    moveTo(cx - r, cy - r * 0.1f)
                    lineTo(cx, cy - r)
                    lineTo(cx + r, cy - r * 0.1f)
                    moveTo(cx - r * 0.72f, cy - r * 0.25f)
                    lineTo(cx - r * 0.72f, cy + r * 0.85f)
                    lineTo(cx + r * 0.72f, cy + r * 0.85f)
                    lineTo(cx + r * 0.72f, cy - r * 0.25f)
                }
                canvas.drawPath(p, paint)
            }
            IconType.TEMPLATES -> {
                val s = r * 0.42f
                val gap = r * 0.16f
                canvas.drawRoundRect(cx - r, cy - r, cx - gap, cy - gap, 4f, 4f, paint)
                canvas.drawRoundRect(cx + gap, cy - r, cx + r, cy - gap, 4f, 4f, paint)
                canvas.drawRoundRect(cx - r, cy + gap, cx - gap, cy + r, 4f, 4f, paint)
                canvas.drawRoundRect(cx + gap, cy + gap, cx + r, cy + r, 4f, 4f, paint)
            }
            IconType.INBOX -> {
                canvas.drawRoundRect(cx - r, cy - r * 0.7f, cx + r, cy + r * 0.7f, 5f, 5f, paint)
                val p = Path().apply {
                    moveTo(cx - r * 0.85f, cy - r * 0.55f)
                    lineTo(cx, cy + r * 0.1f)
                    lineTo(cx + r * 0.85f, cy - r * 0.55f)
                }
                canvas.drawPath(p, paint)
            }
            IconType.PROFILE -> {
                canvas.drawCircle(cx, cy - r * 0.35f, r * 0.36f, paint)
                val arc = RectF(cx - r * 0.8f, cy + r * 0.15f, cx + r * 0.8f, cy + r * 1.35f)
                canvas.drawArc(arc, 200f, 140f, false, paint)
            }
            IconType.SETTINGS -> {
                canvas.drawCircle(cx, cy, r * 0.42f, paint)
                for (i in 0 until 6) {
                    val ang = Math.toRadians(i * 60.0)
                    val x1 = cx + (r * 0.68f * Math.cos(ang)).toFloat()
                    val y1 = cy + (r * 0.68f * Math.sin(ang)).toFloat()
                    val x2 = cx + (r * 0.98f * Math.cos(ang)).toFloat()
                    val y2 = cy + (r * 0.98f * Math.sin(ang)).toFloat()
                    canvas.drawLine(x1, y1, x2, y2, paint)
                }
            }
            IconType.BELL -> {
                val p = Path().apply {
                    moveTo(cx - r * 0.75f, cy + r * 0.45f)
                    lineTo(cx + r * 0.75f, cy + r * 0.45f)
                    moveTo(cx - r * 0.55f, cy + r * 0.45f)
                    lineTo(cx - r * 0.55f, cy - r * 0.15f)
                    arcTo(RectF(cx - r * 0.55f, cy - r * 0.75f, cx + r * 0.55f, cy + r * 0.35f), 180f, 180f)
                    lineTo(cx + r * 0.55f, cy + r * 0.45f)
                }
                canvas.drawPath(p, paint)
                canvas.drawCircle(cx, cy + r * 0.78f, r * 0.14f, fillPaint)
            }
            IconType.VIDEO -> {
                canvas.drawRoundRect(cx - r, cy - r * 0.65f, cx + r * 0.45f, cy + r * 0.65f, 6f, 6f, paint)
                val p = Path().apply {
                    moveTo(cx + r * 0.48f, cy - r * 0.25f)
                    lineTo(cx + r, cy - r * 0.55f)
                    lineTo(cx + r, cy + r * 0.55f)
                    lineTo(cx + r * 0.48f, cy + r * 0.25f)
                }
                canvas.drawPath(p, paint)
            }
            IconType.AI_SPARK -> {
                val p = Path().apply {
                    moveTo(cx, cy - r)
                    quadTo(cx, cy, cx + r, cy)
                    quadTo(cx, cy, cx, cy + r)
                    quadTo(cx, cy, cx - r, cy)
                    quadTo(cx, cy, cx, cy - r)
                }
                canvas.drawPath(p, paint)
            }
            IconType.FOLDER -> {
                val p = Path().apply {
                    moveTo(cx - r, cy - r * 0.65f)
                    lineTo(cx - r * 0.2f, cy - r * 0.65f)
                    lineTo(cx, cy - r * 0.38f)
                    lineTo(cx + r, cy - r * 0.38f)
                    lineTo(cx + r, cy + r * 0.72f)
                    lineTo(cx - r, cy + r * 0.72f)
                    close()
                }
                canvas.drawPath(p, paint)
            }
            IconType.MORE_VERT -> {
                canvas.drawCircle(cx, cy - r * 0.58f, r * 0.13f, fillPaint)
                canvas.drawCircle(cx, cy, r * 0.13f, fillPaint)
                canvas.drawCircle(cx, cy + r * 0.58f, r * 0.13f, fillPaint)
            }
            IconType.TRASH -> {
                canvas.drawLine(cx - r * 0.8f, cy - r * 0.5f, cx + r * 0.8f, cy - r * 0.5f, paint)
                canvas.drawLine(cx - r * 0.3f, cy - r * 0.82f, cx + r * 0.3f, cy - r * 0.82f, paint)
                canvas.drawRoundRect(cx - r * 0.6f, cy - r * 0.5f, cx + r * 0.6f, cy + r * 0.85f, 4f, 4f, paint)
            }
            IconType.RESTORE -> {
                val arc = RectF(cx - r * 0.75f, cy - r * 0.75f, cx + r * 0.75f, cy + r * 0.75f)
                canvas.drawArc(arc, -40f, 280f, false, paint)
                canvas.drawLine(cx - r * 0.75f, cy - r * 0.15f, cx - r * 0.4f, cy - r * 0.45f, paint)
            }
            IconType.BACK -> {
                val p = Path().apply {
                    moveTo(cx + r * 0.3f, cy - r * 0.7f)
                    lineTo(cx - r * 0.45f, cy)
                    lineTo(cx + r * 0.3f, cy + r * 0.7f)
                }
                canvas.drawPath(p, paint)
            }
            IconType.UNDO -> {
                val arc = RectF(cx - r * 0.7f, cy - r * 0.45f, cx + r * 0.7f, cy + r * 0.85f)
                canvas.drawArc(arc, 180f, 150f, false, paint)
                canvas.drawLine(cx - r * 0.7f, cy + r * 0.15f, cx - r * 0.3f, cy - r * 0.15f, paint)
            }
            IconType.REDO -> {
                val arc = RectF(cx - r * 0.7f, cy - r * 0.45f, cx + r * 0.7f, cy + r * 0.85f)
                canvas.drawArc(arc, 210f, 150f, false, paint)
                canvas.drawLine(cx + r * 0.7f, cy + r * 0.15f, cx + r * 0.3f, cy - r * 0.15f, paint)
            }
            IconType.PLAY -> {
                val p = Path().apply {
                    moveTo(cx - r * 0.45f, cy - r * 0.65f)
                    lineTo(cx + r * 0.72f, cy)
                    lineTo(cx - r * 0.45f, cy + r * 0.65f)
                    close()
                }
                canvas.drawPath(p, fillPaint)
            }
            IconType.PAUSE -> {
                canvas.drawLine(cx - r * 0.35f, cy - r * 0.6f, cx - r * 0.35f, cy + r * 0.6f, paint)
                canvas.drawLine(cx + r * 0.35f, cy - r * 0.6f, cx + r * 0.35f, cy + r * 0.6f, paint)
            }
            IconType.SEARCH -> {
                canvas.drawCircle(cx - r * 0.18f, cy - r * 0.18f, r * 0.52f, paint)
                canvas.drawLine(cx + r * 0.22f, cy + r * 0.22f, cx + r * 0.82f, cy + r * 0.82f, paint)
            }
        }
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        fillPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        fillPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
