package io.github.memorebble.updater

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val corner = RoundedCornerShape(12.dp)

@Composable
fun UpdaterScreen(
    state: UiState,
    preview: LivePreview,
    onCheck: () -> Unit,
    onInstall: () -> Unit,
    onInstalled: () -> Unit,
    onNotInstalled: () -> Unit,
    onIncludeTests: (Boolean) -> Unit,
    onFindOfficial: () -> Unit,
    onInstallOfficial: () -> Unit,
    onForgetOfficial: () -> Unit,
    onUpdateApp: () -> Unit,
    onPebbleApp: () -> Unit,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    var inSettings by rememberSaveable { mutableStateOf(false) }
    UpdaterTheme {
        Surface(Modifier.fillMaxSize()) {
            when {
                state.handedOverTag != null -> if (state.link == Link.NotShared) {
                    ResultScreen(state.handedOverTag, onInstalled, onNotInstalled)
                } else {
                    WaitScreen(state, state.handedOverTag, onPebbleApp, onNotInstalled)
                }
                state.official != null -> {
                    BackHandler(onBack = onForgetOfficial)
                    ConfirmScreen(state, onInstallOfficial, onForgetOfficial, state.official.tag)
                }
                confirming && state.update != null -> {
                    BackHandler { confirming = false }
                    ConfirmScreen(state, { confirming = false; onInstall() }, { confirming = false })
                }
                inSettings -> {
                    BackHandler { inSettings = false }
                    SettingsScreen(
                        state, { inSettings = false }, onInstalled, onIncludeTests, onFindOfficial,
                        onUpdateApp,
                    )
                }
                else -> HomeScreen(
                    state, preview, onCheck, { confirming = true }, { inSettings = true },
                    onFindOfficial, onUpdateApp, onPebbleApp,
                )
            }
        }
    }
}

/** A page whose [bottom] stays in view, unless the page is too low for that. */
@Composable
private fun Page(
    title: String,
    bottom: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), Alignment.TopCenter) {
    val pinned = maxHeight >= 560.dp * LocalDensity.current.fontScale
    Column(Modifier.widthIn(max = 480.dp).fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    title,
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                )
                content()
            }
            if (!pinned) BottomBar(bottom)
        }
        if (pinned) BottomBar(bottom)
    }
}

@Composable
private fun BottomBar(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth()) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/**
 * The user's watch, the live one as large as it fits, and what to do next. On a low page the live
 * watch is as wide as it fits, and the page scrolls.
 */
@Composable
private fun HomeScreen(
    state: UiState,
    preview: LivePreview,
    onCheck: () -> Unit,
    onInstall: () -> Unit,
    onSettings: () -> Unit,
    onGoBack: () -> Unit,
    onUpdateApp: () -> Unit,
    onPebbleApp: () -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), Alignment.TopCenter) {
    val scale = LocalDensity.current.fontScale
    val fits = maxHeight >= (if (state.appUpdate == null) 760.dp else 830.dp) * scale
    val pinned = maxHeight >= 560.dp * scale
    val lowPageWidth = with(LocalDensity.current) {
        // All of it can be seen at once above the bottom.
        screenWidthFor(constraints.maxWidth - 32.dp.roundToPx(), constraints.maxHeight * (if (pinned) 5 else 9) / 10, density)
    }
    val watch by preview.state.collectAsState()
    val bottom = @Composable {
        if (state.update == null) BottomBar { NoUpdate(state, onCheck, onGoBack) }
        else {
            if (!fits) HorizontalDivider(
                Modifier.padding(bottom = 14.dp), color = MaterialTheme.colorScheme.outlineVariant,
            )
            UpdateCard(state, state.update, onInstall, onPebbleApp)
        }
    }
    Column(Modifier.widthIn(max = 480.dp).fillMaxSize()) {
        Column(
            Modifier.weight(1f).then(if (fits) Modifier else Modifier.verticalScroll(rememberScrollState())),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Header(onSettings)
            state.appUpdate?.let { AppUpdateBar(state, it, onUpdateApp) }
            WatchCard(state, Modifier.padding(horizontal = 20.dp).padding(bottom = 4.dp))
            VersionSwitch(watch, preview::setMemorebble, preview::playDemo)
            if (fits) {
                // Room at the sides keeps swipes on the watch apart from the phone's own.
                BoxWithConstraints(
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal = 36.dp, vertical = 12.dp),
                    Alignment.Center,
                ) {
                    val width = screenWidthFor(
                        constraints.maxWidth, constraints.maxHeight, LocalDensity.current.density,
                    )
                    WatchPreview(preview, watch, width)
                }
            } else {
                Box(Modifier.padding(16.dp)) { WatchPreview(preview, watch, lowPageWidth) }
            }
            Hint(watch)
            if (!pinned) bottom()
        }
        if (pinned) bottom()
    }
}

