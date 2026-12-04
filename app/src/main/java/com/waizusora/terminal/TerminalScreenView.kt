package com.waizusora.terminal

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.View
import kotlin.math.max

/** Draws the libvterm cell grid directly on an Android Canvas. */
class TerminalScreenView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFABB2BF.toInt()
        textSize = 14f * density
        typeface = Typeface.MONOSPACE
    }
    private val fillPaint = Paint().apply { style = Paint.Style.FILL }
    private val linePaint = Paint().apply { style = Paint.Style.STROKE; strokeWidth = max(1f, density) }
    private var screen = IntArray(0)
    private var glyphs = emptyArray<String>()
    private var gridRows = 24
    private var gridColumns = 80
    private var notifiedRows = 0
    private var notifiedColumns = 0
    private var cursorBlinkOn = true
    private val cursorBlink = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            cursorBlinkOn = !cursorBlinkOn
            invalidate()
            postDelayed(this, 530L)
        }
    }
    var onGridChanged: ((rows: Int, columns: Int) -> Unit)? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(cursorBlink)
        cursorBlinkOn = true
        postDelayed(cursorBlink, 530L)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(cursorBlink)
        super.onDetachedFromWindow()
    }

    fun currentGrid(): Pair<Int, Int> = Pair(notifiedRows.coerceAtLeast(1), notifiedColumns.coerceAtLeast(1))

    fun setCells(cells: IntArray, cellGlyphs: Array<String> = emptyArray()) {
        screen = cells
        glyphs = cellGlyphs
        if (cells.size >= 7) {
            gridRows = cells[0].coerceIn(1, 500)
            gridColumns = cells[1].coerceIn(1, 500)
        }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val metrics = textPaint.fontMetrics
        val cellWidth = max(1f, textPaint.measureText("M"))
        val lineHeight = max(1f, metrics.descent - metrics.ascent)
        val availableWidth = max(1, width - paddingLeft - paddingRight)
        val columns = (availableWidth / cellWidth).toInt().coerceIn(1, 500)
        val rows = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            gridRows
        } else {
            max(1, (MeasureSpec.getSize(heightMeasureSpec) - paddingTop - paddingBottom) / lineHeight.toInt().coerceAtLeast(1))
        }.coerceIn(1, 500)
        val desiredHeight = (rows * lineHeight).toInt() + paddingTop + paddingBottom
        setMeasuredDimension(width, resolveSize(desiredHeight, heightMeasureSpec))
        if (columns != notifiedColumns || rows != notifiedRows) {
            notifiedColumns = columns
            notifiedRows = rows
            post { onGridChanged?.invoke(rows, columns) }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(0xFF282C34.toInt())
        if (screen.size < 7) return
        val rows = screen[0].coerceIn(1, 500)
        val columns = screen[1].coerceIn(1, 500)
        if (screen.size < 7 + rows * columns * 5) return
        val cellWidth = max(1f, textPaint.measureText("M"))
        val metrics = textPaint.fontMetrics
        val lineHeight = max(1f, metrics.descent - metrics.ascent)
        val left = paddingLeft.toFloat()
        val top = paddingTop.toFloat()
        val baselineOffset = -metrics.ascent
        val savedTypeface = textPaint.typeface
        val savedSize = textPaint.textSize

        for (row in 0 until rows) {
            val y = top + row * lineHeight
            val firstCellOffset = 7 + (row * columns) * 5
            val lineAttributes = screen[firstCellOffset + 3]
            val doubleWidthLine = TerminalCellLayout.isDoubleWidthLine(lineAttributes)
            val doubleHeightTop = TerminalCellLayout.isDoubleHeightTop(lineAttributes)
            val doubleHeightBottom = TerminalCellLayout.isDoubleHeightBottom(lineAttributes)
            canvas.save()
            // DEC double-height rows occupy their own cell row. Clip the
            // transformed glyphs so they cannot paint into adjacent rows.
            val displayWidth = columns * cellWidth * if (doubleWidthLine) 2f else 1f
            canvas.clipRect(left, y, left + displayWidth, y + lineHeight)
            if (doubleWidthLine) canvas.scale(2f, 1f, left, y)
            if (doubleHeightTop) canvas.scale(1f, 2f, left, y)
            if (doubleHeightBottom) canvas.scale(1f, 2f, left, y + lineHeight)
            for (column in 0 until columns) {
                val offset = 7 + (row * columns + column) * 5
                val codepoint = screen[offset]
                // The leading cell already paints the full two-column
                // background. Do not repaint the continuation with stale
                // attributes retained by libvterm's continuation cell.
                if (TerminalCellLayout.isWideContinuation(codepoint)) continue
                val cellIndex = row * columns + column
                val glyph = glyphs.getOrNull(cellIndex)?.takeIf { it.isNotEmpty() }
                    ?: if (codepoint > 0 && Character.isValidCodePoint(codepoint)) String(Character.toChars(codepoint)) else ""
                val foreground = screen[offset + 1]
                val background = screen[offset + 2]
                val attributes = screen[offset + 3]
                val width = screen[offset + 4]
                val x = left + column * cellWidth
                if (width <= 0) continue
                fillPaint.color = background
                canvas.drawRect(x, y, x + cellWidth * max(1, width), y + lineHeight, fillPaint)
                if (glyph.isEmpty() || glyph == " ") continue
                val textVisible = !TerminalCellLayout.isBlinking(attributes) || cursorBlinkOn
                if (!textVisible) continue
                textPaint.color = foreground
                val cellTextSize = savedSize * if (TerminalCellLayout.isSmall(attributes)) 0.75f else 1f
                textPaint.textSize = cellTextSize
                val cellBaseline = y + baselineOffset + when (TerminalCellLayout.baseline(attributes)) {
                    1 -> -lineHeight * 0.18f
                    2 -> lineHeight * 0.18f
                    else -> 0f
                }
                val bold = (attributes and 1) != 0
                val italic = (attributes and 2) != 0
                val style = when {
                    bold && italic -> Typeface.BOLD_ITALIC
                    bold -> Typeface.BOLD
                    italic -> Typeface.ITALIC
                    else -> Typeface.NORMAL
                }
                textPaint.typeface = Typeface.create(Typeface.MONOSPACE, style)
                canvas.drawText(glyph, x, cellBaseline, textPaint)
                textPaint.textSize = savedSize
                val underlineStyle = TerminalCellLayout.underlineStyle(attributes)
                if (underlineStyle != 0) {
                    linePaint.color = foreground
                    val underlineY = y + lineHeight - max(1f, density)
                    val underlineEnd = x + cellWidth * max(1, width)
                    when (underlineStyle) {
                        2 -> {
                            canvas.drawLine(x, underlineY - max(2f, density * 2f),
                                underlineEnd, underlineY - max(2f, density * 2f), linePaint)
                            canvas.drawLine(x, underlineY, underlineEnd, underlineY, linePaint)
                        }
                        3 -> {
                            val wave = Path().apply {
                                moveTo(x, underlineY)
                                val step = max(2f, density * 3f)
                                var px = x
                                var up = true
                                while (px < underlineEnd) {
                                    val next = minOf(px + step, underlineEnd)
                                    lineTo((px + next) / 2f,
                                        underlineY + if (up) -step / 2f else step / 2f)
                                    lineTo(next, underlineY)
                                    px = next
                                    up = !up
                                }
                            }
                            canvas.drawPath(wave, linePaint)
                        }
                        else -> canvas.drawLine(x, underlineY, underlineEnd, underlineY, linePaint)
                    }
                }
                if ((attributes and 8) != 0) {
                    linePaint.color = foreground
                    canvas.drawLine(x, y + lineHeight * 0.55f, x + cellWidth * max(1, width),
                        y + lineHeight * 0.55f, linePaint)
                }
            }
            canvas.restore()
        }

        val cursorRow = screen[2]
        val cursorColumn = screen[3]
        val cursorVisible = screen[4] != 0
        val cursorShape = screen[5].coerceIn(1, 3)
        val cursorBlink = screen[6] != 0
        if (cursorVisible && (!cursorBlink || cursorBlinkOn) &&
            cursorRow in 0 until rows && cursorColumn in 0 until columns) {
            val cursorRowOffset = 7 + (cursorRow * columns) * 5
            val cursorLineAttributes = screen[cursorRowOffset + 3]
            val cursorDoubleWidth = TerminalCellLayout.isDoubleWidthLine(cursorLineAttributes)
            val cursorDoubleHeightTop = TerminalCellLayout.isDoubleHeightTop(cursorLineAttributes)
            val cursorDoubleHeightBottom = TerminalCellLayout.isDoubleHeightBottom(cursorLineAttributes)
            val x = left + cursorColumn * cellWidth
            val y = top + cursorRow * lineHeight
            val displayWidth = columns * cellWidth * if (cursorDoubleWidth) 2f else 1f
            canvas.save()
            canvas.clipRect(left, y, left + displayWidth, y + lineHeight)
            if (cursorDoubleWidth) canvas.scale(2f, 1f, left, y)
            if (cursorDoubleHeightTop) canvas.scale(1f, 2f, left, y)
            if (cursorDoubleHeightBottom) canvas.scale(1f, 2f, left, y + lineHeight)

            val offset = 7 + (cursorRow * columns + cursorColumn) * 5
            val codepoint = screen[offset]
            val cursorGlyph = glyphs.getOrNull(cursorRow * columns + cursorColumn)?.takeIf { it.isNotEmpty() }
                ?: if (codepoint > 0 && Character.isValidCodePoint(codepoint)) String(Character.toChars(codepoint)) else ""
            val cursorBackground = screen[offset + 2]
            val attributes = screen[offset + 3]
            // Apply the same row transform and clipping as the glyph renderer.
            val cursorCellWidth = screen[offset + 4].coerceIn(1, 2)
            val cursorWidth = cellWidth * minOf(cursorCellWidth, columns - cursorColumn)
            fillPaint.color = 0xFF61AFEF.toInt()
            when (cursorShape) {
                1 -> canvas.drawRect(x, y, x + cursorWidth, y + lineHeight, fillPaint)
                2 -> canvas.drawRect(x, y + lineHeight - max(1f, density * 2f),
                    x + cursorWidth, y + lineHeight, fillPaint)
                else -> canvas.drawRect(x, y, x + max(1f, density * 2f),
                    y + lineHeight, fillPaint)
            }
            if (cursorShape == 1 && cursorGlyph.isNotEmpty() && cursorGlyph != " ") {
                val bold = (attributes and 1) != 0
                val italic = (attributes and 2) != 0
                val style = when {
                    bold && italic -> Typeface.BOLD_ITALIC
                    bold -> Typeface.BOLD
                    italic -> Typeface.ITALIC
                    else -> Typeface.NORMAL
                }
                textPaint.typeface = Typeface.create(Typeface.MONOSPACE, style)
                textPaint.color = cursorBackground
                canvas.drawText(cursorGlyph, x, y + baselineOffset, textPaint)
            }
            canvas.restore()
        }
        textPaint.typeface = savedTypeface
        textPaint.textSize = savedSize
    }
}
