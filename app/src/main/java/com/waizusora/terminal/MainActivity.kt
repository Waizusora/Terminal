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
import android.view.KeyEvent
import android.view.KeyCharacterMap
import android.view.MotionEvent
import android.view.View
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.BaseInputConnection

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
    val inputEncoder = TerminalInputEncoder()
    @Volatile var closed = false
}

class MainActivity : Activity() {
    private val sessions = mutableListOf<TerminalSession>()
    private var nextSessionId = 1
    private var activeSessionId = 0
    private lateinit var terminalStorage: TerminalStorage
    private lateinit var commandRouter: TerminalCommandRouter
    private lateinit var drawer: SessionDrawerView
    private lateinit var outputView: TerminalScreenView
    private lateinit var scrollbackPanel: TerminalScrollbackPanel
    private lateinit var commandInput: EditText
    private lateinit var scrim: View
    private var drawerOpen = false
    private var lastInputText = ""
    private var forwardedInput = false
    private var suppressInputWatcher = false

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Let Android's focused text field and the session drawer handle their
        // own navigation keys instead of stealing them for the terminal PTY.
        if (drawerOpen || (::commandInput.isInitialized && currentFocus === commandInput)) {
            return super.dispatchKeyEvent(event)
        }
        val session = sessions.firstOrNull { it.id == activeSessionId }
            ?: return super.dispatchKeyEvent(event)
        val terminalKey = when (event.keyCode) {
            KeyEvent.KEYCODE_ESCAPE -> "ESC"
            KeyEvent.KEYCODE_TAB -> "TAB"
            KeyEvent.KEYCODE_DPAD_UP -> "UP"
            KeyEvent.KEYCODE_DPAD_DOWN -> "DOWN"
            KeyEvent.KEYCODE_DPAD_LEFT -> "LEFT"
            KeyEvent.KEYCODE_DPAD_RIGHT -> "RIGHT"
            KeyEvent.KEYCODE_MOVE_HOME -> "HOME"
            KeyEvent.KEYCODE_MOVE_END -> "END"
            KeyEvent.KEYCODE_PAGE_UP -> "PGUP"
            KeyEvent.KEYCODE_PAGE_DOWN -> "PGDN"
            else -> null
        }
        if (terminalKey != null) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                session.inputEncoder.encodePhysicalKey(
                    terminalKey, event.isCtrlPressed, event.isAltPressed
                )?.let(session.pty::write)
            }
            return true
        }

        if (event.action == KeyEvent.ACTION_DOWN &&
            (event.isCtrlPressed || event.isAltPressed)) {
            val unicode = event.unicodeChar
            // Dead-key events are left to Android's input method composition.
            if (unicode > 0 && (unicode and KeyCharacterMap.COMBINING_ACCENT) == 0) {
                val text = String(Character.toChars(unicode))
                session.inputEncoder.encodePhysicalText(
                    text, event.isCtrlPressed, event.isAltPressed
                ).let(session.pty::write)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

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
        val terminalPane = FrameLayout(this)
        outputView = TerminalScreenView(this).apply {
            setPadding(dp(10), dp(8), dp(10), dp(8))
            onGridChanged = { rows, columns -> resizeActiveSession(rows, columns) }
            var swipeStartY = 0f
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> swipeStartY = event.y
                    MotionEvent.ACTION_UP -> {
                        if (event.y - swipeStartY > dp(64)) showScrollback()
                    }
                }
                true
            }
        }
        terminalPane.addView(outputView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        scrollbackPanel = TerminalScrollbackPanel(this).apply {
            visibility = View.GONE
            onClose = { visibility = View.GONE }
        }
        terminalPane.addView(scrollbackPanel, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        content.addView(terminalPane, LinearLayout.LayoutParams(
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
                    suppressInputWatcher = true
                    text?.clear()
                    suppressInputWatcher = false
                    lastInputText = ""
                    forwardedInput = false
                    true
                } else false
            }
        }
        commandInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(s: Editable?) {
                val current = s?.toString().orEmpty()
                if (suppressInputWatcher) {
                    lastInputText = current
                    return
                }
                // Do not forward provisional text while an Android IME is composing.
                if (s != null && BaseInputConnection.getComposingSpanStart(s) >= 0 &&
                    BaseInputConnection.getComposingSpanEnd(s) >= 0) return
                forwardCommittedInput(current)
            }
        })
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
        resetInputBuffer()
        startReader(session)
        refreshDrawer()
        if (::outputView.isInitialized) {
            resizeActiveSession()
            renderActiveSession()
        }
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

    private fun forwardCommittedInput(current: String) {
        val previous = lastInputText
        if (!forwardedInput) {
            if (!isHostCommandCandidate(current)) {
                sendInputText(current)
                forwardedInput = true
            }
            lastInputText = current
            return
        }
        if (current == previous) return

        var prefix = 0
        val limit = minOf(previous.length, current.length)
        while (prefix < limit && previous[prefix] == current[prefix]) prefix++
        if (prefix > 0 && prefix < previous.length &&
            Character.isLowSurrogate(previous[prefix]) &&
            Character.isHighSurrogate(previous[prefix - 1])) prefix--

        var suffix = 0
        while (suffix < previous.length - prefix &&
            suffix < current.length - prefix &&
            previous[previous.length - 1 - suffix] == current[current.length - 1 - suffix]) suffix++

        if (suffix > 0) {
            sendRawInput("\u0015")
            sendInputText(current)
        } else {
            val removed = previous.substring(prefix)
            repeat(removed.codePointCount(0, removed.length)) { sendRawInput("\u007f") }
            if (prefix < current.length) sendInputText(current.substring(prefix))
        }
        lastInputText = current
    }

    private fun resetInputBuffer() {
        if (!::commandInput.isInitialized) return
        suppressInputWatcher = true
        commandInput.text?.clear()
        suppressInputWatcher = false
        lastInputText = ""
        forwardedInput = false
    }

    private fun isHostCommandCandidate(value: String): Boolean {
        val commands = listOf("ta", "terminal-permit", "open-source")
        return commands.any { value.isEmpty() || it.startsWith(value) ||
            value == it || value.startsWith("$it ") }
    }

    private fun isHostCommand(value: String): Boolean =
        listOf("ta", "terminal-permit", "open-source").any {
            value == it || value.startsWith("$it ")
        }

    private fun sendRawInput(value: String) {
        val session = sessions.firstOrNull { it.id == activeSessionId } ?: return
        if (value.isNotEmpty()) session.pty.write(value)
    }

    private fun sendInputText(value: String) {
        if (value.isEmpty()) return
        val session = sessions.firstOrNull { it.id == activeSessionId } ?: return
        session.inputEncoder.encodeText(value).let(session.pty::write)
    }

    private fun submitCommand(command: String) {
        val session = sessions.firstOrNull { it.id == activeSessionId } ?: return
        if (isHostCommand(command)) {
            val hostResult = runCatching { commandRouter.execute(command) }.getOrElse {
                "terminal: " + (it.message ?: "command failed")
            }
            if (hostResult != null) {
                session.emulator.feed((command + "\r\n" + hostResult + "\r\n").toByteArray(Charsets.UTF_8))
                renderActiveSession()
                return
            }
        }
        if (!forwardedInput && command.isNotEmpty()) sendInputText(command)
        sendRawInput("\r")
    }

    private fun sendTerminalKey(key: String) {
        if (key in setOf("~", "/", "-")) {
            commandInput.append(key)
            commandInput.requestFocus()
            return
        }
        val session = sessions.firstOrNull { it.id == activeSessionId } ?: return
        val sequence = session.inputEncoder.encodeKey(key) ?: return
        session.pty.write(sequence)
    }

    private fun renderActiveSession() {
        val session = sessions.firstOrNull { it.id == activeSessionId }
        outputView.setCells(
            session?.emulator?.cells() ?: IntArray(0),
            session?.emulator?.glyphs() ?: emptyArray()
        )
        if (::scrollbackPanel.isInitialized && scrollbackPanel.visibility == View.VISIBLE) {
            scrollbackPanel.setTranscript(session?.emulator?.scrollback().orEmpty(), keepAtBottom = true)
        }
    }

    private fun showScrollback() {
        val session = sessions.firstOrNull { it.id == activeSessionId } ?: return
        scrollbackPanel.setTranscript(session.emulator.scrollback(), keepAtBottom = true)
        scrollbackPanel.visibility = View.VISIBLE
        scrollbackPanel.bringToFront()
    }

    private fun resizeActiveSession() {
        if (!::outputView.isInitialized) return
        val grid = outputView.currentGrid()
        resizeActiveSession(grid.first, grid.second)
    }

    private fun resizeActiveSession(rows: Int, columns: Int) {
        sessions.firstOrNull { it.id == activeSessionId }?.let { session ->
            runCatching {
                session.pty.resize(rows, columns)
                session.emulator.resize(rows, columns)
            }
        }
    }

    private fun selectSession(id: Int) {
        if (sessions.any { it.id == id }) activeSessionId = id
        resetInputBuffer()
        refreshDrawer()
        resizeActiveSession()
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
            resetInputBuffer()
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
    external fun nativeScreenCells(handle: Long): IntArray
    external fun nativeScreenGlyphs(handle: Long): Array<String>
    external fun nativeScreenScrollback(handle: Long, maxLines: Int): String
    external fun nativeScreenResize(handle: Long, rows: Int, columns: Int)
    external fun nativeScreenDestroy(handle: Long)
}