/** The user's own watch. Blue while it is connected and can run Memorebble. */
@Composable
private fun WatchCard(state: UiState, modifier: Modifier = Modifier) {
    val watches = (state.link as? Link.Watches)?.connected.orEmpty()
    val watch = watches.singleOrNull()
    val name = watch?.name?.ifEmpty { null } ?: state.watchName ?: stringResource(R.string.your_watch)
    val lastSeen = state.installedTag?.let { versionText(it) }
    val (title, detail, version) = when {
        state.link == Link.Looking -> Triple(name, stringResource(R.string.watch_looking), lastSeen)
        state.link == Link.NoApp ->
            Triple(stringResource(R.string.watch_no_app), stringResource(R.string.watch_no_app_detail), null)
        state.link == Link.NotShared -> Triple(
            name, lastSeen ?: stringResource(R.string.watch_unknown),
            stringResource(R.string.watch_not_shared),
        )
        watches.isEmpty() -> Triple(name, stringResource(R.string.watch_away), lastSeen)
        watch == null -> Triple(
            stringResource(R.string.watch_several), watches.joinToString { it.name }, null,
        )
        else -> Triple(
            name, stringResource(R.string.watch_connected, modelName(watch.platform)),
            versionText(watch.version),
        )
    }
    val (background, color) = with(MaterialTheme.colorScheme) {
        when {
            state.obstacle in listOf(Obstacle.OtherWatch, Obstacle.SeveralWatches) ->
                errorContainer to onErrorContainer
            watch != null -> primary to onPrimary
            else -> surfaceVariant to onSurface
        }
    }
    Row(
        modifier.fillMaxWidth().background(background, corner).heightIn(min = 92.dp)
            .padding(start = 18.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(
                title, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                detail, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (version != null) Text(version, color = color, style = MaterialTheme.typography.labelMedium)
        }
        val icon = when {
            background == MaterialTheme.colorScheme.errorContainer -> R.drawable.ic_warning
            state.link == Link.NotShared -> R.drawable.ic_watch_unknown
            state.link == Link.Looking || watch != null -> R.drawable.ic_watch
            else -> R.drawable.ic_watch_away
        }
        PebbleIcon(icon, onColor = watch != null && icon == R.drawable.ic_watch)
    }
}

/** An icon of PebbleOS, black on white. In the dark it is the other way round, but not [onColor]. */
@Composable
private fun PebbleIcon(icon: Int, description: String? = null, onColor: Boolean = false) = Image(
    painterResource(icon), description,
    colorFilter = if (isSystemInDarkTheme() && !onColor) inverted else null,
)

private val inverted = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

@Composable
private fun versionText(tag: String) =
    "${stringResource(if (isMemorebble(tag)) R.string.memorebble else R.string.pebbleos)} $tag"

@Composable
private fun modelName(platform: String) = when (platform) {
    "aplite" -> "Pebble"
    "basalt" -> "Pebble Time"
    "chalk" -> "Pebble Time Round"
    "diorite" -> "Pebble 2"
    "emery" -> "Pebble Time 2"
    "flint" -> "Pebble 2 Duo"
    "gabbro" -> "Pebble Round 2"
    else -> stringResource(R.string.other_model)
}

private val Obstacle.text
    get() = when (this) {
        Obstacle.NoApp -> R.string.obstacle_no_app
        Obstacle.NoWatch -> R.string.obstacle_no_watch
        Obstacle.OtherWatch -> R.string.obstacle_other_watch
        Obstacle.SeveralWatches -> R.string.obstacle_several_watches
    }

@Composable
private fun Header(onSettings: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Image(painterResource(R.drawable.ic_logo), contentDescription = null)
    Text(
        stringResource(R.string.memorebble),
        Modifier.weight(1f).semantics { heading() },
        style = MaterialTheme.typography.headlineMedium,
    )
    IconButton(onSettings, Modifier.size(48.dp)) {
        PebbleIcon(R.drawable.ic_settings, stringResource(R.string.settings))
    }
}

/** Shown only while there is a newer version of this app. */
@Composable
private fun AppUpdateBar(state: UiState, update: Release, onUpdate: () -> Unit) = Row(
    Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp).fillMaxWidth()
        .highlight().heightIn(min = 56.dp).padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    if (state.appProgress != null) {
        Column(Modifier.weight(1f).padding(end = 8.dp), Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.app_update_loading, update.version),
                color = color, style = MaterialTheme.typography.titleMedium,
            )
            LinearProgressIndicator(
                { state.appProgress }, Modifier.fillMaxWidth(),
                trackColor = MaterialTheme.colorScheme.surface,
            )
        }
    } else {
        TwoLines(
            stringResource(R.string.app_update, update.version),
            state.appProblem?.let { stringResource(it.text) }
                ?: stringResource(R.string.app_update_detail, state.appVersion),
            Modifier.weight(1f), color,
        )
        Button(onUpdate, Modifier.heightIn(min = 48.dp), !state.busy, RoundedCornerShape(9.dp)) {
            Text(stringResource(R.string.app_update_button))
        }
    }
}

