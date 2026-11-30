package com.waizusora.terminal

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

private object OneDark {
    const val background = 0xFF282C34.toInt()
    const val surface = 0xFF21252B.toInt()
    const val elevated = 0xFF2C313A.toInt()
    const val border = 0xFF3E4451.toInt()
    const val foreground = 0xFFABB2BF.toInt()
    const val blue = 0xFF61AFEF.toInt()
    const val green = 0xFF98C379.toInt()
    const val red = 0xFFE06C75.toInt()
}

private fun Context.dp(value: Int): Int =
    (value * resources.displayMetrics.density).toInt()

private data class TerminalSession(val id: Int) {
    val title: String get() = "Terminal $id"
}

class MainActivity : Activity() {
    private val sessions = mutableListOf(TerminalSession(1))
    private var nextSessionId = 2
    private var activeSessionId = 1
    private lateinit var terminalStorage: TerminalStorage
    private lateinit var commandRouter: TerminalCommandRouter
    private lateinit var drawer: SessionDrawerView
    private lateinit var scrim: View
    private var drawerOpen = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = OneDark.surface
        window.navigationBarColor = OneDark.surface
        NativeBridge.nativeVersion()
        terminalStorage = TerminalStorage(this)
        val runtimeArchitecture = when (android.os.Build.SUPPORTED_ABIS.firstOrNull()) {
            "arm64-v8a" -> "aarch64"
            "x86_64" -> "x86_64"
            else -> throw IllegalStateException("Unsupported Terminal runtime architecture")
        }
        commandRouter = TerminalCommandRouter(
            requestPermission = { target ->
                if (target == "storage" || target == "microsd") {
                    terminalStorage.beginMicroSdSelection(TerminalStorage.REQUEST_MICRO_SD)
                }
            },
            taCommands = TaCommandService(
                UserspaceRuntimeManager(terminalStorage.root),
                runtimeArchitecture,
                terminalStorage.home
            )
        )

        val root = object : FrameLayout(this) {
            private var downX = 0f
            private var downY = 0f

            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    downX = event.x
                    downY = event.y
                }
                val handled = super.dispatchTouchEvent(event)
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (kotlin.math.abs(dx) > dp(72) && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                        if (drawerOpen && dx < 0) closeDrawer()
                        else if (!drawerOpen && downX < dp(28) && dx > 0) openDrawer()
                    }
                }
                return handled
            }
        }.apply { setBackgroundColor(OneDark.background) }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(OneDark.background)
        }
        val terminal = TerminalSurface(this)
        content.addView(terminal, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        content.addView(ExtraKeysView(this), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        root.addView(content, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        scrim = View(this).apply {
            setBackgroundColor(0x99000000.toInt())
            visibility = View.GONE
            setOnClickListener { closeDrawer() }
        }
        root.addView(scrim, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        drawer = SessionDrawerView(this)
        drawer.onCreateSession = { createSession() }
        drawer.onSelectSession = { selectSession(it) }
        drawer.onCloseSession = { closeSession(it) }
        val drawerWidth = minOf((resources.displayMetrics.widthPixels * 0.84f).toInt(), dp(360))
        root.addView(drawer, FrameLayout.LayoutParams(
            drawerWidth, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START
        ))
        drawer.visibility = View.GONE
        refreshDrawer()
        setContentView(root)
    }

    @Deprecated("Replace with Activity Result API when command host is integrated")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == TerminalStorage.REQUEST_MICRO_SD) terminalStorage.persistMicroSdGrant(resultCode, data)
    }

    private fun openDrawer() {
        drawerOpen = true
        scrim.visibility = View.VISIBLE
        drawer.visibility = View.VISIBLE
        drawer.bringToFront()
    }

    private fun closeDrawer() {
        drawerOpen = false
        drawer.visibility = View.GONE
        scrim.visibility = View.GONE
    }

    private fun createSession() {
        val session = TerminalSession(nextSessionId++)
        sessions += session
        activeSessionId = session.id
        refreshDrawer()
        closeDrawer()
    }

    private fun selectSession(id: Int) {
        if (sessions.any { it.id == id }) activeSessionId = id
        refreshDrawer()
        closeDrawer()
    }

    private fun closeSession(id: Int) {
        sessions.removeAll { it.id == id }
        if (sessions.isEmpty()) {
            val replacement = TerminalSession(nextSessionId++)
            sessions += replacement
            activeSessionId = replacement.id
        } else if (activeSessionId == id) {
            activeSessionId = sessions.first().id
        }
        refreshDrawer()
    }

    private fun refreshDrawer() {
        if (::drawer.isInitialized) drawer.render(sessions.toList(), activeSessionId)
    }
}

