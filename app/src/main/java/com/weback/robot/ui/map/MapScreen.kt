package com.weback.robot.ui.map

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.weback.robot.R
import com.weback.robot.domain.map.RasterSnapshot
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.SyntheticReplayPlaybackState

@Composable
fun MapScreen(
    viewModel: MapViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDiagnostics: (() -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onRefreshClock()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    BackHandler(enabled = true) {
        viewModel.onScreenExit()
        onNavigateBack()
    }
    MapScreen(
        uiState = uiState,
        onPlayOrResume = viewModel::onPlayOrResume,
        onPauseReplay = viewModel::onPauseReplay,
        onRestartReplay = viewModel::onRestartReplay,
        onNavigateBack = {
            viewModel.onScreenExit()
            onNavigateBack()
        },
        modifier = modifier,
        onTargetHostChanged = viewModel::onTargetHostChanged,
        onToggleTargetConfirmed = viewModel::onToggleTargetConfirmed,
        onStartLiveSession = viewModel::onStartLiveSession,
        onReconnectLiveSession = viewModel::onReconnectLiveSession,
        onOpenDiagnostics = onOpenDiagnostics,
        onStopLiveSession = viewModel::onStopSession,
        onSaveSnapshotIdChanged = viewModel::onSaveSnapshotIdChanged,
        onToggleSaveConsent = viewModel::onToggleSaveConsent,
        onSaveCurrentSnapshot = viewModel::onSaveCurrentSnapshot,
        onLoadSavedSnapshot = { viewModel.onLoadSavedSnapshot() },
        onDeleteSavedSnapshot = { viewModel.onDeleteSavedSnapshot() },
        onRefreshSavedSnapshots = viewModel::onRefreshSavedSnapshots,
        onClearImportedSnapshot = viewModel::onClearImportedSnapshot
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    uiState: LocalMapUiState,
    onPlayOrResume: () -> Unit,
    onPauseReplay: () -> Unit,
    onRestartReplay: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onTargetHostChanged: (String) -> Unit = {},
    onToggleTargetConfirmed: (Boolean) -> Unit = {},
    onStartLiveSession: () -> Unit = {},
    onReconnectLiveSession: () -> Unit = {},
    onStopLiveSession: () -> Unit = {},
    onOpenDiagnostics: (() -> Unit)? = null,
    onSaveSnapshotIdChanged: (String) -> Unit = {},
    onToggleSaveConsent: (Boolean) -> Unit = {},
    onSaveCurrentSnapshot: () -> Unit = {},
    onLoadSavedSnapshot: () -> Unit = {},
    onDeleteSavedSnapshot: () -> Unit = {},
    onRefreshSavedSnapshots: () -> Unit = {},
    onClearImportedSnapshot: () -> Unit = {}
) {
    Scaffold(
        topBar = {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val landscape = maxWidth >= 600.dp && maxWidth > maxHeight
                val compactPortrait = maxWidth < 600.dp && maxWidth <= maxHeight
                val fontScale = LocalDensity.current.fontScale
                val landscapeCompact = landscape && fontScale >= 1.3f
                val actionLabelSize = if (compactPortrait) Modifier.width(IntrinsicSize.Max) else Modifier
                val actionPadding = if (landscapeCompact) PaddingValues(horizontal = 8.dp, vertical = 2.dp) else ButtonDefaults.ContentPadding
                val title: @Composable () -> Unit = {
                    Text(
                        text = stringResource(id = R.string.local_map_viewer_title),
                        style = if (landscapeCompact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleLarge,
                        fontSize = if (landscapeCompact) 11.sp else TextUnit.Unspecified,
                        lineHeight = if (landscapeCompact) 12.5.sp else TextUnit.Unspecified
                    )
                }
                val actionStyle = if (landscapeCompact) {
                    MaterialTheme.typography.labelMedium.copy(fontSize = 10.5.sp, lineHeight = 12.sp)
                } else {
                    MaterialTheme.typography.labelLarge
                }
                val actions: @Composable () -> Unit = {
                    if (onOpenDiagnostics != null) {
                        OutlinedButton(
                            onClick = onOpenDiagnostics,
                            contentPadding = actionPadding,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("btn_open_diagnostic_inspector")
                        ) {
                            Text(
                                text = stringResource(R.string.diagnostic_title),
                                style = actionStyle,
                                modifier = actionLabelSize
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onNavigateBack,
                        contentPadding = actionPadding,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .heightIn(min = 48.dp)
                            .testTag("btn_back_to_simulator")
                            .semantics { traversalIndex = -4f }
                    ) {
                        Text(
                            text = stringResource(id = R.string.action_back_to_simulator),
                            style = actionStyle,
                            modifier = actionLabelSize
                        )
                    }
                }
                if (compactPortrait || landscapeCompact) {
                    CompactPortraitMapBar(
                        title = title,
                        actions = actions,
                        minBarHeight = if (landscape) 56.dp else 64.dp,
                        forceSharedRow = landscapeCompact
                    )
                } else {
                    val barSize = if (landscape) Modifier.height(56.dp) else Modifier
                    TopAppBar(
                        modifier = barSize.semantics { isTraversalGroup = false },
                        title = title,
                        actions = { actions() },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val twoPane = maxWidth >= 600.dp && maxWidth > maxHeight
            val fontScale = LocalDensity.current.fontScale
            val bilingual = LocalConfiguration.current.locales.let { !it.isEmpty && it[0].language == "vi" }
            val enlargedPortrait = !twoPane && fontScale >= 2f
            val wideDock = twoPane && (bilingual || fontScale >= 1.3f)
            val dockHeight = when {
                wideDock && bilingual && maxHeight <= 320.dp -> 56.dp
                wideDock -> 64.dp
                fontScale >= 2f -> 184.dp
                fontScale >= 1.5f -> 128.dp
                fontScale >= 1.3f -> 96.dp
                twoPane && maxHeight <= 320.dp -> 56.dp
                twoPane -> 88.dp
                else -> 64.dp
            }
            val hasReservation = onOpenDiagnostics == null
            val mapHeight = if (twoPane) {
                (maxHeight - 56.dp - dockHeight - 56.dp).coerceAtLeast(180.dp)
            } else {
                val reserved = if (hasReservation) 48.dp else 0.dp
                val scrollableHeight = maxHeight - innerPadding.calculateTopPadding() - dockHeight - reserved
                (scrollableHeight * 0.45f).coerceAtLeast(240.dp)
            }
            val mapColumns = when {
                maxWidth <= 320.dp -> 1
                twoPane -> 4
                else -> 2
            }
            val dock: @Composable () -> Unit = {
                SourceStateDock(
                    sourceLabel = uiState.sourceBadgeLabel,
                    stateLabel = uiState.connectionStateLabel,
                    ageMs = uiState.mapAgeMs.takeIf { uiState.currentSnapshot != null },
                    showStop = uiState.supportsLiveLan,
                    stopEnabled = uiState.canStopLive,
                    onStop = onStopLiveSession,
                    minimumHeight = dockHeight,
                    wideDock = wideDock,
                    bilingual = bilingual
                )
            }
            val map: @Composable () -> Unit = {
                CompositionLocalProvider(LocalControlColumnLimit provides mapColumns) {
                    val retainedFrame = uiState.currentSnapshot != null && when (uiState.connectionState) {
                        LocalMapConnectionState.STALE, LocalMapConnectionState.DISCONNECTED,
                        LocalMapConnectionState.ERROR -> true
                        else -> false
                    }
                    MapRegion(uiState.currentSnapshot, mapHeight, retainedFrame, tightSpacing = twoPane || enlargedPortrait, titleBelow = wideDock || (enlargedPortrait && bilingual))
                }
            }
            val details: @Composable () -> Unit = {
                if (uiState.supportsLiveLan) {
                    LiveLanControlsCard(
                        uiState = uiState,
                        bilingual = bilingual,
                        onTargetHostChanged = onTargetHostChanged,
                        onToggleTargetConfirmed = onToggleTargetConfirmed,
                        onStartLiveSession = onStartLiveSession,
                        onReconnectLiveSession = onReconnectLiveSession
                    )
                }
                SyntheticReplayControlsCard(uiState, onPlayOrResume, onPauseReplay, onRestartReplay)
                StatusTruthfulnessCard(uiState)
                SavedSnapshotsCard(
                    uiState = uiState,
                    onSaveSnapshotIdChanged = onSaveSnapshotIdChanged,
                    onToggleSaveConsent = onToggleSaveConsent,
                    onSaveCurrentSnapshot = onSaveCurrentSnapshot,
                    onLoadSavedSnapshot = onLoadSavedSnapshot,
                    onDeleteSavedSnapshot = onDeleteSavedSnapshot,
                    onRefreshSavedSnapshots = onRefreshSavedSnapshots,
                    onClearImportedSnapshot = onClearImportedSnapshot
                )
                UnsupportedCapabilitiesCard()
                if (uiState.sourceKind == com.weback.robot.protocol.local.LocalTelemetrySourceKind.SYNTHETIC_REPLAY) {
                    TrainingMapList()
                }
            }
            val body = Modifier.fillMaxSize().padding(innerPadding)
            if (twoPane) {
                val mapPane: @Composable () -> Unit = {
                    MapScrollColumn(Modifier.fillMaxSize(), verticalPadding = 0.dp) { map() }
                }
                val controlPane: @Composable () -> Unit = {
                    Column {
                        MapScrollColumn(Modifier.weight(1f), verticalPadding = if (wideDock) 0.dp else 12.dp) { details() }
                        if (hasReservation) ObsReservedSlot()
                    }
                }
                if (wideDock) {
                    EnlargedLandscapePanes(body, if (bilingual) viMapPaneFraction else enMapPaneFraction, dock, mapPane, controlPane)
                } else {
                    Row(body) {
                        Column(Modifier.fillMaxWidth(enMapPaneFraction)) {
                            dock()
                            mapPane()
                        }
                        controlPane()
                    }
                }
            } else {
                Column(body) {
                    dock()
                    MapScrollColumn(Modifier.weight(1f), verticalPadding = if (enlargedPortrait) 0.dp else 12.dp) {
                        map()
                        details()
                    }
                    if (hasReservation) ObsReservedSlot()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompactPortraitMapBar(
    title: @Composable () -> Unit,
    actions: @Composable () -> Unit,
    minBarHeight: Dp = 64.dp,
    forceSharedRow: Boolean = false
) {
    Surface(
        modifier = Modifier.semantics { isTraversalGroup = false },
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Layout(
            content = { title(); actions() },
            modifier = Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets)
        ) { children, constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val width = constraints.maxWidth
            val minHeight = minBarHeight.roundToPx()
            val inset = 16.dp.roundToPx()
            val gap = 8.dp.roundToPx()
            val buttons = children.drop(1).map { it.measure(loose) }
            val buttonsWidth = buttons.sumOf { it.width }
            val titleSpace = (width - buttonsWidth - inset - gap).coerceAtLeast(0)
            val titleChild = children.first()
            val sharedRow = if (forceSharedRow) {
                titleSpace > 0 && buttonsWidth <= width
            } else {
                titleSpace > 0 && titleChild.maxIntrinsicHeight(titleSpace) <= minHeight
            }
            val titleWidth = if (sharedRow) titleSpace else (width - inset * 2).coerceAtLeast(0)
            val heading = titleChild.measure(loose.copy(maxWidth = titleWidth))
            val stackButtons = buttonsWidth > width
            val buttonsHeight = if (stackButtons) buttons.sumOf { it.height } else buttons.maxOf { it.height }
            val contentHeight = if (sharedRow) maxOf(heading.height, buttonsHeight) else heading.height + buttonsHeight
            val height = maxOf(minHeight, contentHeight).coerceAtMost(constraints.maxHeight)
            layout(width, height) {
                heading.placeRelative(inset, if (sharedRow) (height - heading.height) / 2 else 0)
                var x = width - buttonsWidth
                var y = if (sharedRow) 0 else heading.height
                for (button in buttons) {
                    if (stackButtons) {
                        button.placeRelative(width - button.width, y)
                        y += button.height
                    } else {
                        val rowHeight = if (sharedRow) height else buttonsHeight
                        button.placeRelative(x, y + (rowHeight - button.height) / 2)
                        x += button.width
                    }
                }
            }
        }
    }
}

private const val enMapPaneFraction = 1.6f / 2.6f
private const val viMapPaneFraction = 0.50f
private val mapHeaderBottom = HorizontalAlignmentLine(::maxOf)
private val controlHeaderBottom = HorizontalAlignmentLine(::maxOf)

private fun Modifier.reportHeaderBottom(line: HorizontalAlignmentLine) = layout { measurable, constraints ->
    val header = measurable.measure(constraints)
    layout(header.width, header.height, mapOf(line to header.height)) { header.placeRelative(0, 0) }
}

@Composable
private fun EnlargedLandscapePanes(
    modifier: Modifier,
    paneFraction: Float,
    dock: @Composable () -> Unit,
    map: @Composable () -> Unit,
    controls: @Composable () -> Unit
) {
    Layout(content = { dock(); map(); controls() }, modifier = modifier) { children, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val headers = children[0].measure(constraints.copy(minHeight = 0))
        val mapTop = headers[mapHeaderBottom]
        val controlTop = headers[controlHeaderBottom]
        val mapWidth = (width * paneFraction).roundToInt()
        val mapPane = children[1].measure(Constraints.fixed(mapWidth, height - mapTop))
        val controlPane = children[2].measure(Constraints.fixed(width - mapWidth, height - controlTop))
        layout(width, height) {
            headers.placeRelative(0, 0)
            mapPane.placeRelative(0, mapTop)
            controlPane.placeRelative(mapWidth, controlTop)
        }
    }
}

private val dockMetadataFont = FontFamily(Font(DeviceFontFamilyName("sans-serif-condensed")))

private val LocalControlColumnLimit = staticCompositionLocalOf { Int.MAX_VALUE }

@Composable
private fun MapScrollColumn(
    modifier: Modifier,
    verticalPadding: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = verticalPadding)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

@Composable
private fun SourceStateDock(
    sourceLabel: String,
    stateLabel: String,
    ageMs: Long?,
    showStop: Boolean,
    stopEnabled: Boolean,
    onStop: () -> Unit,
    minimumHeight: Dp,
    wideDock: Boolean,
    bilingual: Boolean
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("source_state_dock")) {
        val dockWidth = maxWidth
        val metadataMaxWidth = maxWidth * 0.36f
        val compact = maxWidth <= 320.dp
        val stackStop = compact || fontScale >= 2f
        val stopLabel = stringResource(R.string.action_live_stop)
        val stopStyle = MaterialTheme.typography.labelLarge
        val stopTextWidth = with(LocalDensity.current) {
            rememberTextMeasurer().measure(stopLabel, stopStyle, softWrap = false).size.width.toDp()
        }
        val stopPadding = when {
            bilingual -> 4.dp
            wideDock -> 2.dp
            else -> 8.dp
        }
        val stop: @Composable (Modifier) -> Unit = { modifier ->
            OutlinedButton(
                onClick = onStop,
                enabled = stopEnabled,
                modifier = modifier.heightIn(min = 48.dp).testTag("btn_live_stop")
                    .semantics { traversalIndex = -2f },
                contentPadding = PaddingValues(horizontal = stopPadding, vertical = 4.dp)
            ) {
                Text(stopLabel, Modifier.width(stopTextWidth + 1.dp), style = stopStyle, softWrap = false)
            }
        }
        val badge: @Composable (Modifier) -> Unit = { modifier ->
            Text(sourceLabel, modifier.testTag("local_map_source_badge").semantics { traversalIndex = -1f },
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, fontFamily = dockMetadataFont)
        }
        val compactStackedLeftDock = wideDock && bilingual && showStop && dockWidth <= 640.dp && fontScale >= 2f
        val state: @Composable (Modifier) -> Unit = { modifier ->
            Text(stateLabel, modifier.testTag("local_map_state_label").semantics {
                traversalIndex = -3f
                liveRegion = LiveRegionMode.Polite
            },
                style = MaterialTheme.typography.titleSmall,
                fontSize = if (compactStackedLeftDock) 11.sp else TextUnit.Unspecified,
                lineHeight = if (compactStackedLeftDock) 12.sp else TextUnit.Unspecified,
                fontWeight = FontWeight.SemiBold,
                fontFamily = dockMetadataFont)
        }
        val age: @Composable (Modifier) -> Unit = { modifier ->
            if (ageMs != null) {
                Text(stringResource(R.string.local_map_dock_age, ageMs), modifier,
                    style = MaterialTheme.typography.labelSmall, fontFamily = dockMetadataFont, lineHeight = 12.sp)
            }
        }
        val compactWideDisclosures = wideDock && bilingual && maxHeight <= 320.dp
        val isolation: @Composable (Modifier) -> Unit = { modifier ->
            if (showStop) Text(
                stringResource(if (bilingual) R.string.local_live_dock_isolation_en_disclosure else R.string.local_live_dock_isolation),
                modifier,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = dockMetadataFont,
                fontSize = if (compactWideDisclosures) 9.sp else TextUnit.Unspecified,
                lineHeight = if (compactWideDisclosures) 10.sp else 12.sp
            )
        }
        val warning: @Composable () -> Unit = {
            Text(
                stringResource(
                    when {
                        !showStop -> R.string.local_replay_dock_info
                        bilingual -> R.string.local_live_dock_warning_en_disclosure
                        else -> R.string.local_live_dock_warning_short
                    }
                ),
                modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall,
                fontSize = if (compactWideDisclosures) 9.sp else TextUnit.Unspecified,
                lineHeight = when {
                    compactWideDisclosures -> 10.sp
                    wideDock && bilingual -> 11.sp
                    wideDock -> 12.sp
                    bilingual -> 12.sp
                    else -> 14.sp
                }
            )
            if (showStop && bilingual) {
                Text(
                    stringResource(R.string.local_live_dock_warning_vi_summary),
                    Modifier.fillMaxWidth().testTag("vi_dock_warning"),
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = if (compactWideDisclosures) 9.sp else TextUnit.Unspecified,
                    lineHeight = if (compactWideDisclosures) 10.sp else if (wideDock || fontScale >= 2f) 11.sp else 14.sp
                )
                Text(
                    stringResource(R.string.local_live_dock_isolation_vi_summary),
                    Modifier.fillMaxWidth().testTag("vi_dock_isolation"),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = dockMetadataFont,
                    fontSize = if (compactWideDisclosures) 9.sp else TextUnit.Unspecified,
                    lineHeight = if (compactWideDisclosures) 10.sp else if (fontScale >= 2f) 11.sp else 14.sp
                )
            }
        }
        val dockOuterPadding = when {
            wideDock && bilingual -> 2.dp
            wideDock -> 0.dp
            bilingual -> 4.dp
            else -> 8.dp
        }
        Column(
            Modifier.fillMaxWidth().heightIn(min = minimumHeight).padding(horizontal = dockOuterPadding),
            verticalArrangement = Arrangement.Center
        ) {
            if (wideDock) {
                val hdrFraction = if (bilingual) viMapPaneFraction else enMapPaneFraction
                Row(Modifier.fillMaxWidth()) {
                    if (compactStackedLeftDock) {
                        Column(
                            Modifier.fillMaxWidth(hdrFraction).reportHeaderBottom(mapHeaderBottom)
                                .heightIn(min = minimumHeight).padding(horizontal = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
                            state(Modifier.fillMaxWidth())
                            stop(Modifier)
                        }
                    } else {
                        Row(
                            Modifier.fillMaxWidth(hdrFraction).reportHeaderBottom(mapHeaderBottom)
                                .heightIn(min = minimumHeight).padding(horizontal = if (bilingual) 4.dp else 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(if (bilingual) 4.dp else 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            state(Modifier.weight(1f))
                            if (showStop) stop(Modifier)
                        }
                    }
                    Column(Modifier.weight(1f).reportHeaderBottom(controlHeaderBottom)
                        .padding(horizontal = if (bilingual) 4.dp else 2.dp)) {
                        if (bilingual) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                badge(Modifier.weight(1f, fill = false))
                                age(Modifier)
                            }
                        } else {
                            badge(Modifier.fillMaxWidth())
                            age(Modifier.fillMaxWidth())
                        }
                        warning()
                        isolation(Modifier.fillMaxWidth())
                    }
                }
            } else if (bilingual) {
                val stackBilingualStop = showStop && (stackStop || stopTextWidth + 24.dp > dockWidth * 0.42f)
                if (stackBilingualStop) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        badge(Modifier.weight(1f, fill = false))
                        age(Modifier)
                    }
                    state(Modifier.fillMaxWidth())
                    stop(Modifier.fillMaxWidth())
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                badge(Modifier.weight(1f, fill = false))
                                age(Modifier)
                            }
                            state(Modifier.fillMaxWidth())
                        }
                        if (showStop) stop(Modifier)
                    }
                }
                warning()
                isolation(Modifier.fillMaxWidth())
            } else if (showStop && !stackStop && fontScale < 1.3f) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        badge(Modifier.fillMaxWidth())
                        state(Modifier.fillMaxWidth())
                        age(Modifier.fillMaxWidth())
                    }
                    Column(Modifier.weight(1.3f)) {
                        warning()
                        isolation(Modifier.fillMaxWidth())
                    }
                    stop(Modifier)
                }
            } else if (stackStop) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        badge(Modifier.fillMaxWidth())
                        state(Modifier.fillMaxWidth())
                    }
                    Column(Modifier.width(metadataMaxWidth)) {
                        age(Modifier.fillMaxWidth())
                        isolation(Modifier.fillMaxWidth())
                    }
                }
                if (showStop) stop(Modifier.fillMaxWidth())
                warning()
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        badge(Modifier.fillMaxWidth())
                        state(Modifier.fillMaxWidth())
                        isolation(Modifier.fillMaxWidth())
                    }
                    Column(Modifier.width(stopTextWidth + 18.dp), horizontalAlignment = Alignment.End) {
                        age(Modifier.fillMaxWidth())
                        if (showStop) stop(Modifier)
                    }
                }
                warning()
            }
        }
    }
}

