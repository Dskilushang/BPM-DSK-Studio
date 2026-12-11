package com.dskilushang.bpmdskstudio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal enum class WorkspaceModule(val label: String, val description: String, val ready: Boolean) {
    PLAYLIST("PLAYLIST", "Gestion multi-playlists, recherche, tri manuel et import/export JSON.", true),
    LIBRARY("BIBLIOTHÈQUE", "Catalogue audio, recherche titre/artiste/album, tri et réassociation.", true),
    SAMPLES("SAMPLE PLAYER", "9 pads audio indépendants (One Shot / Hold / Loop) mixés dans le Master.", true),
    EQ_FX("EQ / FX", "Égalisation 3 bandes (HI / MID / LOW) et gain des Decks A & B.", true),
    LOOP("LOOP SAMPLER", "Création et déclenchement de boucles rythmiques.", false),
    SAMPLE_EDITOR("SAMPLE EDITOR", "Découpe, ajustement et préparation des échantillons.", false),
    BPM("BPM / OUTILS", "Compteur BPM, synchronisation et beatmatching.", false),
    RECORD("RECORDER", "Enregistrement du mix Master, niveaux et AGC.", false)
}

@Composable
internal fun WorkspaceArea(
    leftModule: WorkspaceModule?,
    rightModule: WorkspaceModule?,
    onLeftModuleChange: (WorkspaceModule?) -> Unit,
    onRightModuleChange: (WorkspaceModule?) -> Unit,
    snapshot: LibrarySnapshot,
    libraryBusy: Boolean,
    samplePads: List<SamplePadConfig>,
    deckAEq: DeckEqState,
    deckBEq: DeckEqState,
    compact: Boolean,
    onSelectPlaylist: (String) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onImportLibraryFiles: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onAddLibraryTrackToActivePlaylist: (LibraryTrack) -> Unit,
    onRemoveLibraryTrack: (String) -> Unit,
    onMovePlaylistTrack: (String, Int) -> Unit,
    onRemovePlaylistTrack: (String) -> Unit,
    onLoadTrackToDeck: (LibraryTrack, Int) -> Unit,
    onRelinkSingleTrack: (LibraryTrack) -> Unit,
    onBatchRelinkMissing: () -> Unit,
    onExportActivePlaylist: () -> Unit,
    onImportPlaylistJson: () -> Unit,
    onLoadSamplePad: (Int) -> Unit,
    onTriggerSamplePad: (Int) -> Unit,
    onReleaseSamplePad: (Int) -> Unit,
    onStopSamplePad: (Int) -> Unit,
    onStopAllSamplePads: () -> Unit,
    onSamplePadVolumeChange: (Int, Float) -> Unit,
    onSamplePadModeChange: (Int, SampleTriggerMode) -> Unit,
    onClearSamplePad: (Int) -> Unit,
    onDeckGainChange: (Int, Float) -> Unit,
    onDeckEqChange: (Int, Int, Float) -> Unit,
    onResetEq: () -> Unit,
    modifier: Modifier = Modifier
) {
    fun reopenSecondPane(current: WorkspaceModule): WorkspaceModule =
        when (current) {
            WorkspaceModule.PLAYLIST -> WorkspaceModule.LIBRARY
            WorkspaceModule.LIBRARY -> WorkspaceModule.SAMPLES
            else -> WorkspaceModule.PLAYLIST
        }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)
    ) {
        if (leftModule != null) {
            WorkspacePane(
                module = leftModule,
                compact = compact,
                canSplit = rightModule == null,
                snapshot = snapshot,
                libraryBusy = libraryBusy,
                samplePads = samplePads,
                deckAEq = deckAEq,
                deckBEq = deckBEq,
                onSelect = { onLeftModuleChange(it) },
                onSplit = { onRightModuleChange(reopenSecondPane(leftModule)) },
                onClose = { onLeftModuleChange(null) },
                onSelectPlaylist = onSelectPlaylist,
                onCreatePlaylist = onCreatePlaylist,
                onRenamePlaylist = onRenamePlaylist,
                onDeletePlaylist = onDeletePlaylist,
                onImportLibraryFiles = onImportLibraryFiles,
                onRefreshLibrary = onRefreshLibrary,
                onAddLibraryTrackToActivePlaylist = onAddLibraryTrackToActivePlaylist,
                onRemoveLibraryTrack = onRemoveLibraryTrack,
                onMovePlaylistTrack = onMovePlaylistTrack,
                onRemovePlaylistTrack = onRemovePlaylistTrack,
                onLoadTrackToDeck = onLoadTrackToDeck,
                onRelinkSingleTrack = onRelinkSingleTrack,
                onBatchRelinkMissing = onBatchRelinkMissing,
                onExportActivePlaylist = onExportActivePlaylist,
                onImportPlaylistJson = onImportPlaylistJson,
                onLoadSamplePad = onLoadSamplePad,
                onTriggerSamplePad = onTriggerSamplePad,
                onReleaseSamplePad = onReleaseSamplePad,
                onStopSamplePad = onStopSamplePad,
                onStopAllSamplePads = onStopAllSamplePads,
                onSamplePadVolumeChange = onSamplePadVolumeChange,
                onSamplePadModeChange = onSamplePadModeChange,
                onClearSamplePad = onClearSamplePad,
                onDeckGainChange = onDeckGainChange,
                onDeckEqChange = onDeckEqChange,
                onResetEq = onResetEq,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
        }
        if (rightModule != null) {
            WorkspacePane(
                module = rightModule,
                compact = compact,
                canSplit = leftModule == null,
                snapshot = snapshot,
                libraryBusy = libraryBusy,
                samplePads = samplePads,
                deckAEq = deckAEq,
                deckBEq = deckBEq,
                onSelect = { onRightModuleChange(it) },
                onSplit = { onLeftModuleChange(reopenSecondPane(rightModule)) },
                onClose = { onRightModuleChange(null) },
                onSelectPlaylist = onSelectPlaylist,
                onCreatePlaylist = onCreatePlaylist,
                onRenamePlaylist = onRenamePlaylist,
                onDeletePlaylist = onDeletePlaylist,
                onImportLibraryFiles = onImportLibraryFiles,
                onRefreshLibrary = onRefreshLibrary,
                onAddLibraryTrackToActivePlaylist = onAddLibraryTrackToActivePlaylist,
                onRemoveLibraryTrack = onRemoveLibraryTrack,
                onMovePlaylistTrack = onMovePlaylistTrack,
                onRemovePlaylistTrack = onRemovePlaylistTrack,
                onLoadTrackToDeck = onLoadTrackToDeck,
                onRelinkSingleTrack = onRelinkSingleTrack,
                onBatchRelinkMissing = onBatchRelinkMissing,
                onExportActivePlaylist = onExportActivePlaylist,
                onImportPlaylistJson = onImportPlaylistJson,
                onLoadSamplePad = onLoadSamplePad,
                onTriggerSamplePad = onTriggerSamplePad,
                onReleaseSamplePad = onReleaseSamplePad,
                onStopSamplePad = onStopSamplePad,
                onStopAllSamplePads = onStopAllSamplePads,
                onSamplePadVolumeChange = onSamplePadVolumeChange,
                onSamplePadModeChange = onSamplePadModeChange,
                onClearSamplePad = onClearSamplePad,
                onDeckGainChange = onDeckGainChange,
                onDeckEqChange = onDeckEqChange,
                onResetEq = onResetEq,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
        }
        if (leftModule == null && rightModule == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(9.dp))
                    .background(PanelSurface)
                    .border(1.dp, PanelBorder, RoundedCornerShape(9.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "ESPACE MODULAIRE FERMÉ — OUVRIR UN MODULE",
                    color = DeckAAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (compact) 9.sp else 11.sp
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    MiniPillButton("PLAYLIST + BIBLIOTHÈQUE", active = true, accent = DeckAAccent, height = 24.dp, onClick = {
                        onLeftModuleChange(WorkspaceModule.PLAYLIST)
                        onRightModuleChange(WorkspaceModule.LIBRARY)
                    })
                    MiniPillButton("SAMPLE PLAYER 9 PADS", active = true, accent = SuccessAccent, height = 24.dp, onClick = {
                        onLeftModuleChange(WorkspaceModule.PLAYLIST)
                        onRightModuleChange(WorkspaceModule.SAMPLES)
                    })
                    MiniPillButton("EQ / FX", active = false, accent = DeckBAccent, height = 24.dp, onClick = {
                        onLeftModuleChange(WorkspaceModule.EQ_FX)
                    })
                }
            }
        }
    }
}