@Composable
private fun Hint(watch: PreviewState) = Text(
    stringResource(
        when {
            watch.phase == PreviewState.Phase.Unavailable -> R.string.hint_recorded
            watch.phase == PreviewState.Phase.Starting -> R.string.starting
            watch.demo -> R.string.hint_demo
            watch.atHome -> R.string.hint_home
            else -> R.string.hint_app
        }
    ),
    Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 14.dp),
    textAlign = TextAlign.Center,
    // The watch above shouldn't change its size with the hint.
    minLines = 2,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodyMedium,
)

/** What is new stands out from the rest of the page. */
@Composable
private fun Modifier.highlight() = background(MaterialTheme.colorScheme.primaryContainer, corner)
    .border(2.dp, MaterialTheme.colorScheme.primary, corner)

@Composable
private fun ColumnScope.NoUpdate(state: UiState, onCheck: () -> Unit, onGoBack: () -> Unit) {
    state.problem?.let { ProblemText(it) }
    if (state.checked) {
        Text(
            stringResource(if (state.canGoBack) R.string.up_to_date else R.string.no_release),
            style = MaterialTheme.typography.titleMedium,
        )
    }
    if (state.progress != null) return Progress(state.progress)
    val check = if (state.checking) R.string.checking else R.string.check
    // The update of the app comes first.
    if (state.appUpdate == null) MainButton(check, onCheck, !state.busy)
    else LineButton(check, onCheck, !state.busy)
    if (state.canGoBack) LineButton(R.string.go_back, onGoBack, !state.busy)
}