@Composable
private fun ObsReservedSlot() {
    val unavailable = stringResource(R.string.map_inspector_unavailable)
    OutlinedButton(
        enabled = false,
        onClick = {},
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("obs_diag_reserved_slot")
            .semantics {
                stateDescription = unavailable
                traversalIndex = 1f
            }
    ) {
        Text(stringResource(R.string.map_inspector_planned), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MapRegion(snapshot: RasterSnapshot?, mapHeight: Dp, retainedFrame: Boolean, tightSpacing: Boolean, titleBelow: Boolean) {
    // Keep an explicit gesture selection across rotation, but start in page mode after process death.
    val interactionSaver = remember {
        val processStart = android.os.Process.getStartElapsedRealtime()
        Saver<Boolean, Long>(
            save = { active -> if (active) processStart else null },
            restore = { savedStart -> savedStart == processStart }
        )
    }
    var interactionActive by rememberSaveable(stateSaver = interactionSaver) { mutableStateOf(false) }
    Card(
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = if (tightSpacing) 0.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (tightSpacing) 0.dp else 8.dp)
        ) {
            val title: @Composable () -> Unit = {
                Text(stringResource(R.string.local_map_canvas_title), style = MaterialTheme.typography.titleMedium)
            }
            if (!titleBelow) title()
            MapCanvas(
                snapshot = snapshot,
                mapHeight = mapHeight,
                retainedFrame = retainedFrame,
                interactionActive = interactionActive,
                onToggleInteraction = { interactionActive = !interactionActive }
            )
            if (titleBelow) title()
        }
    }
}

@Composable
private fun StatusTruthfulnessCard(uiState: LocalMapUiState) {
    val containerColor = when (uiState.connectionState) {
        LocalMapConnectionState.ERROR -> MaterialTheme.colorScheme.errorContainer
        LocalMapConnectionState.STALE,
        LocalMapConnectionState.DISCONNECTED -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("local_map_status_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(stringResource(R.string.local_map_status_detail_title),
                modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Text(
                text = uiState.connectionStateLabel,
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = uiState.acceptanceStatusLabel,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("local_map_acceptance_status")
            )
            Text(
                text = uiState.ageLabel,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("local_map_age_label")
            )
            Text(
                text = uiState.countersLabel,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("local_map_counters_label")
            )
            val liveFrame = uiState.sourceKind == com.weback.robot.protocol.local.LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY &&
                uiState.connectionState == LocalMapConnectionState.STREAMING
            val spokenSummary = stringResource(
                when (uiState.connectionState) {
                    LocalMapConnectionState.DISCONNECTED, LocalMapConnectionState.ERROR -> R.string.local_map_spoken_terminal
                    else -> if (liveFrame) R.string.local_map_spoken_live else R.string.local_map_spoken_not_live
                },
                uiState.accessibilitySummary
            )
            Text(
                text = uiState.accessibilitySummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .testTag("local_map_a11y_summary")
                    .semantics { contentDescription = spokenSummary }
            )
        }
    }
}

@Composable
private fun SyntheticReplayControlsCard(
    uiState: LocalMapUiState,
    onPlayOrResume: () -> Unit,
    onPauseReplay: () -> Unit,
    onRestartReplay: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("local_replay_controls")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(id = R.string.local_replay_controls_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium
            )
            val playLabel = stringResource(if (uiState.replayState == SyntheticReplayPlaybackState.PAUSED) {
                R.string.action_replay_resume
            } else {
                R.string.action_replay_play
            })
            FitRow(listOf(
                MapControl(playLabel, "btn_replay_play", uiState.canPlayOrResume, filled = true, onClick = onPlayOrResume),
                MapControl(stringResource(R.string.action_replay_pause), "btn_replay_pause", uiState.canPauseReplay, onClick = onPauseReplay),
                MapControl(stringResource(R.string.action_replay_restart), "btn_replay_restart", uiState.canRestartReplay, onClick = onRestartReplay)
            ))
        }
    }
}

