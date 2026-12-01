package com.waizusora.terminal

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Read-only, scrollable view of completed lines retained by the native emulator. */
class TerminalScrollbackPanel(context: Context) : LinearLayout(context) {
    private val transcript: TextView
    private val scroll: ScrollView
    var onClose: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        setBackgroundColor(0xFF21252B.toInt())

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(6), dp(8), dp(6))
            setBackgroundColor(0xFF2C313A.toInt())
        }
        val title = TextView(context).apply {
            text = "SCROLLBACK"
            textSize = 12f
            setTextColor(0xFFABB2BF.toInt())
            typeface = Typeface.DEFAULT_BOLD
        }
        header.addView(title, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val live = TextView(context).apply {
            text = "LIVE"
            textSize = 12f
            setTextColor(0xFF61AFEF.toInt())
            setPadding(dp(12), dp(8), dp(12), dp(8))
            isClickable = true
            isFocusable = true
            contentDescription = "Return to live terminal"
            setOnClickListener { onClose?.invoke() }
        }
        header.addView(live, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        transcript = TextView(context).apply {
            textSize = 13f
            setTextColor(0xFFABB2BF.toInt())
            typeface = Typeface.MONOSPACE
            setPadding(dp(10), dp(8), dp(10), dp(8))
            text = "No scrollback yet"
            setTextIsSelectable(true)
        }
        scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(transcript, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun setTranscript(value: String, keepAtBottom: Boolean = false) {
        val wasAtBottom = scroll.getChildAt(0)?.let {
            scroll.scrollY + scroll.height >= it.height - dp(24)
        } ?: true
        transcript.text = value.ifEmpty { "No completed lines in scrollback" }
        if (keepAtBottom && wasAtBottom) {
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
