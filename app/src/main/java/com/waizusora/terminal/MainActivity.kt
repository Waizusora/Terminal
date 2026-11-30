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
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.view.inputmethod.EditorInfo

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

private class TerminalSession(
    val id: Int,
    val pty: TerminalPty,
    val emulator: TerminalEmulator
) {
    val title: String get() = "Terminal $id"
    val hostOutput = StringBuilder()
    @Volatile var closed = false
}

class MainActivity : Activity() {
    private val sessions = mutableListOf<TerminalSession>()
    private var nextSessionId = 1
    private var activeSessionId = 0
    private lateinit var terminalStorage: TerminalStorage
    private lateinit var commandRouter: TerminalCommandRouter
    private lateinit var drawer: SessionDrawerView
    private lateinit var outputView: TextView
    private lateinit var outputScroll: ScrollView
    private lateinit var commandInput: EditText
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
                when (target) {
                    "storage" -> terminalStorage.beginStorageSelection()
                    "microsd" -> terminalStorage.beginMicroSdSelection()
                }
            },
            taCommands = TaCommandService(
                UserspaceRuntimeManager(terminalStorage.root),
                runtimeArchitecture,
                terminalStorage.home
            )
        )
        createSession()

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
        outputView = TextView(this).apply {
            setTextColor(OneDark.foreground)
            textSize = 14f
            typeface = Typeface.MONOSPACE
            setPadding(dp(12), dp(10), dp(12), dp(10))
            text = ""
            setTextIsSelectable(true)
        }
        outputScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(outputView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
            ))
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> resizeActiveSession() }
        }
        content.addView(outputScroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        commandInput = EditText(this).apply {
            setSingleLine(true)
            setTextColor(OneDark.foreground)
            setHintTextColor(OneDark.border)
            hint = "Enter command"
            textSize = 14f
            typeface = Typeface.MONOSPACE
            setPadding(dp(12), dp(8), dp(12), dp(8))
            imeOptions = EditorInfo.IME_ACTION_SEND
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setBackgroundColor(OneDark.surface)
            setOnEditorActionListener { _, actionId, event ->
                val enter = actionId == EditorInfo.IME_ACTION_SEND ||
                    actionId == EditorInfo.IME_ACTION_DONE ||
                    (event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER &&
                        event.action == android.view.KeyEvent.ACTION_UP)
                if (enter) {
                    submitCommand(text.toString())
                    text?.clear()
                    true
                } else false
            }
        }
        content.addView(commandInput, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        content.addView(ExtraKeysView(this) { key -> sendTerminalKey(key) },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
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
        when (requestCode) {
            TerminalStorage.REQUEST_STORAGE -> terminalStorage.persistStorageGrant(resultCode, data)
            TerminalStorage.REQUEST_MICRO_SD -> terminalStorage.persistMicroSdGrant(resultCode, data)
        }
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
        val pty = TerminalPty(terminalStorage.root.absolutePath, terminalStorage.home.absolutePath)
        val session = TerminalSession(nextSessionId++, pty, TerminalEmulator())
        sessions += session
        activeSessionId = session.id
        startReader(session)
        refreshDrawer()
        if (::outputView.isInitialized) renderActiveSession()
        if (::drawer.isInitialized) closeDrawer()
    }

    private fun startReader(session: TerminalSession) {
        Thread({
            val buffer = ByteArray(4096)
            try {
                while (!session.closed) {
                    val count = session.pty.read(buffer)
                    if (count <= 0) break
                    session.emulator.feed(buffer, count)
                    runOnUiThread {
                        if (!session.closed && activeSessionId == session.id) renderActiveSession()
                    }
                }
            } catch (_: Exception) {
                // Closing a PTY interrupts its blocking reader.
            }
        }, "terminal-reader-${session.id}").apply {
            isDaemon = true
            start()
        }
    }

    private fun submitCommand(command: String) {
        val session = sessions.firstOrNull { it.id == activeSessionId } ?: return
        if (command.isBlank()) {
            session.pty.write("\n")
            return
        }
        val hostResult = runCatching { commandRouter.execute(command) }.getOrElse {
            "terminal: " + (it.message ?: "command failed")
        }
        if (hostResult == null) {
            session.pty.write(command + "\n")
        } else {
            session.hostOutput.append(command).append('\n').append(hostResult).append('\n')
            session.pty.write("\n")
            renderActiveSession()
        }
    }

    private fun sendTerminalKey(key: String) {
        val session = sessions.firstOrNull { it.id == activeSessionId } ?: return
        val sequence = when (key) {
            "ESC" -> "\u001b"
            "TAB" -> "\t"
            "↑" -> "\u001b[A"
            "↓" -> "\u001b[B"
            "→" -> "\u001b[C"
            "←" -> "\u001b[D"
            "HOME" -> "\u001b[H"
            "END" -> "\u001b[F"
            "PGUP" -> "\u001b[5~"
            "PGDN" -> "\u001b[6~"
            "CTRL", "ALT" -> return
            else -> key
        }
        session.pty.write(sequence)
    }

    private fun renderActiveSession() {
        val session = sessions.firstOrNull { it.id == activeSessionId }
        outputView.text = session?.let { it.emulator.snapshot() + it.hostOutput.toString() }.orEmpty()
        outputScroll.post { outputScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun resizeActiveSession() {
        if (!::outputScroll.isInitialized || !::outputView.isInitialized) return
        val width = outputScroll.width - outputScroll.paddingLeft - outputScroll.paddingRight
        val height = outputScroll.height - outputScroll.paddingTop - outputScroll.paddingBottom
        if (width <= 0 || height <= 0) return
        val metrics = outputView.paint.fontMetrics
        val characterWidth = outputView.paint.measureText("M").coerceAtLeast(1f)
        val lineHeight = (metrics.descent - metrics.ascent).coerceAtLeast(1f)
        val columns = (width / characterWidth).toInt().coerceAtLeast(1)
        val rows = (height / lineHeight).toInt().coerceAtLeast(1)
        sessions.firstOrNull { it.id == activeSessionId }?.let { session ->
            runCatching {
                session.pty.resize(rows, columns)
                session.emulator.resize(rows, columns)
            }
        }
    }

    private fun selectSession(id: Int) {
        if (sessions.any { it.id == id }) activeSessionId = id
        refreshDrawer()
        renderActiveSession()
        closeDrawer()
    }

    private fun closeSession(id: Int) {
        val closing = sessions.firstOrNull { it.id == id } ?: return
        closing.closed = true
        closing.pty.close()
        closing.emulator.close()
        sessions.remove(closing)
        if (sessions.isEmpty()) {
            createSession()
            return
        } else if (activeSessionId == id) {
            activeSessionId = sessions.first().id
        }
        refreshDrawer()
        renderActiveSession()
    }

    override fun onDestroy() {
        sessions.forEach {
            it.closed = true
            it.pty.close()
            it.emulator.close()
        }
        sessions.clear()
        super.onDestroy()
    }

    private fun refreshDrawer() {
        if (::drawer.isInitialized) drawer.render(sessions.toList(), activeSessionId)
    }
}

private class ExtraKeysView(
    context: Context,
    private val onKey: (String) -> Unit
) : LinearLayout(context) {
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
                setOnClickListener { onKey(key) }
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
    external fun nativeStart(root: String, home: String, rows: Int, columns: Int): Int
    external fun nativeRead(fd: Int, destination: ByteArray): Int
    external fun nativeWrite(fd: Int, source: ByteArray): Int
    external fun nativeResize(fd: Int, rows: Int, columns: Int)
    external fun nativeClose(fd: Int)
    external fun nativeScreenCreate(rows: Int, columns: Int): Long
    external fun nativeScreenFeed(handle: Long, data: ByteArray): Int
    external fun nativeScreenSnapshot(handle: Long): String
    external fun nativeScreenResize(handle: Long, rows: Int, columns: Int)
    external fun nativeScreenDestroy(handle: Long)
}