@Composable
private fun UpdateCard(
    state: UiState,
    release: Release,
    onInstall: () -> Unit,
    onPebbleApp: () -> Unit,
) = Column(
    Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp)
        .highlight().padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(if (state.canGoBack) R.string.update_available else R.string.new_for_you),
            Modifier.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp),
            color = MaterialTheme.colorScheme.onPrimary,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            stringResource(R.string.size, release.size / 1e6), Modifier.weight(1f),
            textAlign = TextAlign.End, color = color, style = MaterialTheme.typography.bodyMedium,
        )
    }
    Column {
        Text(
            stringResource(R.string.new_version, release.tag), color = color,
            style = MaterialTheme.typography.titleLarge,
        )
        // The first point. All of the notes are on the release page.
        val note = release.notes.lines().run { find { it.startsWith("- ") } ?: first() }.removePrefix("- ")
        if (note.isNotEmpty() && state.obstacle == null) {
            Text(
                note, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    if (release.isTest) {
        Text(
            stringResource(R.string.test_version), color = color,
            style = MaterialTheme.typography.labelMedium,
        )
    }
    state.problem?.let { ProblemText(it) }
    val obstacle = state.obstacle
    when {
        state.progress != null -> Progress(state.progress)
        obstacle == null ->
            MainButton(R.string.install, onInstall, enabled = !state.busy && state.link != Link.Looking)
        else -> {
            Text(stringResource(obstacle.text), color = color, style = MaterialTheme.typography.bodyMedium)
            if (obstacle == Obstacle.NoWatch || obstacle == Obstacle.SeveralWatches) {
                MainButton(R.string.open_pebble_app, onPebbleApp)
            }
        }
    }
}

@Composable
private fun Progress(progress: Float) {
    Text(stringResource(R.string.downloading), style = MaterialTheme.typography.labelMedium)
    LinearProgressIndicator(
        { progress },
        Modifier.fillMaxWidth().padding(bottom = 12.dp),
        trackColor = MaterialTheme.colorScheme.surface,
    )
}

@Composable
private fun SettingsScreen(
    state: UiState,
    onBack: () -> Unit,
    onInstalled: () -> Unit,
    onIncludeTests: (Boolean) -> Unit,
    onGoBack: () -> Unit,
    onUpdateApp: () -> Unit,
) = Column(
    Modifier.fillMaxSize().safeDrawingPadding().wrapContentWidth().widthIn(max = 480.dp)
        .verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onBack, Modifier.size(48.dp)) {
            PebbleIcon(R.drawable.ic_back, stringResource(R.string.back))
        }
        Text(
            stringResource(R.string.settings),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
        )
    }
    val line = Modifier.padding(horizontal = 20.dp)
    state.appUpdate?.let {
        TwoLines(
            stringResource(R.string.app_update_setting),
            stringResource(R.string.app_update_setting_detail, it.version, state.appVersion),
            Modifier.fillMaxWidth()
                .clickable(enabled = !state.busy, role = Role.Button) { onBack(); onUpdateApp() }
                .padding(horizontal = 20.dp, vertical = 14.dp),
        )
        HorizontalDivider(line, color = MaterialTheme.colorScheme.outlineVariant)
    }
    Row(
        Modifier.fillMaxWidth().toggleable(
            value = state.includeTests,
            role = Role.Switch,
            onValueChange = onIncludeTests,
            enabled = !state.busy,
        ).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TwoLines(
            stringResource(R.string.include_tests), stringResource(R.string.include_tests_detail),
            Modifier.weight(1f),
        )
        Switch(state.includeTests, onCheckedChange = null, enabled = !state.busy)
    }
    // Otherwise the Pebble app tells.
    state.update?.takeIf { state.link == Link.NotShared }?.let {
        HorizontalDivider(line, color = MaterialTheme.colorScheme.outlineVariant)
        TwoLines(
            stringResource(R.string.already_installed),
            stringResource(R.string.already_installed_detail, it.tag),
            Modifier.fillMaxWidth().clickable(enabled = !state.busy) { onInstalled(); onBack() }
                .padding(horizontal = 20.dp, vertical = 14.dp),
        )
    }
    if (state.canGoBack) {
        HorizontalDivider(line, color = MaterialTheme.colorScheme.outlineVariant)
        TwoLines(
            stringResource(R.string.go_back), stringResource(R.string.go_back_detail),
            Modifier.fillMaxWidth()
                .clickable(enabled = !state.busy, role = Role.Button) { onBack(); onGoBack() }
                .padding(horizontal = 20.dp, vertical = 14.dp),
        )
    }
    HorizontalDivider(line, color = MaterialTheme.colorScheme.outlineVariant)
    TwoLines(
        stringResource(R.string.about_title), stringResource(R.string.about, state.appVersion),
        Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
    )
    val links = LocalUriHandler.current
    listOf(
        Triple(R.string.privacy, R.string.privacy_detail, Source.PRIVACY),
        Triple(R.string.source, R.string.source_detail, Source.CODE),
    ).forEach { (title, detail, link) ->
        HorizontalDivider(line, color = MaterialTheme.colorScheme.outlineVariant)
        TwoLines(
            stringResource(title), stringResource(detail),
            Modifier.fillMaxWidth().clickable(role = Role.Button) { links.openOrIgnore(link) }
                .padding(horizontal = 20.dp, vertical = 14.dp),
        )
    }
}

/** Without a browser there is nothing to open. */
private fun UriHandler.openOrIgnore(link: String) {
    try {
        openUri(link)
    } catch (_: IllegalArgumentException) {
    }
}

private enum class Mark { Done, ToDo, Blocked }