@Composable
private fun LiveLanControlsCard(
    uiState: LocalMapUiState,
    bilingual: Boolean,
    onTargetHostChanged: (String) -> Unit,
    onToggleTargetConfirmed: (Boolean) -> Unit,
    onStartLiveSession: () -> Unit,
    onReconnectLiveSession: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("local_live_controls_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.map_live_heading, uiState.targetPort),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = stringResource(
                    if (bilingual) R.string.map_live_security_warning_en_disclosure else R.string.map_live_security_warning,
                    uiState.targetPort
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("local_live_security_warning")
            )
            if (bilingual) {
                Text(
                    text = stringResource(R.string.map_live_security_warning, uiState.targetPort),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("vi_card_warning")
                )
            }
            Text(
                text = stringResource(
                    if (bilingual) R.string.map_live_isolation_disclosure_en_disclosure else R.string.map_live_isolation_disclosure
                ),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("local_live_isolation_disclosure")
            )
            if (bilingual) {
                Text(
                    text = stringResource(R.string.map_live_isolation_disclosure),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("vi_card_isolation")
                )
            }
            Text(
                text = stringResource(R.string.local_viewer_cloud_unavailable),
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = uiState.targetHostInput,
                onValueChange = onTargetHostChanged,
                label = { Text(stringResource(R.string.map_live_endpoint_label, uiState.targetPort)) },
                singleLine = true,
                isError = uiState.targetValidationError != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_live_target_ip")
            )
            uiState.targetValidationError?.let { code ->
                Text(
                    text = stringResource(R.string.local_viewer_invalid_target, code),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("local_live_target_error")
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("checkbox_live_confirm")
                    .toggleable(value = uiState.isTargetConfirmed, role = Role.Checkbox,
                        onValueChange = onToggleTargetConfirmed)
            ) {
                Checkbox(
                    checked = uiState.isTargetConfirmed,
                    onCheckedChange = null,
                    modifier = Modifier.padding(12.dp)
                )
                Text(
                    text = stringResource(R.string.map_live_consent_label, uiState.targetPort),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            FitRow(listOf(
                MapControl(stringResource(R.string.action_live_connect), "btn_live_connect", uiState.canConnectLive, filled = true, onClick = onStartLiveSession),
                MapControl(stringResource(R.string.action_live_reconnect), "btn_live_reconnect", uiState.canReconnectLive, filled = true, onClick = onReconnectLiveSession)
            ))
        }
    }
}

@Composable
private fun UnsupportedCapabilitiesCard() {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("local_unsupported_capabilities_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(id = R.string.local_unsupported_section_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = stringResource(id = R.string.local_unsupported_telemetry_row),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("unsupported_telemetry_row")
            )
            Text(
                text = stringResource(id = R.string.local_unsupported_overlay_row),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("unsupported_overlay_row")
            )
            Text(
                text = stringResource(id = R.string.local_unsupported_rooms_row),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("unsupported_rooms_row")
            )
            Text(
                text = stringResource(id = R.string.local_unsupported_firmware_row),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("unsupported_firmware_row")
            )

            FitRow(listOf(
                MapControl(stringResource(R.string.local_unsupported_btn_clean), "btn_local_unsupported_clean", enabled = false) {},
                MapControl(stringResource(R.string.local_unsupported_btn_pause), "btn_local_unsupported_pause", enabled = false) {},
                MapControl(stringResource(R.string.local_unsupported_btn_resume), "btn_local_unsupported_resume", enabled = false) {},
                MapControl(stringResource(R.string.local_unsupported_btn_dock), "btn_local_unsupported_dock", enabled = false) {},
                MapControl(stringResource(R.string.local_unsupported_btn_locate), "btn_local_unsupported_locate", enabled = false) {}
            ))
        }
    }
}