@Composable
private fun WorkspacePane(
    module: WorkspaceModule,
    compact: Boolean,
    canSplit: Boolean,
    snapshot: LibrarySnapshot,
    libraryBusy: Boolean,
    samplePads: List<SamplePadConfig>,
    deckAEq: DeckEqState,
    deckBEq: DeckEqState,
    onSelect: (WorkspaceModule) -> Unit,
    onSplit: () -> Unit,
    onClose: () -> Unit,
    onSelectPlaylist: (String) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onImportLibraryFiles: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onAddLibraryTrackToActivePlaylist: (LibraryTrack) -> Unit,
    onRemoveLibraryTrack: (String) -> Unit,
    onMovePlaylistTrack: (String, Int) -> Unit,
    onRemovePlaylistTrack: (String) -> Unit,
    onLoadTrackToDeck: (LibraryTrack, Int) -> Unit,
    onRelinkSingleTrack: (LibraryTrack) -> Unit,
    onBatchRelinkMissing: () -> Unit,
    onExportActivePlaylist: () -> Unit,
    onImportPlaylistJson: () -> Unit,
    onLoadSamplePad: (Int) -> Unit,
    onTriggerSamplePad: (Int) -> Unit,
    onReleaseSamplePad: (Int) -> Unit,
    onStopSamplePad: (Int) -> Unit,
    onStopAllSamplePads: () -> Unit,
    onSamplePadVolumeChange: (Int, Float) -> Unit,
    onSamplePadModeChange: (Int, SampleTriggerMode) -> Unit,
    onClearSamplePad: (Int) -> Unit,
    onDeckGainChange: (Int, Float) -> Unit,
    onDeckEqChange: (Int, Int, Float) -> Unit,
    onResetEq: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val activePlaylist = snapshot.activePlaylist()
    val activeTracks = snapshot.tracksForPlaylist(activePlaylist.id)
    val activeSampleCount = samplePads.count { it.playing }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(PanelSurface)
            .border(1.dp, PanelBorder, RoundedCornerShape(9.dp))
            .padding(horizontal = if (compact) 6.dp else 9.dp, vertical = if (compact) 4.dp else 6.dp)
    ) {
        // Compact custom pane header
        Row(
            modifier = Modifier.fillMaxWidth().height(if (compact) 21.dp else 25.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box {
                Row(
                    modifier = Modifier
                        .height(if (compact) 19.dp else 23.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(PanelElevated)
                        .border(1.dp, PanelBorder, RoundedCornerShape(5.dp))
                        .clickable { menuExpanded = true }
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "${module.label} ▾",
                        color = when (module) {
                            WorkspaceModule.LIBRARY -> DeckBAccent
                            WorkspaceModule.SAMPLES -> SuccessAccent
                            else -> DeckAAccent
                        },
                        fontSize = if (compact) 8.sp else 10.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                    when (module) {
                        WorkspaceModule.PLAYLIST -> Text("(${activeTracks.size})", color = Color(0xFF9FB0C2), fontSize = if (compact) 8.sp else 9.sp)
                        WorkspaceModule.LIBRARY -> Text("(${snapshot.library.size})", color = Color(0xFF9FB0C2), fontSize = if (compact) 8.sp else 9.sp)
                        WorkspaceModule.SAMPLES -> Text(
                            if (activeSampleCount > 0) "($activeSampleCount ▶)" else "(${samplePads.count { it.hasAssignedSample }}/9)",
                            color = if (activeSampleCount > 0) SuccessAccent else Color(0xFF9FB0C2),
                            fontSize = if (compact) 8.sp else 9.sp,
                            fontWeight = if (activeSampleCount > 0) FontWeight.Bold else FontWeight.Normal
                        )
                        else -> Unit
                    }
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(PanelElevated)
                ) {
                    WorkspaceModule.values().forEach { item ->
                        DropdownMenuItem(
                            text = {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        item.label,
                                        color = if (item == module) DeckAAccent else Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = if (item == module) FontWeight.Bold else FontWeight.Normal
                                    )
                                    if (!item.ready) {
                                        Text("BIENTÔT", color = Color(0xFF7D8FA3), fontSize = 8.sp)
                                    }
                                }
                            },
                            onClick = {
                                onSelect(item)
                                menuExpanded = false
                            }
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (module == WorkspaceModule.SAMPLES) {
                    MiniPillButton(
                        label = if (activeSampleCount > 0) "STOP ALL ($activeSampleCount)" else "STOP ALL",
                        active = activeSampleCount > 0,
                        accent = DangerAccent,
                        height = 18.dp,
                        onClick = onStopAllSamplePads
                    )
                }
                if (module == WorkspaceModule.EQ_FX) {
                    MiniPillButton("0dB", active = false, accent = Color(0xFFB8C5D4), height = 18.dp, onClick = onResetEq)
                }
                if (canSplit) {
                    MiniPillButton("+ 2E", active = true, accent = DeckBAccent, height = 18.dp, onClick = onSplit)
                }
                Box(
                    modifier = Modifier
                        .size(if (compact) 19.dp else 22.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(DangerAccent.copy(alpha = 0.14f))
                        .border(1.dp, DangerAccent.copy(alpha = 0.45f), RoundedCornerShape(5.dp))
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Text("×", color = DangerAccent, fontSize = 11.sp, fontWeight = FontWeight.Black)
                }
            }
        }

        Spacer(Modifier.height(3.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(PanelBorder))
        Spacer(Modifier.height(3.dp))

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (module) {
                WorkspaceModule.LIBRARY -> LibraryWorkspaceContent(
                    tracks = snapshot.library,
                    busy = libraryBusy,
                    compact = compact,
                    onImportFiles = onImportLibraryFiles,
                    onRefresh = onRefreshLibrary,
                    onLoadTrack = onLoadTrackToDeck,
                    onAddToPlaylist = onAddLibraryTrackToActivePlaylist,
                    onRelinkTrack = onRelinkSingleTrack,
                    onBatchRelink = onBatchRelinkMissing,
                    onRemoveTrack = onRemoveLibraryTrack
                )
                WorkspaceModule.PLAYLIST -> PlaylistWorkspaceContent(
                    snapshot = snapshot,
                    activePlaylist = activePlaylist,
                    tracks = activeTracks,
                    compact = compact,
                    onSelectPlaylist = onSelectPlaylist,
                    onCreatePlaylist = onCreatePlaylist,
                    onRenamePlaylist = onRenamePlaylist,
                    onDeletePlaylist = onDeletePlaylist,
                    onMoveTrack = onMovePlaylistTrack,
                    onLoadTrack = onLoadTrackToDeck,
                    onRemoveTrack = onRemovePlaylistTrack,
                    onRelinkTrack = onRelinkSingleTrack,
                    onBatchRelink = onBatchRelinkMissing,
                    onExportPlaylist = onExportActivePlaylist,
                    onImportPlaylist = onImportPlaylistJson
                )
                WorkspaceModule.SAMPLES -> SamplePlayerWorkspaceContent(
                    pads = samplePads,
                    compact = compact,
                    onLoadPad = onLoadSamplePad,
                    onTriggerPad = onTriggerSamplePad,
                    onReleasePad = onReleaseSamplePad,
                    onStopPad = onStopSamplePad,
                    onVolumeChange = onSamplePadVolumeChange,
                    onModeChange = onSamplePadModeChange,
                    onClearPad = onClearSamplePad
                )
                WorkspaceModule.EQ_FX -> Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center
                ) {
                    MixerEqMatrix(
                        deckAEq = deckAEq,
                        deckBEq = deckBEq,
                        compact = compact,
                        onDeckGainChange = onDeckGainChange,
                        onDeckEqChange = onDeckEqChange,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                else -> ModuleRoadmapCard(module = module, compact = compact)
            }
        }
    }
}

@Composable
private fun LibraryWorkspaceContent(
    tracks: List<LibraryTrack>,
    busy: Boolean,
    compact: Boolean,
    onImportFiles: () -> Unit,
    onRefresh: () -> Unit,
    onLoadTrack: (LibraryTrack, Int) -> Unit,
    onAddToPlaylist: (LibraryTrack) -> Unit,
    onRelinkTrack: (LibraryTrack) -> Unit,
    onBatchRelink: () -> Unit,
    onRemoveTrack: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var sortField by remember { mutableStateOf(LibrarySortField.TITLE) }
    var sortAsc by remember { mutableStateOf(true) }

    val filtered = remember(tracks, searchQuery, sortField, sortAsc) {
        LibraryQueryEngine.filterAndSort(tracks, searchQuery, sortField, sortAsc)
    }
    val hasMissing = remember(tracks) { tracks.any { !it.available } }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        // Library Toolbar: Search + Sort + Import + Refresh
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            CompactSearchInput(
                value = searchQuery,
                placeholder = "Titre, artiste, album…",
                onValueChange = { searchQuery = it },
                modifier = Modifier.weight(1f).height(if (compact) 20.dp else 24.dp)
            )
            MiniPillButton(
                label = "${sortField.label}${if (sortAsc) "↑" else "↓"}",
                active = false,
                accent = DeckBAccent,
                height = if (compact) 20.dp else 24.dp,
                onClick = { sortField = sortField.next() }
            )
            MiniPillButton(
                label = if (sortAsc) "A-Z" else "Z-A",
                active = !sortAsc,
                accent = Color(0xFFB8C5D4),
                height = if (compact) 20.dp else 24.dp,
                onClick = { sortAsc = !sortAsc }
            )
            MiniPillButton(
                label = "+ AJOUT",
                active = true,
                accent = DeckBAccent,
                height = if (compact) 20.dp else 24.dp,
                onClick = onImportFiles
            )
            if (hasMissing) {
                MiniPillButton(
                    label = "LIER",
                    active = true,
                    accent = DangerAccent,
                    height = if (compact) 20.dp else 24.dp,
                    onClick = onBatchRelink
                )
            }
            MiniPillButton(
                label = if (busy) "…" else "↻",
                active = busy,
                accent = DeckAAccent,
                height = if (compact) 20.dp else 24.dp,
                onClick = { if (!busy) onRefresh() }
            )
        }

        if (filtered.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    if (tracks.isEmpty()) "Appuyez sur + AJOUT pour indexer vos fichiers audio Android."
                    else "Aucun morceau ne correspond à \"$searchQuery\".",
                    color = Color(0xFF8FA0B2),
                    fontSize = if (compact) 8.sp else 10.sp
                )
            }
        } else {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                filtered.forEachIndexed { idx, track ->
                    LibraryTrackRow(
                        track = track,
                        even = idx % 2 == 0,
                        compact = compact,
                        trailingActions = {
                            if (track.available) {
                                RowActionBtn("A", true, DeckAAccent, compact) { onLoadTrack(track, 0) }
                                RowActionBtn("B", true, DeckBAccent, compact) { onLoadTrack(track, 1) }
                                RowActionBtn("+", true, SuccessAccent, compact) { onAddToPlaylist(track) }
                            } else {
                                MiniPillButton("LIER", true, DangerAccent, height = if (compact) 19.dp else 22.dp) {
                                    onRelinkTrack(track)
                                }
                            }
                            RowActionBtn("×", true, DangerAccent, compact) { onRemoveTrack(track.uri) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistWorkspaceContent(
    snapshot: LibrarySnapshot,
    activePlaylist: PlaylistCollection,
    tracks: List<LibraryTrack>,
    compact: Boolean,
    onSelectPlaylist: (String) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onMoveTrack: (String, Int) -> Unit,
    onLoadTrack: (LibraryTrack, Int) -> Unit,
    onRemoveTrack: (String) -> Unit,
    onRelinkTrack: (LibraryTrack) -> Unit,
    onBatchRelink: () -> Unit,
    onExportPlaylist: () -> Unit,
    onImportPlaylist: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var playlistMenuOpen by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showManageDialog by remember { mutableStateOf(false) }
    var dialogNameInput by remember { mutableStateOf("") }

    val filtered = remember(tracks, searchQuery) {
        LibraryQueryEngine.filterTracks(tracks, searchQuery)
    }
    val hasMissing = remember(tracks) { tracks.any { !it.available } }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        // Multi-Playlist Toolbar: Selector + New + Edit + Search + Import/Export JSON
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box {
                Row(
                    modifier = Modifier
                        .height(if (compact) 20.dp else 24.dp)
                        .widthIn(max = if (compact) 104.dp else 150.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(PanelElevated)
                        .border(1.dp, DeckAAccent.copy(alpha = 0.5f), RoundedCornerShape(5.dp))
                        .clickable { playlistMenuOpen = true }
                        .padding(horizontal = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${activePlaylist.name} ▾",
                        color = DeckAAccent,
                        fontSize = if (compact) 7.sp else 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                DropdownMenu(
                    expanded = playlistMenuOpen,
                    onDismissRequest = { playlistMenuOpen = false },
                    modifier = Modifier.background(PanelElevated)
                ) {
                    snapshot.playlists.forEach { pl ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "${pl.name} (${pl.trackUris.size})",
                                    color = if (pl.id == activePlaylist.id) DeckAAccent else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = if (pl.id == activePlaylist.id) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                onSelectPlaylist(pl.id)
                                playlistMenuOpen = false
                            }
                        )
                    }
                }
            }
            MiniPillButton("+", false, SuccessAccent, height = if (compact) 20.dp else 24.dp) {
                dialogNameInput = ""
                showCreateDialog = true
            }
            MiniPillButton("✎", false, Color(0xFFB8C5D4), height = if (compact) 20.dp else 24.dp) {
                dialogNameInput = activePlaylist.name
                showManageDialog = true
            }
            CompactSearchInput(
                value = searchQuery,
                placeholder = "Filtrer…",
                onValueChange = { searchQuery = it },
                modifier = Modifier.weight(1f).height(if (compact) 20.dp else 24.dp)
            )
            MiniPillButton("IMP", false, DeckBAccent, height = if (compact) 20.dp else 24.dp, onClick = onImportPlaylist)
            MiniPillButton("EXP", false, DeckAAccent, height = if (compact) 20.dp else 24.dp, onClick = onExportPlaylist)
            if (hasMissing) {
                MiniPillButton("LIER", true, DangerAccent, height = if (compact) 20.dp else 24.dp, onClick = onBatchRelink)
            }
        }

        if (filtered.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    if (tracks.isEmpty()) "Playlist vide · Ajoutez des titres depuis la Bibliothèque ou LOAD."
                    else "Aucun titre trouvé dans \"${activePlaylist.name}\".",
                    color = Color(0xFF8FA0B2),
                    fontSize = if (compact) 8.sp else 10.sp
                )
            }
        } else {
            val reorderEnabled = searchQuery.isBlank()
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                filtered.forEachIndexed { idx, track ->
                    LibraryTrackRow(
                        track = track,
                        indexPrefix = "${idx + 1}. ",
                        even = idx % 2 == 0,
                        compact = compact,
                        trailingActions = {
                            if (reorderEnabled) {
                                RowActionBtn("↑", idx > 0, Color(0xFFD5E1EC), compact) { onMoveTrack(track.uri, -1) }
                                RowActionBtn("↓", idx < filtered.lastIndex, Color(0xFFD5E1EC), compact) { onMoveTrack(track.uri, 1) }
                            }
                            if (track.available) {
                                RowActionBtn("A", true, DeckAAccent, compact) { onLoadTrack(track, 0) }
                                RowActionBtn("B", true, DeckBAccent, compact) { onLoadTrack(track, 1) }
                            } else {
                                MiniPillButton("LIER", true, DangerAccent, height = if (compact) 19.dp else 22.dp) {
                                    onRelinkTrack(track)
                                }
                            }
                            RowActionBtn("×", true, DangerAccent, compact) { onRemoveTrack(track.uri) }
                        }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("NOUVELLE PLAYLIST") },
            text = {
                OutlinedTextField(
                    value = dialogNameInput,
                    onValueChange = { dialogNameInput = it },
                    singleLine = true,
                    label = { Text("Nom de la playlist") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onCreatePlaylist(dialogNameInput)
                    showCreateDialog = false
                }) { Text("CRÉER") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("ANNULER") }
            },
            containerColor = PanelSurface,
            titleContentColor = DeckAAccent,
            textContentColor = Color.White
        )
    }

    if (showManageDialog) {
        AlertDialog(
            onDismissRequest = { showManageDialog = false },
            title = { Text("GÉRER LA PLAYLIST") },
            text = {
                OutlinedTextField(
                    value = dialogNameInput,
                    onValueChange = { dialogNameInput = it },
                    singleLine = true,
                    label = { Text("Renommer la playlist") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenamePlaylist(activePlaylist.id, dialogNameInput)
                    showManageDialog = false
                }) { Text("ENREGISTRER") }
            },
            dismissButton = {
                Row {
                    if (snapshot.playlists.size > 1) {
                        TextButton(onClick = {
                            onDeletePlaylist(activePlaylist.id)
                            showManageDialog = false
                        }) { Text("SUPPRIMER", color = DangerAccent) }
                    }
                    TextButton(onClick = { showManageDialog = false }) { Text("FERMER") }
                }
            },
            containerColor = PanelSurface,
            titleContentColor = DeckAAccent,
            textContentColor = Color.White
        )
    }
}

@Composable
private fun LibraryTrackRow(
    track: LibraryTrack,
    even: Boolean,
    compact: Boolean,
    indexPrefix: String = "",
    trailingActions: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(5.dp))
            .background(if (!track.available) Color(0xFF281A1E) else if (even) PanelElevated else Color(0xFF19202A))
            .border(
                width = if (!track.available) 1.dp else 0.dp,
                color = if (!track.available) DangerAccent.copy(alpha = 0.45f) else Color.Transparent,
                shape = RoundedCornerShape(5.dp)
            )
            .padding(horizontal = 5.dp, vertical = if (compact) 2.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "$indexPrefix${track.title}",
                    color = if (track.available) Color.White else Color(0xFFFFB4B4),
                    fontSize = if (compact) 8.sp else 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!track.available) {
                    Text(
                        "INDISPONIBLE",
                        color = DangerAccent,
                        fontSize = 6.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
            val metaLine = buildString {
                append(track.displayArtist())
                append(" · ")
                append(track.displayAlbum())
                append(" · ")
                append(DjConsoleMath.formatOptionalDuration(track.durationSeconds))
                append(" · BPM ")
                append(DjConsoleMath.formatOptionalBpm(track.bpm))
                append(" · ")
                append(track.displayFormat())
            }
            Text(
                metaLine,
                color = Color(0xFF8FA0B2),
                fontSize = if (compact) 6.sp else 8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        trailingActions()
    }
}

@Composable
private fun CompactSearchInput(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0xFF0A0E14))
            .border(1.dp, PanelBorder, RoundedCornerShape(5.dp))
            .padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(placeholder, color = Color(0xFF607082), fontSize = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                cursorBrush = SolidColor(DeckAAccent),
                textStyle = TextStyle(color = Color.White, fontSize = 9.sp),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            Text(
                "×",
                color = Color(0xFF9FB0C2),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onValueChange("") }.padding(start = 3.dp)
            )
        }
    }
}

@Composable
private fun RowActionBtn(
    label: String,
    enabled: Boolean,
    accent: Color,
    compact: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(width = if (compact) 19.dp else 23.dp, height = if (compact) 19.dp else 22.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (enabled) accent.copy(alpha = 0.16f) else Color(0xFF1B222C))
            .border(1.dp, if (enabled) accent.copy(alpha = 0.45f) else Color(0xFF28313D), RoundedCornerShape(4.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (enabled) accent else Color(0xFF536172),
            fontSize = if (compact) 8.sp else 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SamplePlayerWorkspaceContent(
    pads: List<SamplePadConfig>,
    compact: Boolean,
    onLoadPad: (Int) -> Unit,
    onTriggerPad: (Int) -> Unit,
    onReleasePad: (Int) -> Unit,
    onStopPad: (Int) -> Unit,
    onVolumeChange: (Int, Float) -> Unit,
    onModeChange: (Int, SampleTriggerMode) -> Unit,
    onClearPad: (Int) -> Unit
) {
    val normalized = remember(pads) { SamplePadJsonCodec.normalize(pads) }
    var selectedPadIndex by remember { mutableIntStateOf(0) }
    val selected = normalized[selectedPadIndex.coerceIn(0, SamplePadEngineMath.PAD_COUNT - 1)]

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)
    ) {
        // Selected Pad Control Strip: Pad ID, Mode (1-SH/HOLD/LOOP), Individual Volume, LOAD, PLAY, STOP, CLR
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(5.dp))
                .background(PanelElevated)
                .border(1.dp, PanelBorder, RoundedCornerShape(5.dp))
                .padding(horizontal = 5.dp, vertical = if (compact) 2.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                "P${selected.padIndex + 1}",
                color = if (selected.playing) SuccessAccent else DeckAAccent,
                fontSize = if (compact) 8.sp else 10.sp,
                fontWeight = FontWeight.Black
            )
            MiniPillButton(
                label = selected.triggerMode.shortLabel,
                active = true,
                accent = when (selected.triggerMode) {
                    SampleTriggerMode.ONE_SHOT -> DeckAAccent
                    SampleTriggerMode.HOLD -> DeckBAccent
                    SampleTriggerMode.LOOP -> SuccessAccent
                },
                height = if (compact) 18.dp else 22.dp,
                onClick = { onModeChange(selected.padIndex, selected.triggerMode.next()) }
            )
            Text(
                "VOL",
                color = Color(0xFF8FA0B2),
                fontSize = if (compact) 6.sp else 8.sp,
                fontWeight = FontWeight.Bold
            )
            DjHorizontalSlider(
                value = selected.volume,
                valueRange = 0f..1f,
                accent = if (selected.playing) SuccessAccent else DeckBAccent,
                resetValue = SamplePadEngineMath.DEFAULT_PAD_VOLUME,
                onValueChange = { onVolumeChange(selected.padIndex, it) },
                modifier = Modifier.weight(1f).height(if (compact) 16.dp else 20.dp)
            )
            Text(
                "${(selected.volume * 100f).roundToInt()}%",
                color = Color(0xFFD5E1EC),
                fontSize = if (compact) 7.sp else 8.sp,
                fontWeight = FontWeight.Bold
            )
            MiniPillButton(
                label = "LOAD",
                active = false,
                accent = DeckAAccent,
                height = if (compact) 18.dp else 22.dp,
                onClick = { onLoadPad(selected.padIndex) }
            )
            Box(
                modifier = Modifier
                    .height(if (compact) 18.dp else 22.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (selected.hasAssignedSample && selected.available) SuccessAccent.copy(alpha = 0.22f) else Color(0xFF212B37))
                    .border(
                        1.dp,
                        if (selected.hasAssignedSample && selected.available) SuccessAccent else PanelBorder,
                        RoundedCornerShape(5.dp)
                    )
                    .pointerInput(selected.padIndex, selected.triggerMode, selected.hasAssignedSample, selected.available) {
                        detectTapGestures(
                            onPress = {
                                if (selected.hasAssignedSample && selected.available) {
                                    onTriggerPad(selected.padIndex)
                                    tryAwaitRelease()
                                    if (selected.triggerMode == SampleTriggerMode.HOLD) {
                                        onReleasePad(selected.padIndex)
                                    }
                                }
                            }
                        )
                    }
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (selected.triggerMode == SampleTriggerMode.HOLD) "HOLD" else "PLAY",
                    color = if (selected.hasAssignedSample && selected.available) SuccessAccent else Color(0xFF5A6878),
                    fontSize = 7.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1
                )
            }
            MiniPillButton(
                label = "STOP",
                active = selected.playing,
                accent = DangerAccent,
                height = if (compact) 18.dp else 22.dp,
                onClick = { onStopPad(selected.padIndex) }
            )
            if (selected.hasAssignedSample) {
                MiniPillButton(
                    label = "×",
                    active = false,
                    accent = Color(0xFF9FB0C2),
                    height = if (compact) 18.dp else 22.dp,
                    onClick = { onClearPad(selected.padIndex) }
                )
            }
        }

        // 3 x 3 Independent Pad Grid (Pad 1 to Pad 9)
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)
        ) {
            for (row in 0 until 3) {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)
                ) {
                    for (col in 0 until 3) {
                        val pad = normalized[row * 3 + col]
                        SamplePadTile(
                            pad = pad,
                            selected = pad.padIndex == selectedPadIndex,
                            compact = compact,
                            onSelect = { selectedPadIndex = pad.padIndex },
                            onLoad = {
                                selectedPadIndex = pad.padIndex
                                onLoadPad(pad.padIndex)
                            },
                            onTrigger = {
                                selectedPadIndex = pad.padIndex
                                onTriggerPad(pad.padIndex)
                            },
                            onRelease = { onReleasePad(pad.padIndex) },
                            onStop = {
                                selectedPadIndex = pad.padIndex
                                onStopPad(pad.padIndex)
                            },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SamplePadTile(
    pad: SamplePadConfig,
    selected: Boolean,
    compact: Boolean,
    onSelect: () -> Unit,
    onLoad: () -> Unit,
    onTrigger: () -> Unit,
    onRelease: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val latestPad by rememberUpdatedState(pad)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnLoad by rememberUpdatedState(onLoad)
    val latestOnTrigger by rememberUpdatedState(onTrigger)
    val latestOnRelease by rememberUpdatedState(onRelease)

    val visual = pad.visualState()
    val bgColor = when (visual) {
        SamplePadVisualState.PLAYING -> Color(0xFF153827)
        SamplePadVisualState.READY -> Color(0xFF182834)
        SamplePadVisualState.UNAVAILABLE -> Color(0xFF2E171C)
        SamplePadVisualState.LOADING -> Color(0xFF2B2415)
        SamplePadVisualState.EMPTY -> Color(0xFF121820)
    }
    val borderColor = when {
        visual == SamplePadVisualState.PLAYING -> SuccessAccent
        visual == SamplePadVisualState.UNAVAILABLE -> DangerAccent
        selected -> DeckAAccent
        visual == SamplePadVisualState.READY -> DeckBAccent.copy(alpha = 0.65f)
        visual == SamplePadVisualState.LOADING -> DeckAAccent.copy(alpha = 0.7f)
        else -> PanelBorder
    }
    val titleColor = when (visual) {
        SamplePadVisualState.PLAYING -> SuccessAccent
        SamplePadVisualState.UNAVAILABLE -> Color(0xFFFFB4B4)
        SamplePadVisualState.READY -> Color.White
        SamplePadVisualState.LOADING -> DeckAAccent
        SamplePadVisualState.EMPTY -> Color(0xFF6B7B8C)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .border(if (selected || visual == SamplePadVisualState.PLAYING) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(6.dp))
            .pointerInput(pad.padIndex) {
                detectTapGestures(
                    onPress = {
                        val current = latestPad
                        latestOnSelect()
                        if (!current.hasAssignedSample || !current.available) {
                            val released = tryAwaitRelease()
                            if (released) latestOnLoad()
                        } else if (!current.loading) {
                            latestOnTrigger()
                            tryAwaitRelease()
                            if (current.triggerMode == SampleTriggerMode.HOLD) {
                                latestOnRelease()
                            }
                        }
                    }
                )
            }
            .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = if (compact) 2.dp else 4.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Row: Pad index + status dot + mode badge + inline LD & STOP actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        if (visual == SamplePadVisualState.PLAYING) "▶P${pad.padIndex + 1}" else "P${pad.padIndex + 1}",
                        color = when (visual) {
                            SamplePadVisualState.PLAYING -> SuccessAccent
                            SamplePadVisualState.UNAVAILABLE -> DangerAccent
                            SamplePadVisualState.READY -> DeckBAccent
                            else -> Color(0xFF7D8FA3)
                        },
                        fontSize = if (compact) 7.sp else 9.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                    if (pad.hasAssignedSample) {
                        Text(
                            pad.triggerMode.shortLabel,
                            color = Color(0xFF9FB0C2),
                            fontSize = if (compact) 6.sp else 7.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(DeckAAccent.copy(alpha = 0.16f))
                            .border(1.dp, DeckAAccent.copy(alpha = 0.45f), RoundedCornerShape(3.dp))
                            .clickable(onClick = onLoad)
                            .padding(horizontal = 3.dp, vertical = 1.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("LD", color = DeckAAccent, fontSize = if (compact) 6.sp else 7.sp, fontWeight = FontWeight.Black)
                    }
                    if (pad.playing || pad.hasAssignedSample) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (pad.playing) DangerAccent.copy(alpha = 0.3f) else Color(0xFF1F2732))
                                .border(1.dp, if (pad.playing) DangerAccent else PanelBorder, RoundedCornerShape(3.dp))
                                .clickable(enabled = pad.playing, onClick = onStop)
                                .padding(horizontal = 3.dp, vertical = 1.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "■",
                                color = if (pad.playing) DangerAccent else Color(0xFF536172),
                                fontSize = if (compact) 6.sp else 7.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
            }

            // Bottom Row: Sample Name + Volume % or Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    when (visual) {
                        SamplePadVisualState.LOADING -> "Chargement…"
                        SamplePadVisualState.UNAVAILABLE -> "INDISP. · ${pad.displayName()}"
                        SamplePadVisualState.EMPTY -> "Appuyer · LOAD"
                        else -> pad.displayName()
                    },
                    color = titleColor,
                    fontSize = if (compact) 7.sp else 9.sp,
                    fontWeight = if (visual == SamplePadVisualState.READY || visual == SamplePadVisualState.PLAYING) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (pad.hasAssignedSample && pad.available) {
                    Text(
                        "${(pad.volume * 100f).roundToInt()}%",
                        color = Color(0xFF8FA0B2),
                        fontSize = if (compact) 6.sp else 7.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ModuleRoadmapCard(module: WorkspaceModule, compact: Boolean) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            module.label,
            color = Color.White,
            fontSize = if (compact) 10.sp else 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            module.description,
            color = Color(0xFF9FB0C2),
            fontSize = if (compact) 8.sp else 10.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(DeckAAccent.copy(alpha = 0.14f))
                .border(1.dp, DeckAAccent.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                "PROCHAINE PRIORITÉ · SANS COMMANDES FACTICES",
                color = DeckAAccent,
                fontSize = 7.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