@Composable
private fun ConfirmScreen(
    state: UiState,
    onContinue: () -> Unit,
    onCancel: () -> Unit,
    /** Going back to this version of the official firmware. */
    official: String? = null,
) = Page(
    stringResource(if (official == null) R.string.confirm_title else R.string.go_back),
    bottom = {
        MainButton(
            R.string.confirm_yes, onContinue,
            enabled = !state.busy && state.obstacle == null && state.link != Link.Looking,
        )
        LineButton(R.string.cancel, onCancel)
    },
) {
    WatchCard(state)
    if (official != null) {
        Text(stringResource(R.string.go_back_text, official), style = MaterialTheme.typography.bodyLarge)
    }
    val obstacle = state.obstacle
    when {
        obstacle != null -> Check(Mark.Blocked, R.string.confirm_blocked, obstacle.text)
        // The Pebble app told that it is the right one, and the only one.
        state.link.watch?.supported == true ->
            Check(Mark.Done, R.string.confirm_watch, R.string.confirm_watch_done)
        else -> {
            Check(Mark.ToDo, R.string.confirm_watch, R.string.confirm_watch_detail)
            Check(Mark.ToDo, R.string.confirm_others, R.string.confirm_others_detail)
        }
    }
    Check(Mark.ToDo, R.string.confirm_charge, R.string.confirm_charge_detail)
    if (official == null) Check(Mark.ToDo, R.string.confirm_way_back, R.string.confirm_way_back_detail)
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer, corner).padding(16.dp),
    ) {
        TwoLines(
            stringResource(if (official == null) R.string.confirm_risk else R.string.go_back_risk),
            stringResource(R.string.confirm_risk_detail),
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

@Composable
private fun Check(mark: Mark, title: Int, detail: Int) =
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        when (mark) {
            Mark.ToDo -> PebbleIcon(R.drawable.ic_to_do)
            Mark.Done -> PebbleIcon(R.drawable.ic_done, onColor = true)
            Mark.Blocked -> PebbleIcon(R.drawable.ic_blocked, onColor = true)
        }
        TwoLines(stringResource(title), stringResource(detail), Modifier.weight(1f))
    }

/** Until the Pebble app says that [tag] is on the watch. */
@Composable
private fun WaitScreen(state: UiState, tag: String, onPebbleApp: () -> Unit, onStop: () -> Unit) = Page(
    stringResource(R.string.wait_title),
    bottom = {
        MainButton(R.string.open_pebble_app, onPebbleApp)
        LineButton(R.string.wait_stop, onStop)
    },
) {
    WatchCard(state)
    Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), Alignment.Center) { WaitingLogo() }
    Text(stringResource(R.string.wait_text, tag), style = MaterialTheme.typography.bodyLarge)
    Text(
        stringResource(R.string.confirm_risk_detail),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** For Pebble apps that don't tell which version is on the watch. */
@Composable
private fun ResultScreen(tag: String, onInstalled: () -> Unit, onNotInstalled: () -> Unit) = Page(
    stringResource(R.string.result_title),
    bottom = {
        MainButton(R.string.result_yes, onInstalled)
        LineButton(R.string.result_no, onNotInstalled)
    },
) {
    Text(
        stringResource(R.string.result_text, tag),
        style = MaterialTheme.typography.bodyLarge,
    )
    Text(
        stringResource(R.string.confirm_risk_detail),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** What the live watch runs. It isn't blue, as it has nothing to do with the user's own watch. */
@Composable
private fun VersionSwitch(
    watch: PreviewState,
    onChange: (Boolean) -> Unit,
    onPlayDemo: () -> Unit,
) = Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth()) {
    val recorded = watch.phase == PreviewState.Phase.Unavailable
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(if (recorded) R.string.take_a_look else R.string.try_it),
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        if (!watch.demo && !recorded) {
            TextButton(onPlayDemo, colors = textColors()) {
                Text(stringResource(R.string.play_demo), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, corner)
            .padding(4.dp).selectableGroup(),
    ) {
        listOf(false to R.string.pebbleos, true to R.string.memorebble).forEach { (value, name) ->
            val selected = value == watch.memorebble
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                    .background(if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent)
                    .selectable(selected, role = Role.Tab) { onChange(value) }
                    .heightIn(min = 48.dp).padding(horizontal = 4.dp),
                Alignment.Center,
            ) {
                Text(
                    stringResource(name),
                    color = if (selected) MaterialTheme.colorScheme.surface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun TwoLines(
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) = Column(modifier) {
    Text(title, color = color, style = MaterialTheme.typography.titleMedium)
    Detail(detail)
}

@Composable
private fun Detail(text: String, maxLines: Int = Int.MAX_VALUE) = Text(
    text,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodyMedium,
)

@Composable
private fun textColors() =
    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.tertiary)

@Composable
private fun MainButton(text: Int, onClick: () -> Unit, enabled: Boolean = true) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled, corner) {
        Text(stringResource(text), textAlign = TextAlign.Center)
    }

@Composable
private fun LineButton(
    text: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
) = OutlinedButton(
    onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled, corner,
    ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.tertiary),
    border = BorderStroke(
        2.dp,
        if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
    ),
) {
    Text(stringResource(text), textAlign = TextAlign.Center)
}

@Composable
private fun ProblemText(problem: Problem) = Text(
    stringResource(problem.text),
    color = MaterialTheme.colorScheme.error,
    style = MaterialTheme.typography.labelMedium,
)

private val Problem.text
    get() = when (this) {
        Problem.Offline -> R.string.problem_offline
        Problem.GitHubBusy -> R.string.problem_busy
        Problem.GitHubAnswer -> R.string.problem_answer
        Problem.BadFile -> R.string.problem_file
        Problem.NoPebbleApp -> R.string.problem_no_app
        Problem.BadAppFile -> R.string.problem_app_file
        Problem.NoInstaller -> R.string.problem_no_installer
    }