private class TerminalSurface(context: Context) : View(context) {
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        textSize = 17f * resources.displayMetrics.scaledDensity
    }
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = OneDark.foreground
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(OneDark.background)
        val baseline = dp(34).toFloat()
        textPaint.color = OneDark.green
        canvas.drawText("~", dp(18).toFloat(), baseline, textPaint)
        textPaint.color = OneDark.blue
        canvas.drawText(">", dp(42).toFloat(), baseline, textPaint)
        canvas.drawRect(
            dp(60).toFloat(), baseline - dp(16),
            dp(68).toFloat(), baseline + dp(2).toFloat(), cursorPaint
        )
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}

private class ExtraKeysView(context: Context) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        setBackgroundColor(OneDark.background)
        setPadding(dp(7), dp(5), dp(7), dp(8))
        addKeyRow(listOf("ESC", "TAB", "CTRL", "ALT", "HOME", "↑", "END"))
        addKeyRow(listOf("~", "/", "-", "←", "↓", "→", "PGUP", "PGDN"))
    }

    private fun addKeyRow(keys: List<String>) {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
        }
        keys.forEach { key ->
            val button = TextView(context).apply {
                text = key
                textSize = 11f
                setTextColor(OneDark.foreground)
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                background = GradientDrawable().apply {
                    setColor(OneDark.surface)
                    setStroke(dp(1), OneDark.border)
                    cornerRadius = dp(6).toFloat()
                }
                setPadding(dp(2), dp(11), dp(2), dp(11))
                contentDescription = key
            }
            val params = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(4)
                bottomMargin = dp(5)
            }
            row.addView(button, params)
        }
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}

private class SessionDrawerView(context: Context) : LinearLayout(context) {
    var onCreateSession: (() -> Unit)? = null
    var onSelectSession: ((Int) -> Unit)? = null
    var onCloseSession: ((Int) -> Unit)? = null

    init {
        orientation = VERTICAL
        setBackgroundColor(OneDark.surface)
    }

    fun render(sessions: List<TerminalSession>, activeId: Int) {
        removeAllViews()
        val addArea = FrameLayout(context)
        val addButton = TextView(context).apply {
            text = "+"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(OneDark.blue)
            isClickable = true
            isFocusable = true
            setOnClickListener { onCreateSession?.invoke() }
            contentDescription = "New terminal"
        }
        addArea.addView(addButton, FrameLayout.LayoutParams(dp(64), dp(64), Gravity.CENTER))
        addView(addArea, LayoutParams(LayoutParams.MATCH_PARENT, dp(72)))

        val scroll = ScrollView(context)
        val list = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(8), dp(5), dp(8), dp(8))
        }
        sessions.forEach { session ->
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(9), dp(4), dp(5), dp(4))
                background = GradientDrawable().apply {
                    setColor(if (session.id == activeId) OneDark.elevated else OneDark.surface)
                    cornerRadius = dp(7).toFloat()
                }
                isClickable = true
                isFocusable = true
                setOnClickListener { onSelectSession?.invoke(session.id) }
            }
            val indicator = View(context).apply {
                setBackgroundColor(if (session.id == activeId) OneDark.blue else OneDark.surface)
            }
            row.addView(indicator, LayoutParams(dp(3), dp(25)))
            val title = TextView(context).apply {
                text = session.title
                textSize = 14f
                setTextColor(OneDark.foreground)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), 0, 0, 0)
            }
            row.addView(title, LayoutParams(0, dp(42), 1f))
            val close = ImageButton(context).apply {
                setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                imageTintList = ColorStateList.valueOf(OneDark.red)
                background = null
                contentDescription = "Close " + session.title
                setOnClickListener { onCloseSession?.invoke(session.id) }
            }
            row.addView(close, LayoutParams(dp(42), dp(42)))
            val rowParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(50)).apply {
                bottomMargin = dp(4)
            }
            list.addView(row, rowParams)
        }
        scroll.addView(list)
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}

object NativeBridge {
    init { System.loadLibrary("terminal_native") }
    external fun nativeVersion(): String
}
