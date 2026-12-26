package pl.kx.browser.tv

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import org.mozilla.geckoview.GeckoView
import pl.kx.browser.Browser
import pl.kx.browser.Panel

/**
 * Obsługa stron pilotem. Strzałki ruszają kursorem, OK klika, przytrzymane OK otwiera menu,
 * a kursor dociśnięty do krawędzi przewija stronę.
 *
 * Na pełnym ekranie (film) kursor znika: OK pauzuje, lewo i prawo przewijają film,
 * a góra lub dół przywraca kursor na chwilę, żeby kliknąć przyciski odtwarzacza.
 *
 * Panele i ekran startowy używają zwykłego podświetlenia, więc klawisze tu nie trafiają.
 */
class RemoteControl(private val browser: Browser, density: Float) {
    private val model = CursorModel(density)
    private val held = mutableSetOf<Int>()
    private val handler = Handler(Looper.getMainLooper())
    private val openMenu = Runnable(::onLongPress)
    private val hideCursor = Runnable { isVisibleInFullscreen = false }

    private var isPressing = false
    private var pressStartedAt = 0L
    private var lastFrameAt = 0L
    private var isAnimating = false

    var view: GeckoView? = null
    var position by mutableStateOf(Offset.Zero)
        private set
    var isPressed by mutableStateOf(false)
        private set
    private var isVisibleInFullscreen by mutableStateOf(false)

    val isCursorVisible: Boolean
        get() = isActive && (!browser.current.isFullscreen || isVisibleInFullscreen)

    private val isActive: Boolean
        get() = browser.isTv && !browser.current.showsHome && browser.current.session != null

    fun resize(width: Int, height: Int) {
        model.resize(width, height)
        position = Offset(model.x, model.y)
    }

