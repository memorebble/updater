package io.github.memorebble.updater

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.File
import java.io.IOException

enum class Problem { Offline, GitHubBusy, GitHubAnswer, BadFile, NoPebbleApp, BadAppFile, NoInstaller }

/** Why nothing can be installed right now. */
enum class Obstacle { NoApp, NoWatch, OtherWatch, SeveralWatches }

data class UiState(
    val link: Link = Link.Looking,
    /** The firmware on the watch, as far as known. */
    val installedTag: String? = null,
    val watchName: String? = null,
    val includeTests: Boolean = false,
    val checking: Boolean = false,
    val checked: Boolean = false,
    /** 0 to 1 while downloading. */
    val progress: Float? = null,
    val update: Release? = null,
    /** The official firmware, once the user asked to go back to it. */
    val official: Release? = null,
    /** The version handed to the Pebble app, until it is on the watch or the user says how it went. */
    val handedOverTag: String? = null,
    val problem: Problem? = null,
    /** The version of this app. */
    val appVersion: String = "",
    val appUpdate: Release? = null,
    /** 0 to 1 while downloading [appUpdate]. */
    val appProgress: Float? = null,
    /** What went wrong with [appUpdate]. */
    val appProblem: Problem? = null,
) {
    val busy get() = checking || progress != null || appProgress != null
    val canGoBack get() = installedTag?.let(::isMemorebble) == true
    val obstacle
        get() = when (link) {
            Link.Looking, Link.NotShared -> null
            Link.NoApp -> Obstacle.NoApp
            is Link.Watches -> when {
                link.connected.isEmpty() -> Obstacle.NoWatch
                link.connected.size > 1 -> Obstacle.SeveralWatches
                link.watch == null -> Obstacle.OtherWatch
                else -> null
            }
        }
}

class UpdaterViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = Settings(app)
    private val github get() = CheckWorker.github
    private var releases = emptyList<Release>()

    private val _state = MutableStateFlow(
        UiState(
            installedTag = settings.installedTag,
            watchName = settings.watchName,
            includeTests = settings.includeTests,
            handedOverTag = settings.handedOverTag?.takeIf(::isOfficial),
            appVersion = AppUpdate.installedVersion(app),
        )
    )
    val state: StateFlow<UiState> = _state

    init {
        check()
    }

    /** Keeps an eye on the connected watch until it is cancelled. */
    suspend fun followWatch() = PebbleLink.changes(getApplication())
        .collectLatest { setLink(PebbleLink.read(getApplication())) }

    private fun setLink(link: Link) {
        link.watch?.let {
            settings.remember(it)
            if (it.version == settings.handedOverTag) settings.handedOverTag = null
        }
        _state.update { it.copy(link = link) }
        refresh()
    }

    fun check() {
        if (_state.value.busy) return
        _state.update { it.copy(checking = true, problem = null, appProblem = null) }
        viewModelScope.launch {
            val problem = attempt {
                releases = withContext(Dispatchers.IO) { github.releases() }
                val app = withContext(Dispatchers.IO) { github.appReleases() }
                _state.update { it.copy(appUpdate = pickAppUpdate(app, it.appVersion)) }
            }
            _state.update {
                it.copy(checking = false, checked = it.checked || problem == null, problem = problem)
            }
            refresh()
        }
    }

    fun setIncludeTests(include: Boolean) {
        settings.includeTests = include
        refresh()
    }

    /** Looks for the official firmware. Nothing is downloaded before the user confirms. */
    fun findOfficial() {
        if (_state.value.busy) return
        _state.update { it.copy(checking = true, problem = null) }
        viewModelScope.launch {
            var found: Release? = null
            val problem = attempt {
                found = pickHighest(withContext(Dispatchers.IO) { github.officialReleases() })
            }
            _state.update {
                it.copy(
                    checking = false,
                    official = found,
                    problem = problem ?: Problem.GitHubAnswer.takeIf { found == null },
                )
            }
        }
    }

    fun forgetOfficial() = _state.update { it.copy(official = null) }

    fun install() = _state.value.update?.let(::handOver)

    fun installOfficial() {
        _state.value.official?.let(::handOver)
        forgetOfficial()
    }

    /** Downloads if needed, checks the file every time, and opens it in the Pebble app. */
    private fun handOver(release: Release) {
        if (_state.value.busy || _state.value.obstacle != null) return
        _state.update { it.copy(progress = 0f, problem = null) }
        viewModelScope.launch {
            val file = PebbleApp.firmwareFile(getApplication(), release)
            var opened = false
            val problem = attempt {
                withContext(Dispatchers.IO) {
                    fetch(release, file, { verifyFirmware(it, release) }) { done ->
                        _state.update { it.copy(progress = done) }
                    }
                }
                // Another watch may have connected during the download.
                setLink(PebbleLink.read(getApplication()))
                if (_state.value.obstacle == null) opened = PebbleApp.open(getApplication(), file)
            }
            if (opened) settings.handedOverTag = release.tag
            _state.update {
                it.copy(
                    progress = null,
                    problem = problem
                        ?: Problem.NoPebbleApp.takeIf { _ -> !opened && it.obstacle == null },
                )
            }
            refresh()
        }
    }

    /** Updates this app: downloads and checks the file, and opens it in Android's installer. */
    fun updateApp() {
        val release = _state.value.appUpdate ?: return
        if (_state.value.busy) return
        _state.update { it.copy(appProgress = 0f, appProblem = null) }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val file = AppUpdate.file(app, release)
            var opened = false
            val problem = attempt {
                withContext(Dispatchers.IO) {
                    fetch(release, file, { AppUpdate.verify(app, it, release) }) { done ->
                        _state.update { it.copy(appProgress = done) }
                    }
                }
                opened = AppUpdate.open(app, file)
            }
            _state.update {
                it.copy(
                    appProgress = null,
                    appProblem = when (problem) {
                        null -> Problem.NoInstaller.takeIf { !opened }
                        Problem.BadFile -> Problem.BadAppFile
                        else -> problem
                    },
                )
            }
        }
    }

    private fun fetch(release: Release, file: File, check: (File) -> Unit, onProgress: (Float) -> Unit) {
        file.parentFile?.listFiles()?.filter { it != file }?.forEach { it.delete() }
        if (file.exists()) {
            try {
                return check(file)
            } catch (_: BadFileException) {
                file.delete()
            }
        }
        github.download(release, file, check, onProgress)
    }

    /** The user's answer, for when the Pebble app doesn't tell. */
    fun setInstalled() {
        settings.installedTag = _state.value.handedOverTag ?: _state.value.update?.tag ?: return
        settings.handedOverTag = null
        refresh()
    }

    fun setNotInstalled() {
        settings.handedOverTag = null
        refresh()
    }

    private fun refresh() {
        val installed = settings.installedTag
        val update = pickUpdate(releases, settings.includeTests, installed)
        // Someone who goes back to PebbleOS later doesn't need to hear about the version they left.
        if (update == null && releases.any { it.tag == installed }) settings.notifiedTag = installed
        _state.update {
            it.copy(
                installedTag = installed,
                watchName = settings.watchName,
                includeTests = settings.includeTests,
                update = update,
                handedOverTag = settings.handedOverTag
                    ?.takeIf { tag -> isOfficial(tag) || tag == update?.tag },
            )
        }
    }

    private suspend fun attempt(block: suspend () -> Unit): Problem? = try {
        block()
        null
    } catch (_: BadFileException) {
        Problem.BadFile
    } catch (e: HttpException) {
        if (e.status == 403 || e.status == 429) Problem.GitHubBusy else Problem.GitHubAnswer
    } catch (_: JSONException) {
        Problem.GitHubAnswer
    } catch (_: IOException) {
        Problem.Offline
    }
}
