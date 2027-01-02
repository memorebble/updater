package io.github.memorebble.updater

import android.app.Application
import android.graphics.Bitmap
import android.os.Build
import android.system.Os
import androidx.core.graphics.createBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.abs

data class PreviewState(
    val phase: Phase = Phase.Starting,
    val memorebble: Boolean = true,
    /** Whether the watch is in dark mode, like the app. */
    val dark: Boolean = false,
    /** Whether the watch shows itself, until the user takes over. */
    val demo: Boolean = true,
    val atHome: Boolean = true,
    val frame: Bitmap? = null,
) {
    enum class Phase { Starting, Running, Unavailable }
}

/** The watch on the home screen: a demo that the user can take over at any point. */
class LivePreview(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(PreviewState(demo = previewsMove()))
    val state: StateFlow<PreviewState> = _state

    private var watch: Watch? = null
    private var visible = false
    private var starting: Job? = null
    private var drawing: Job? = null
    private var demo: Job? = null
    private var waiting: Job? = null

    /** Where the finger went down, unless its touch isn't for the watch. */
    private var from: Pair<Float, Float>? = null
    private var at = 0f to 0f
    private var asButton = false

    /** Presses the buttons that fingers are on, again and again. */
    private val held = mutableMapOf<WatchButton, Job>()

    fun show() {
        visible = true
        val running = watch
        when {
            running == null -> start()
            running.alive -> {
                running.resume()
                run(running)
            }
            // Android ends programs it finds too busy in the background.
            else -> {
                stop()
                start()
            }
        }
    }

    fun hide() {
        visible = false
        demo?.cancel()
        waiting?.cancel()
        drawing?.cancel()
        if (from != null && !asButton) watch?.touch(at.first, at.second, false)
        from = null
        held.values.forEach { it.cancel() }
        held.clear()
        watch?.pause()
    }

    private fun start() {
        if (starting?.isActive == true || _state.value.phase == PreviewState.Phase.Unavailable) return
        _state.update { it.copy(phase = PreviewState.Phase.Starting, frame = null) }
        starting = viewModelScope.launch {
            val started = withContext(Dispatchers.IO) { launchWatch() }
            if (!isActive) {
                started?.close()
                return@launch
            }
            watch = started
            if (started == null) {
                _state.update { it.copy(phase = PreviewState.Phase.Unavailable) }
            } else {
                started.setDark(_state.value.dark)
                started.setMemorebble(_state.value.memorebble)
                if (visible) run(started) else started.pause()
            }
        }
    }

    private suspend fun launchWatch(): Watch? {
        val app = getApplication<Application>()
        val program = findProgram(app) ?: return null
        val started = try {
            Watch(program, File(app.cacheDir, "watch"), { openFile(app, it) }, makePipe)
        } catch (_: IOException) {
            return null
        }
        if (started.waitUntilStarted(START_TIMEOUT_MS)) return started
        withContext(NonCancellable) { started.close() }
        return null
    }

    private fun run(watch: Watch) {
        drawing?.cancel()
        drawing = viewModelScope.launch(Dispatchers.Default) { draw(watch) }
        if (_state.value.demo) play(watch) else resumeDemoLater()
    }

    private suspend fun draw(watch: Watch) {
        val colors = IntArray(Watch.PIXELS)
        // One is on the phone's screen, one may be about to be.
        val bitmaps = List(3) { createBitmap(Watch.WIDTH, Watch.HEIGHT) }
        var next = 0
        while (true) {
            if (watch.readScreen(colors)) {
                val bitmap = bitmaps[next++ % bitmaps.size]
                bitmap.setPixels(colors, 0, Watch.WIDTH, 0, 0, Watch.WIDTH, Watch.HEIGHT)
                _state.update { it.copy(phase = PreviewState.Phase.Running, frame = bitmap) }
            }
            _state.update { it.copy(atHome = watch.atHome != false) }
            if (!watch.alive) break
            delay(16)
        }
        withContext(Dispatchers.Main) {
            if (this@LivePreview.watch !== watch) return@withContext
            stop()
            _state.update { it.copy(phase = PreviewState.Phase.Unavailable, frame = null) }
        }
    }

    private suspend fun goHome(watch: Watch) {
        repeat(8) {
            if (watch.atHome != false) return
            watch.press(WatchButton.Back)
            delay(700)
        }
    }

    private fun play(watch: Watch) {
        waiting?.cancel()
        demo?.cancel()
        _state.update { it.copy(demo = true) }
        demo = viewModelScope.launch {
            while (true) {
                goHome(watch)
                watch.setMemorebble(_state.value.memorebble)
                watch.setEvents(EVENTS)
                for ((pause, button) in DEMO) {
                    delay(pause)
                    watch.press(button)
                }
                delay(1_500)
            }
        }
    }

    /** Stops the demo where it is. */
    fun takeOver() {
        demo?.cancel()
        _state.update { it.copy(demo = false) }
        resumeDemoLater()
    }

    fun playDemo() {
        watch?.let(::play)
    }

    private fun resumeDemoLater() {
        waiting?.cancel()
        if (!previewsMove()) return
        waiting = viewModelScope.launch {
            delay(IDLE_MS)
            playDemo()
        }
    }

    fun setMemorebble(on: Boolean) {
        if (on == _state.value.memorebble) return
        _state.update { it.copy(memorebble = on) }
        val watch = watch ?: return
        if (_state.value.demo) {
            play(watch)
        } else {
            // The menu shows the difference best, and takes it over when it opens.
            demo?.cancel()
            demo = viewModelScope.launch {
                goHome(watch)
                watch.setMemorebble(on)
                watch.press(WatchButton.Select)
            }
            resumeDemoLater()
        }
    }

    fun setDark(on: Boolean) {
        if (on == _state.value.dark) return
        _state.update { it.copy(dark = on) }
        watch?.setDark(on)
    }

    fun press(button: WatchButton) {
        takeOver()
        watch?.press(button)
    }

    /** A finger went on a button. This also stops the demo. */
    fun buttonDown(button: WatchButton) {
        if (_state.value.phase != PreviewState.Phase.Running) return
        takeOver()
        waiting?.cancel()
        val watch = watch ?: return
        watch.press(button)
        held.put(button, viewModelScope.launch(Dispatchers.Default) {
            while (true) {
                delay(HOLD_MS)
                watch.press(button)
            }
        })?.cancel()
    }

    fun buttonUp(button: WatchButton) {
        held.remove(button)?.cancel() ?: return
        if (held.isEmpty()) resumeDemoLater()
    }

    /** A finger went down, in pixels of the watch. The one that stops the demo does nothing else. */
    fun fingerDown(x: Float, y: Float) {
        if (_state.value.phase != PreviewState.Phase.Running) return
        if (_state.value.demo) return takeOver()
        demo?.cancel()
        waiting?.cancel()
        from = x to y
        at = x to y
        // Watchfaces only know buttons.
        asButton = watch?.atHome != false
        if (!asButton) watch?.touch(x, y, true)
    }

    fun fingerMoved(x: Float, y: Float) {
        at = x to y
        if (from != null && !asButton) watch?.touch(x, y)
    }

    fun fingerUp(x: Float, y: Float) {
        val (fromX, fromY) = from ?: return
        from = null
        resumeDemoLater()
        if (asButton) buttonFor(x - fromX, y - fromY)?.let { watch?.press(it) }
        else watch?.touch(x, y, false)
    }

    private fun stop() {
        listOf(demo, waiting, drawing).forEach { it?.cancel() }
        watch?.close()
        watch = null
    }

    override fun onCleared() {
        starting?.cancel()
        stop()
    }

    companion object {
        private const val START_TIMEOUT_MS = 20_000L
        private const val IDLE_MS = 20_000L
        private const val HOLD_MS = 100L

        /** Replaced in tests. */
        internal var findProgram: (Application) -> File? = { app ->
            File(app.applicationInfo.nativeLibraryDir, "libwatch.so")
                .takeIf { Build.VERSION.SDK_INT >= 28 && it.exists() }
        }
        internal var openFile: (Application, String) -> InputStream =
            { app, name -> app.assets.open("watch/$name") }
        internal var makePipe: (File) -> Unit = { file ->
            try {
                Os.mkfifo(file.path, 384) // only for this app
            } catch (e: android.system.ErrnoException) {
                throw IOException(e)
            }
        }

        /** What the demo presses, and how long it waits before each. */
        internal val DEMO = listOf(
            1_500L to WatchButton.Select,
            1_800L to WatchButton.Down,
            1_000L to WatchButton.Down,
            1_000L to WatchButton.Down,
            1_300L to WatchButton.Select,
            2_000L to WatchButton.Back,
            1_500L to WatchButton.Back,
            2_000L to WatchButton.Down,
            2_000L to WatchButton.Down,
            1_600L to WatchButton.Down,
            2_000L to WatchButton.Back,
        )

        internal val EVENTS = listOf(
            Watch.Event(23, 30, "Coffee with Sam", "Corner Cafe"),
            Watch.Event(95, 60, "Lunch", "Market Hall"),
            Watch.Event(240, 45, "Run in the park", null),
            Watch.Event(420, 120, "Movie night", "Room 4"),
        )
    }
}

/** What moving a finger this far means on a watchface. */
internal fun buttonFor(x: Float, y: Float): WatchButton? = when {
    abs(x) < 15 && abs(y) < 15 -> WatchButton.Select
    abs(y) > abs(x) -> if (y < 0) WatchButton.Down else WatchButton.Up
    x < 0 -> WatchButton.Select
    else -> WatchButton.Back
}
