package com.dskilushang.bpmdskstudio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class WorkspaceModule(val label: String, val description: String, val ready: Boolean) {
    PLAYLIST("PLAYLIST", "Gestion multi-playlists, recherche, tri manuel et import/export JSON.", true),
    LIBRARY("BIBLIOTHÈQUE", "Catalogue audio, recherche titre/artiste/album, tri et réassociation.", true),
    EQ_FX("EQ / FX", "Égalisation 3 bandes (HI / MID / LOW) et gain des Decks A & B.", true),
    SAMPLES("SAMPLE PLAYER", "9 pads indépendants avec déclenchement audio et volume.", false),
    LOOP("LOOP SAMPLER", "Création et déclenchement de boucles rythmiques.", false),
    SAMPLE_EDITOR("SAMPLE EDITOR", "Découpe, ajustement et préparation des échantillons.", false),
    BPM("BPM / OUTILS", "Compteur BPM, synchronisation et beatmatching.", false),
    RECORD("RECORDER", "Enregistrement du mix Master, niveaux et AGC.", false)
}

@Composable
internal fun WorkspaceArea(
    snapshot: LibrarySnapshot,
    libraryBusy: Boolean,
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
    onDeckGainChange: (Int, Float) -> Unit,
    onDeckEqChange: (Int, Int, Float) -> Unit,
    onResetEq: () -> Unit,
    modifier: Modifier = Modifier
) {
    var leftModule by remember { mutableStateOf<WorkspaceModule?>(WorkspaceModule.PLAYLIST) }
    var rightModule by remember { mutableStateOf<WorkspaceModule?>(WorkspaceModule.LIBRARY) }

    fun reopenSecondPane(current: WorkspaceModule): WorkspaceModule =
        when (current) {
            WorkspaceModule.PLAYLIST -> WorkspaceModule.LIBRARY
            else -> WorkspaceModule.PLAYLIST
        }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)
    ) {
        if (leftModule != null) {
            WorkspacePane(
                module = leftModule!!,
                compact = compact,
                canSplit = rightModule == null,
                snapshot = snapshot,
                libraryBusy = libraryBusy,
                deckAEq = deckAEq,
                deckBEq = deckBEq,
                onSelect = { leftModule = it },
                onSplit = { rightModule = reopenSecondPane(leftModule!!) },
                onClose = { leftModule = null },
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
                onDeckGainChange = onDeckGainChange,
                onDeckEqChange = onDeckEqChange,
                onResetEq = onResetEq,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
        }
        if (rightModule != null) {
            WorkspacePane(
                module = rightModule!!,
                compact = compact,
                canSplit = leftModule == null,
                snapshot = snapshot,
                libraryBusy = libraryBusy,
                deckAEq = deckAEq,
                deckBEq = deckBEq,
                onSelect = { rightModule = it },
                onSplit = { leftModule = reopenSecondPane(rightModule!!) },
                onClose = { rightModule = null },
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
                        leftModule = WorkspaceModule.PLAYLIST
                        rightModule = WorkspaceModule.LIBRARY
                    })
                    MiniPillButton("BIBLIOTHÈQUE", active = false, accent = DeckBAccent, height = 24.dp, onClick = {
                        leftModule = WorkspaceModule.LIBRARY
                    })
                    MiniPillButton("EQ / FX", active = false, accent = DeckBAccent, height = 24.dp, onClick = {
                        leftModule = WorkspaceModule.EQ_FX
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
    onDeckGainChange: (Int, Float) -> Unit,
    onDeckEqChange: (Int, Int, Float) -> Unit,
    onResetEq: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val activePlaylist = snapshot.activePlaylist()
    val activeTracks = snapshot.tracksForPlaylist(activePlaylist.id)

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
                        color = if (module == WorkspaceModule.LIBRARY) DeckBAccent else DeckAAccent,
                        fontSize = if (compact) 8.sp else 10.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                    when (module) {
                        WorkspaceModule.PLAYLIST -> Text("(${activeTracks.size})", color = Color(0xFF9FB0C2), fontSize = if (compact) 8.sp else 9.sp)
                        WorkspaceModule.LIBRARY -> Text("(${snapshot.library.size})", color = Color(0xFF9FB0C2), fontSize = if (compact) 8.sp else 9.sp)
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