@Composable
private fun SavedSnapshotsCard(
    uiState: LocalMapUiState,
    onSaveSnapshotIdChanged: (String) -> Unit,
    onToggleSaveConsent: (Boolean) -> Unit,
    onSaveCurrentSnapshot: () -> Unit,
    onLoadSavedSnapshot: () -> Unit,
    onDeleteSavedSnapshot: () -> Unit,
    onRefreshSavedSnapshots: () -> Unit,
    onClearImportedSnapshot: () -> Unit
) {
    var snapshotEditor by remember { mutableStateOf(TextFieldValue(uiState.saveSnapshotIdInput)) }
    var pendingLocalText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.saveSnapshotIdInput) {
        val parentText = uiState.saveSnapshotIdInput
        when {
            parentText == snapshotEditor.text -> {
                if (pendingLocalText == parentText) pendingLocalText = null
            }
            pendingLocalText != null -> Unit
            else -> {
                snapshotEditor = TextFieldValue(
                    text = parentText,
                    selection = TextRange(parentText.length)
                )
            }
        }
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("local_saved_snapshots_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "App-Private Offline Snapshots (Opt-In Only)",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Default viewing stays strictly in memory. Saving uses app-private AES-256-GCM encryption only after explicit confirmation.",
                style = MaterialTheme.typography.bodySmall
            )
            if (uiState.safUnavailableNotice.isNotEmpty()) {
                Text(
                    text = uiState.safUnavailableNotice,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("local_saf_unavailable_notice")
                )
            }
            OutlinedTextField(
                value = snapshotEditor,
                onValueChange = { next ->
                    val previousText = snapshotEditor.text
                    snapshotEditor = next
                    if (next.text != previousText) {
                        pendingLocalText = if (next.text == uiState.saveSnapshotIdInput) null else next.text
                    }
                    onSaveSnapshotIdChanged(next.text)
                },
                label = { Text("Snapshot ID (A-Z, a-z, 0-9, _, -)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_saved_snapshot_id")
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("checkbox_save_snapshot_consent")
                    .toggleable(
                        value = uiState.saveConsentChecked,
                        role = Role.Checkbox,
                        onValueChange = onToggleSaveConsent
                    )
            ) {
                Checkbox(
                    checked = uiState.saveConsentChecked,
                    onCheckedChange = null,
                    modifier = Modifier.padding(12.dp)
                )
                Text(
                    text = "Confirm saving current raster encrypted in app-private storage (never auto-saved)",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            FitRow(listOf(
                MapControl("Save Snapshot", "btn_save_snapshot", uiState.canSaveCurrentSnapshot, filled = true, onClick = onSaveCurrentSnapshot),
                MapControl("Load Saved", "btn_load_saved_snapshot", uiState.canLoadOrDeleteSaved, onClick = onLoadSavedSnapshot),
                MapControl("Delete Saved", "btn_delete_saved_snapshot", uiState.canLoadOrDeleteSaved, onClick = onDeleteSavedSnapshot),
                MapControl("Refresh List", "btn_refresh_saved_snapshots", enabled = true, onClick = onRefreshSavedSnapshots)
            ))
            if (uiState.canClearImportedSnapshot) {
                FitRow(listOf(
                    MapControl("Clear Imported View", "btn_clear_imported_snapshot", enabled = true, onClick = onClearImportedSnapshot)
                ))
            }
            if (uiState.storageStatusMessage.isNotEmpty()) {
                Text(
                    text = uiState.storageStatusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("local_saved_snapshot_status")
                )
            }
            if (uiState.savedSnapshots.isNotEmpty()) {
                val summary = uiState.savedSnapshots.joinToString { "${it.snapshotId} (${it.width}x${it.height})" }
                Text(
                    text = "Saved entries: $summary",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("local_saved_snapshots_list")
                )
            }
            if (uiState.corruptSavedIds.isNotEmpty()) {
                Text(
                    text = "Unreadable entries: ${uiState.corruptSavedIds.joinToString()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("local_corrupt_snapshots_list")
                )
            }
        }
    }
}

internal data class MapControl(
    val label: String,
    val tag: String,
    val enabled: Boolean = true,
    val filled: Boolean = false,
    val onClick: () -> Unit
)

@Composable
internal fun FitRow(controls: List<MapControl>) {
    val spacing = 8.dp
    val horizontalPadding = 24.dp
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = MaterialTheme.typography.labelLarge
    val labels = controls.map { it.label }
    val labelWidth = remember(labels, measurer, density, style) {
        val pixels = labels.maxOf { measurer.measure(it, style, softWrap = false).size.width }
        with(density) { pixels.toDp() }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measuredWidth = labelWidth + horizontalPadding * 2
        val padding = with(density) {
            val spare = (constraints.maxWidth - labelWidth.roundToPx())
                .coerceIn(0, horizontalPadding.roundToPx() * 2)
            PaddingValues(start = (spare / 2).toDp(), end = (spare - spare / 2).toDp(),
                top = 8.dp, bottom = 8.dp)
        }
        val maxColumns = minOf(controls.size, LocalControlColumnLimit.current)
        val columns = (maxColumns downTo 1).firstOrNull { count ->
            measuredWidth * count + spacing * (count - 1) <= maxWidth
        } ?: 1
        val minWidth = measuredWidth.coerceAtMost(maxWidth)
        Column(
            modifier = Modifier.fillMaxWidth().testTag("fit_row_columns_$columns"),
            verticalArrangement = Arrangement.spacedBy(spacing)
        ) {
            for (row in controls.chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    for (control in row) {
                        val modifier = Modifier.weight(1f).widthIn(min = minWidth)
                            .heightIn(min = 48.dp).testTag(control.tag)
                        if (control.filled) {
                            Button(onClick = control.onClick, enabled = control.enabled,
                                modifier = modifier, contentPadding = padding) { Text(control.label) }
                        } else {
                            OutlinedButton(onClick = control.onClick, enabled = control.enabled,
                                modifier = modifier, contentPadding = padding) { Text(control.label) }
                        }
                    }
                }
            }
        }
    }
}