    fun onKey(event: KeyEvent): Boolean {
        if (onMediaKey(event)) return true
        if (browser.panel != null) return false
        // Także na ekranie startowym, gdzie nie ma kursora.
        if (browser.isTv && event.keyCode == KeyEvent.KEYCODE_MENU) {
            if (event.action == KeyEvent.ACTION_UP) browser.panel = Panel.Menu()
            return true
        }
        if (!isActive) return false
        return when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            -> onArrow(event)

            KeyEvent.KEYCODE_DPAD_CENTER -> onOk(event)
            // Enter na zwykłej klawiaturze ma działać w polach tekstowych, a na pilocie to to samo co OK.
            KeyEvent.KEYCODE_ENTER -> !isFullKeyboard(event) && onOk(event)

            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_CHANNEL_UP -> onPageKey(event, -1)
            KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> onPageKey(event, 1)

            else -> false
        }
    }

    /** Puszcza wszystko, np. gdy nad stroną otwiera się okno i puszczenie klawisza już tu nie dotrze. */
    fun release() {
        held.clear()
        model.release()
        endPress(MotionEvent.ACTION_CANCEL)
    }

    private fun onMediaKey(event: KeyEvent): Boolean {
        val tab = browser.current
        val action: () -> Unit = when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { -> browser.togglePlayback() }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { -> if (!tab.isPlaying) browser.togglePlayback() }
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> { -> if (tab.isPlaying) browser.togglePlayback() }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { -> browser.seekBy(SEEK_S) }
            KeyEvent.KEYCODE_MEDIA_REWIND -> { -> browser.seekBy(-SEEK_S) }
            else -> return false
        }
        if (tab.media == null) return false
        if (event.action == KeyEvent.ACTION_DOWN) action()
        return true
    }

    private fun onArrow(event: KeyEvent): Boolean {
        val dirX = directionX(event.keyCode)
        val dirY = directionY(event.keyCode)
        if (browser.current.isFullscreen && !isVisibleInFullscreen && dirX != 0) {
            // Gdy strona nie udostępnia przewijania, dostaje zwykłą strzałkę, którą odtwarzacze rozumieją.
            if (!browser.current.canSeek) return false
            if (event.action == KeyEvent.ACTION_DOWN) browser.seekBy(dirX * SEEK_S)
            return true
        }

        keepCursorVisible()
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (held.add(event.keyCode)) {
                apply(model.nudge(dirX, dirY))
                startFrames()
            }
            KeyEvent.ACTION_UP -> {
                held.remove(event.keyCode)
                if (held.isEmpty()) model.release()
            }
        }
        return true
    }

    private fun onOk(event: KeyEvent): Boolean {
        if (browser.current.isFullscreen && !isVisibleInFullscreen) {
            if (browser.current.media == null) return false
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) browser.togglePlayback()
            return true
        }

        keepCursorVisible()
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) beginPress()
            KeyEvent.ACTION_UP -> endPress(MotionEvent.ACTION_UP)
        }
        return true
    }

    private fun onPageKey(event: KeyEvent, direction: Int): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val height = view?.height ?: return true
            scroll(0f, direction * height * PAGE_FRACTION)
        }
        return true
    }

    private fun keepCursorVisible() {
        if (!browser.current.isFullscreen) return
        isVisibleInFullscreen = true
        handler.removeCallbacks(hideCursor)
        handler.postDelayed(hideCursor, FULLSCREEN_CURSOR_MS)
    }

    // Ruch

    private fun startFrames() {
        if (isAnimating) return
        isAnimating = true
        lastFrameAt = System.nanoTime()
        Choreographer.getInstance().postFrameCallback(::onFrame)
    }

    private fun onFrame(@Suppress("UNUSED_PARAMETER") frameTime: Long) {
        if (held.isEmpty()) {
            isAnimating = false
            return
        }
        val now = System.nanoTime()
        val seconds = (now - lastFrameAt) / 1e9f
        lastFrameAt = now
        model.speedFactor = browser.settings.cursorSpeedPercent / 100f
        apply(model.advance(seconds, held.sumOf(::directionX), held.sumOf(::directionY)))
        keepCursorVisible()
        Choreographer.getInstance().postFrameCallback(::onFrame)
    }

    private fun apply(scroll: CursorModel.Scroll) {
        val moved = position.x != model.x || position.y != model.y
        position = Offset(model.x, model.y)
        if (moved) hover()
        if (!scroll.isZero) scroll(scroll.dx, scroll.dy)
    }

    // Zdarzenia dla strony

    private fun hover() = send(MotionEvent.ACTION_HOVER_MOVE, InputDevice.SOURCE_MOUSE) { view, event ->
        view.onGenericMotionEvent(event)
    }

    /** Wysyła ruch kółka myszy, więc przewija się dokładnie to, co jest pod kursorem, także ramki i listy. */
    private fun scroll(dx: Float, dy: Float) {
        val factor = view?.session?.panZoomController?.scrollFactor ?: return
        send(
            MotionEvent.ACTION_SCROLL, InputDevice.SOURCE_MOUSE,
            configure = {
                setAxisValue(MotionEvent.AXIS_VSCROLL, -dy / factor)
                setAxisValue(MotionEvent.AXIS_HSCROLL, -dx / factor)
            },
        ) { view, event -> view.onGenericMotionEvent(event) }
    }

    private fun beginPress() {
        if (isPressing) return
        isPressing = true
        isPressed = true
        pressStartedAt = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN)
        handler.postDelayed(openMenu, LONG_PRESS_MS)
    }

    private fun endPress(action: Int) {
        handler.removeCallbacks(openMenu)
        if (!isPressing) return
        isPressing = false
        isPressed = false
        touch(action)
    }

    /** Jeżeli pod kursorem jest link, silnik zgłosił go chwilę wcześniej i menu jest już otwarte. */
    private fun onLongPress() {
        endPress(MotionEvent.ACTION_CANCEL)
        if (browser.panel == null) browser.panel = Panel.Menu()
    }

    private fun touch(action: Int) = send(action, InputDevice.SOURCE_TOUCHSCREEN) { view, event ->
        view.dispatchTouchEvent(event)
    }

    private fun send(
        action: Int,
        source: Int,
        configure: MotionEvent.PointerCoords.() -> Unit = {},
        deliver: (GeckoView, MotionEvent) -> Unit,
    ) {
        val target = view ?: return
        val now = SystemClock.uptimeMillis()
        val isTouch = source == InputDevice.SOURCE_TOUCHSCREEN
        val properties = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = if (isTouch) MotionEvent.TOOL_TYPE_FINGER else MotionEvent.TOOL_TYPE_MOUSE
        }
        val coords = MotionEvent.PointerCoords().apply {
            x = model.x
            y = model.y
            pressure = if (isTouch) 1f else 0f
            size = 1f
            configure()
        }
        val event = MotionEvent.obtain(
            if (isTouch) pressStartedAt else now, now, action, 1, arrayOf(properties), arrayOf(coords),
            0, 0, 1f, 1f, 0, 0, source, 0,
        )
        // Bez recycle(): silnik może odłożyć zdarzenie na później, jeśli strona dopiero się uruchamia.
        deliver(target, event)
    }

    private fun isFullKeyboard(event: KeyEvent) =
        event.device?.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC

    private fun directionX(keyCode: Int) = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_LEFT -> -1
        KeyEvent.KEYCODE_DPAD_RIGHT -> 1
        else -> 0
    }

    private fun directionY(keyCode: Int) = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> -1
        KeyEvent.KEYCODE_DPAD_DOWN -> 1
        else -> 0
    }

    private companion object {
        const val LONG_PRESS_MS = 750L
        const val FULLSCREEN_CURSOR_MS = 3_000L
        const val SEEK_S = 10.0
        const val PAGE_FRACTION = 0.8f
    }
}
