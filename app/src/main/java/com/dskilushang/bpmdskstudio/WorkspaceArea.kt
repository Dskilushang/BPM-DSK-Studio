package com.dskilushang.bpmdskstudio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskilushang.bpmdskstudio.ui.components.TempoActionButton
import com.dskilushang.bpmdskstudio.ui.components.TempoButtonStyle
import com.dskilushang.bpmdskstudio.ui.components.TempoIconButton
import com.dskilushang.bpmdskstudio.ui.components.TempoStatusBadge
import com.dskilushang.bpmdskstudio.ui.theme.LocalConsoleMetrics
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksColors
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksIcons
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksRadii
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksSpacing
import java.util.Locale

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

/**
 * Pure-Kotlin metadata line formatter for Library & Playlist rows.
 * Keeps rows scannable by skipping absent BPM/album noise while preserving all extracted metadata.
 */
internal object WorkspaceMetadataFormatter {
    fun formatTrackSubtitle(track: LibraryTrack, compact: Boolean): String {
        val parts = ArrayList<String>(5)
        val artist = track.artist?.takeIf { it.isNotBlank() }
        if (artist != null) {
            parts.add(artist)
        } else {
            parts.add(track.displayArtist())
        }
        if (!compact) {
            track.album?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        }
        if (track.durationSeconds != null && track.durationSeconds.isFinite() && track.durationSeconds > 0.0) {
            parts.add(DjConsoleMath.formatOptionalDuration(track.durationSeconds))
        }
        if (track.bpm != null && track.bpm.isFinite() && track.bpm > 0.0) {
            parts.add(DjConsoleMath.formatOptionalBpm(track.bpm))
        }
        val fmt = track.format?.trim()?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT)
        if (fmt != null && fmt != "AUDIO" && fmt != LibraryTrack.UNKNOWN_FORMAT.uppercase(Locale.ROOT)) {
            parts.add(fmt)
        }
        return parts.joinToString(" · ")
    }
}

private fun WorkspaceModule.accentColor(): Color = when (this) {
    WorkspaceModule.PLAYLIST -> TempoDecksColors.DeckAAccent
    WorkspaceModule.LIBRARY -> TempoDecksColors.DeckBAccent
    WorkspaceModule.SAMPLES -> TempoDecksColors.SuccessAccent
    WorkspaceModule.EQ_FX -> TempoDecksColors.TextPrimary
    else -> TempoDecksColors.DeckAAccent
}

private fun WorkspaceModule.iconVector(): ImageVector = when (this) {
    WorkspaceModule.PLAYLIST -> TempoDecksIcons.Playlist
    WorkspaceModule.LIBRARY -> TempoDecksIcons.Library
    WorkspaceModule.SAMPLES -> TempoDecksIcons.SampleGrid
    WorkspaceModule.EQ_FX -> TempoDecksIcons.Equalizer
    else -> TempoDecksIcons.LayoutSplit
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
    val metrics = LocalConsoleMetrics.current

    fun reopenSecondPane(current: WorkspaceModule): WorkspaceModule =
        when (current) {
            WorkspaceModule.PLAYLIST -> WorkspaceModule.LIBRARY
            WorkspaceModule.LIBRARY -> WorkspaceModule.SAMPLES
            else -> WorkspaceModule.PLAYLIST
        }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(metrics.sectionGapDp.dp)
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
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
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
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }
        if (leftModule == null && rightModule == null) {
            // Compact single-row collapsed dock bar returning vertical space to Decks & Mixer
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(TempoDecksRadii.Md))
                    .background(TempoDecksColors.PanelSurface)
                    .border(1.dp, TempoDecksColors.PanelBorder, RoundedCornerShape(TempoDecksRadii.Md))
                    .padding(horizontal = TempoDecksSpacing.Md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (compact) "MODULES" else "ESPACE MODULAIRE REPLIÉ",
                    color = TempoDecksColors.TextSubtle,
                    fontSize = metrics.microFontSp.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    maxLines = 1
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dockBtnH = if (compact) 22.dp else 26.dp
                    TempoActionButton(
                        label = if (compact) "PLAYLIST + BIBLIO" else "PLAYLIST + BIBLIOTHÈQUE",
                        accent = TempoDecksColors.DeckAAccent,
                        style = TempoButtonStyle.PILL,
                        icon = TempoDecksIcons.Playlist,
                        active = true,
                        height = dockBtnH,
                        onClick = {
                            onLeftModuleChange(WorkspaceModule.PLAYLIST)
                            onRightModuleChange(WorkspaceModule.LIBRARY)
                        }
                    )
                    TempoActionButton(
                        label = if (compact) "9 PADS" else "SAMPLE PLAYER 9 PADS",
                        accent = TempoDecksColors.SuccessAccent,
                        style = TempoButtonStyle.PILL,
                        icon = TempoDecksIcons.SampleGrid,
                        active = true,
                        height = dockBtnH,
                        onClick = {
                            onLeftModuleChange(WorkspaceModule.PLAYLIST)
                            onRightModuleChange(WorkspaceModule.SAMPLES)
                        }
                    )
                    TempoActionButton(
                        label = "EQ / FX",
                        accent = TempoDecksColors.DeckBAccent,
                        style = TempoButtonStyle.PILL,
                        icon = TempoDecksIcons.Equalizer,
                        height = dockBtnH,
                        onClick = {
                            onLeftModuleChange(WorkspaceModule.EQ_FX)
                        }
                    )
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
    val metrics = LocalConsoleMetrics.current
    var menuExpanded by remember { mutableStateOf(false) }
    val activePlaylist = snapshot.activePlaylist()
    val activeTracks = snapshot.tracksForPlaylist(activePlaylist.id)
    val activeSampleCount = samplePads.count { it.playing }
    val moduleAccent = module.accentColor()
    val hdrBtnH = if (compact) 22.dp else 26.dp

    val countBadgeText = when (module) {
        WorkspaceModule.PLAYLIST -> "${activeTracks.size}"
        WorkspaceModule.LIBRARY -> "${snapshot.library.size}"
        WorkspaceModule.SAMPLES -> if (activeSampleCount > 0) "$activeSampleCount ▶" else "${samplePads.count { it.hasAssignedSample }}/9"
        else -> ""
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(TempoDecksRadii.Lg))
            .background(TempoDecksColors.PanelSurface)
            .border(1.dp, TempoDecksColors.PanelBorder, RoundedCornerShape(TempoDecksRadii.Lg))
    ) {
        // Subtle module color strip
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(moduleAccent.copy(alpha = 0.45f))
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(
                    horizontal = if (compact) TempoDecksSpacing.Sm else metrics.panelPaddingHorizontalDp.dp,
                    vertical = if (compact) TempoDecksSpacing.Xs else TempoDecksSpacing.Sm
                )
        ) {
            // Pane Header: Module Switcher + Live Counter + Contextual Actions + Split/Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box {
                    Row(
                        modifier = Modifier
                            .height(hdrBtnH)
                            .clip(RoundedCornerShape(TempoDecksRadii.Xs))
                            .background(TempoDecksColors.PanelElevated)
                            .border(1.dp, TempoDecksColors.PanelBorder, RoundedCornerShape(TempoDecksRadii.Xs))
                            .clickable { menuExpanded = true }
                            .padding(horizontal = TempoDecksSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs)
                    ) {
                        Icon(
                            imageVector = module.iconVector(),
                            contentDescription = null,
                            tint = moduleAccent,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = module.label,
                            color = moduleAccent,
                            fontSize = metrics.microFontSp.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1
                        )
                        if (countBadgeText.isNotEmpty()) {
                            Text(
                                text = "($countBadgeText)",
                                color = if (module == WorkspaceModule.SAMPLES && activeSampleCount > 0) {
                                    TempoDecksColors.SuccessAccent
                                } else {
                                    TempoDecksColors.TextSubtle
                                },
                                fontSize = metrics.microFontSp.sp,
                                fontWeight = if (module == WorkspaceModule.SAMPLES && activeSampleCount > 0) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Normal
                                },
                                maxLines = 1
                            )
                        }
                        Icon(
                            imageVector = TempoDecksIcons.ChevronDown,
                            contentDescription = null,
                            tint = TempoDecksColors.TextSubtle,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = Modifier.background(TempoDecksColors.PanelElevated)
                    ) {
                        WorkspaceModule.values().forEach { item ->
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = item.iconVector(),
                                        contentDescription = null,
                                        tint = if (item == module) item.accentColor() else TempoDecksColors.TextSubtle,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                text = {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Sm),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = item.label,
                                            color = if (item == module) item.accentColor() else TempoDecksColors.TextPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = if (item == module) FontWeight.Bold else FontWeight.Normal
                                        )
                                        if (!item.ready) {
                                            Text("BIENTÔT", color = TempoDecksColors.TextHint, fontSize = 10.sp)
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
                    horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (module == WorkspaceModule.SAMPLES) {
                        TempoActionButton(
                            label = if (activeSampleCount > 0) "STOP ($activeSampleCount)" else "STOP ALL",
                            accent = TempoDecksColors.DangerAccent,
                            style = TempoButtonStyle.PILL,
                            icon = TempoDecksIcons.Stop,
                            active = activeSampleCount > 0,
                            height = hdrBtnH,
                            horizontalPadding = 6.dp,
                            onClick = onStopAllSamplePads
                        )
                    }
                    if (module == WorkspaceModule.EQ_FX) {
                        TempoActionButton(
                            label = "0dB",
                            accent = TempoDecksColors.TextMuted,
                            style = TempoButtonStyle.PILL,
                            height = hdrBtnH,
                            onClick = onResetEq
                        )
                    }
                    if (canSplit) {
                        TempoIconButton(
                            icon = TempoDecksIcons.LayoutSplit,
                            contentDescription = "Ouvrir un second volet",
                            accent = TempoDecksColors.DeckBAccent,
                            active = true,
                            size = hdrBtnH,
                            onClick = onSplit
                        )
                    }
                    TempoIconButton(
                        icon = TempoDecksIcons.Close,
                        contentDescription = "Fermer le volet ${module.label}",
                        accent = TempoDecksColors.DangerAccent,
                        size = hdrBtnH,
                        onClick = onClose
                    )
                }
            }

            Spacer(Modifier.height(TempoDecksSpacing.Xs))
            Box(Modifier.fillMaxWidth().height(1.dp).background(TempoDecksColors.PanelBorder))
            Spacer(Modifier.height(TempoDecksSpacing.Xs))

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
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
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
                    else -> ModuleRoadmapCard(module = module)
                }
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
    val metrics = LocalConsoleMetrics.current
    var searchQuery by remember { mutableStateOf("") }
    var sortField by remember { mutableStateOf(LibrarySortField.TITLE) }
    var sortAsc by remember { mutableStateOf(true) }
    val toolH = if (compact) 24.dp else 28.dp

    val filtered = remember(tracks, searchQuery, sortField, sortAsc) {
        LibraryQueryEngine.filterAndSort(tracks, searchQuery, sortField, sortAsc)
    }
    val hasMissing = remember(tracks) { tracks.any { !it.available } }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs)
    ) {
        // Library Toolbar: Search + Sort + Import + Relink + Refresh
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs)
        ) {
            TempoSearchField(
                value = searchQuery,
                placeholder = if (compact) "Rechercher…" else "Titre, artiste, album…",
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .weight(1f)
                    .height(toolH)
            )
            TempoActionButton(
                label = "${sortField.label}${if (sortAsc) "↑" else "↓"}",
                accent = TempoDecksColors.DeckBAccent,
                style = TempoButtonStyle.PILL,
                height = toolH,
                horizontalPadding = 6.dp,
                onClick = { sortField = sortField.next() }
            )
            if (!compact) {
                TempoActionButton(
                    label = if (sortAsc) "A-Z" else "Z-A",
                    accent = TempoDecksColors.TextMuted,
                    style = TempoButtonStyle.PILL,
                    active = !sortAsc,
                    height = toolH,
                    onClick = { sortAsc = !sortAsc }
                )
            }
            TempoActionButton(
                label = if (compact) "" else "AJOUT",
                accent = TempoDecksColors.DeckBAccent,
                style = TempoButtonStyle.PILL,
                icon = TempoDecksIcons.Add,
                active = true,
                height = toolH,
                horizontalPadding = 6.dp,
                onClick = onImportFiles
            )
            if (hasMissing) {
                TempoActionButton(
                    label = "LIER",
                    accent = TempoDecksColors.DangerAccent,
                    style = TempoButtonStyle.PILL,
                    icon = TempoDecksIcons.Link,
                    active = true,
                    height = toolH,
                    horizontalPadding = 6.dp,
                    onClick = onBatchRelink
                )
            }
            TempoIconButton(
                icon = TempoDecksIcons.Refresh,
                contentDescription = "Actualiser la bibliothèque",
                accent = TempoDecksColors.DeckAAccent,
                active = busy,
                enabled = !busy,
                size = toolH,
                onClick = onRefresh
            )
        }

        if (filtered.isEmpty()) {
            WorkspaceEmptyState(
                icon = TempoDecksIcons.Library,
                accent = TempoDecksColors.DeckBAccent,
                message = if (tracks.isEmpty()) {
                    "Indexez vos fichiers audio Android sans duplication."
                } else {
                    "Aucun morceau ne correspond à \"$searchQuery\"."
                },
                ctaLabel = if (tracks.isEmpty()) "+ INDEXER DES FICHIERS" else null,
                onCta = if (tracks.isEmpty()) onImportFiles else null,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                contentPadding = PaddingValues(bottom = 2.dp)
            ) {
                itemsIndexed(
                    items = filtered,
                    key = { _, track -> track.uri }
                ) { idx, track ->
                    var overflowOpen by remember(track.uri) { mutableStateOf(false) }
                    LibraryTrackRow(
                        track = track,
                        even = idx % 2 == 0,
                        compact = compact,
                        trailingActions = {
                            val btnH = if (compact) 24.dp else 26.dp
                            if (track.available) {
                                TempoActionButton(
                                    label = "A",
                                    accent = TempoDecksColors.DeckAAccent,
                                    style = TempoButtonStyle.PILL,
                                    active = false,
                                    height = btnH,
                                    horizontalPadding = 7.dp,
                                    onClick = { onLoadTrack(track, 0) }
                                )
                                TempoActionButton(
                                    label = "B",
                                    accent = TempoDecksColors.DeckBAccent,
                                    style = TempoButtonStyle.PILL,
                                    active = false,
                                    height = btnH,
                                    horizontalPadding = 7.dp,
                                    onClick = { onLoadTrack(track, 1) }
                                )
                            } else {
                                TempoActionButton(
                                    label = "LIER",
                                    accent = TempoDecksColors.DangerAccent,
                                    style = TempoButtonStyle.PILL,
                                    icon = TempoDecksIcons.Link,
                                    active = true,
                                    height = btnH,
                                    horizontalPadding = 6.dp,
                                    onClick = { onRelinkTrack(track) }
                                )
                            }

                            if (compact) {
                                Box {
                                    TempoIconButton(
                                        icon = TempoDecksIcons.MoreVert,
                                        contentDescription = "Plus d'actions",
                                        accent = TempoDecksColors.TextMuted,
                                        size = btnH,
                                        onClick = { overflowOpen = true }
                                    )
                                    DropdownMenu(
                                        expanded = overflowOpen,
                                        onDismissRequest = { overflowOpen = false },
                                        modifier = Modifier.background(TempoDecksColors.PanelElevated)
                                    ) {
                                        if (track.available) {
                                            DropdownMenuItem(
                                                leadingIcon = { Icon(TempoDecksIcons.Add, contentDescription = null, tint = TempoDecksColors.SuccessAccent, modifier = Modifier.size(15.dp)) },
                                                text = { Text("Ajouter à la playlist active", color = TempoDecksColors.SuccessAccent, fontSize = 12.sp) },
                                                onClick = {
                                                    onAddToPlaylist(track)
                                                    overflowOpen = false
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            leadingIcon = { Icon(TempoDecksIcons.Trash, contentDescription = null, tint = TempoDecksColors.DangerAccent, modifier = Modifier.size(15.dp)) },
                                            text = { Text("Retirer de la bibliothèque", color = TempoDecksColors.DangerAccent, fontSize = 12.sp) },
                                            onClick = {
                                                onRemoveTrack(track.uri)
                                                overflowOpen = false
                                            }
                                        )
                                    }
                                }
                            } else {
                                if (track.available) {
                                    TempoIconButton(
                                        icon = TempoDecksIcons.Add,
                                        contentDescription = "Ajouter à la playlist active",
                                        accent = TempoDecksColors.SuccessAccent,
                                        size = btnH,
                                        onClick = { onAddToPlaylist(track) }
                                    )
                                }
                                TempoIconButton(
                                    icon = TempoDecksIcons.Trash,
                                    contentDescription = "Retirer de la bibliothèque",
                                    accent = TempoDecksColors.DangerAccent,
                                    size = btnH,
                                    onClick = { onRemoveTrack(track.uri) }
                                )
                            }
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
    val metrics = LocalConsoleMetrics.current
    var searchQuery by remember { mutableStateOf("") }
    var playlistMenuOpen by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showManageDialog by remember { mutableStateOf(false) }
    var confirmDeletePlaylist by remember { mutableStateOf(false) }
    var dialogNameInput by remember { mutableStateOf("") }
    val toolH = if (compact) 24.dp else 28.dp

    val filtered = remember(tracks, searchQuery) {
        LibraryQueryEngine.filterTracks(tracks, searchQuery)
    }
    val hasMissing = remember(tracks) { tracks.any { !it.available } }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs)
    ) {
        // Multi-Playlist Toolbar: Selector + New + Edit + Search + JSON Import/Export
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs)
        ) {
            Box {
                Row(
                    modifier = Modifier
                        .height(toolH)
                        .widthIn(max = if (compact) 96.dp else 156.dp)
                        .clip(RoundedCornerShape(TempoDecksRadii.Xs))
                        .background(TempoDecksColors.PanelElevated)
                        .border(1.dp, TempoDecksColors.DeckAAccent.copy(alpha = 0.55f), RoundedCornerShape(TempoDecksRadii.Xs))
                        .clickable { playlistMenuOpen = true }
                        .padding(horizontal = TempoDecksSpacing.Sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = activePlaylist.name,
                        color = TempoDecksColors.DeckAAccent,
                        fontSize = metrics.microFontSp.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = TempoDecksIcons.ChevronDown,
                        contentDescription = null,
                        tint = TempoDecksColors.DeckAAccent,
                        modifier = Modifier.size(11.dp)
                    )
                }
                DropdownMenu(
                    expanded = playlistMenuOpen,
                    onDismissRequest = { playlistMenuOpen = false },
                    modifier = Modifier.background(TempoDecksColors.PanelElevated)
                ) {
                    snapshot.playlists.forEach { pl ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "${pl.name} (${pl.trackUris.size})",
                                    color = if (pl.id == activePlaylist.id) TempoDecksColors.DeckAAccent else TempoDecksColors.TextPrimary,
                                    fontSize = 12.sp,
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

            TempoIconButton(
                icon = TempoDecksIcons.Add,
                contentDescription = "Créer une playlist",
                accent = TempoDecksColors.SuccessAccent,
                size = toolH,
                onClick = {
                    dialogNameInput = ""
                    showCreateDialog = true
                }
            )
            TempoIconButton(
                icon = TempoDecksIcons.Edit,
                contentDescription = "Gérer la playlist active",
                accent = TempoDecksColors.TextMuted,
                size = toolH,
                onClick = {
                    dialogNameInput = activePlaylist.name
                    confirmDeletePlaylist = false
                    showManageDialog = true
                }
            )

            TempoSearchField(
                value = searchQuery,
                placeholder = "Filtrer…",
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .weight(1f)
                    .height(toolH)
            )

            TempoIconButton(
                icon = TempoDecksIcons.Import,
                contentDescription = "Importer une playlist JSON",
                accent = TempoDecksColors.DeckBAccent,
                size = toolH,
                onClick = onImportPlaylist
            )
            TempoIconButton(
                icon = TempoDecksIcons.Export,
                contentDescription = "Exporter la playlist en JSON",
                accent = TempoDecksColors.DeckAAccent,
                size = toolH,
                onClick = onExportPlaylist
            )
            if (hasMissing) {
                TempoActionButton(
                    label = "LIER",
                    accent = TempoDecksColors.DangerAccent,
                    style = TempoButtonStyle.PILL,
                    icon = TempoDecksIcons.Link,
                    active = true,
                    height = toolH,
                    horizontalPadding = 6.dp,
                    onClick = onBatchRelink
                )
            }
        }

        if (filtered.isEmpty()) {
            WorkspaceEmptyState(
                icon = TempoDecksIcons.Playlist,
                accent = TempoDecksColors.DeckAAccent,
                message = if (tracks.isEmpty()) {
                    "Playlist vide · Ajoutez des titres depuis la Bibliothèque ou importez un JSON."
                } else {
                    "Aucun titre trouvé dans \"${activePlaylist.name}\"."
                },
                ctaLabel = if (tracks.isEmpty()) "IMPORTER JSON" else null,
                onCta = if (tracks.isEmpty()) onImportPlaylist else null,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        } else {
            val reorderEnabled = searchQuery.isBlank()
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                contentPadding = PaddingValues(bottom = 2.dp)
            ) {
                itemsIndexed(
                    items = filtered,
                    key = { _, track -> track.uri }
                ) { idx, track ->
                    var overflowOpen by remember(track.uri) { mutableStateOf(false) }
                    LibraryTrackRow(
                        track = track,
                        indexPrefix = "${idx + 1}. ",
                        even = idx % 2 == 0,
                        compact = compact,
                        trailingActions = {
                            val btnH = if (compact) 24.dp else 26.dp
                            if (!compact && reorderEnabled) {
                                TempoIconButton(
                                    icon = TempoDecksIcons.ArrowUp,
                                    contentDescription = "Monter",
                                    accent = TempoDecksColors.TextSecondary,
                                    enabled = idx > 0,
                                    size = btnH,
                                    onClick = { onMoveTrack(track.uri, -1) }
                                )
                                TempoIconButton(
                                    icon = TempoDecksIcons.ArrowDown,
                                    contentDescription = "Descendre",
                                    accent = TempoDecksColors.TextSecondary,
                                    enabled = idx < filtered.lastIndex,
                                    size = btnH,
                                    onClick = { onMoveTrack(track.uri, 1) }
                                )
                            }
                            if (track.available) {
                                TempoActionButton(
                                    label = "A",
                                    accent = TempoDecksColors.DeckAAccent,
                                    style = TempoButtonStyle.PILL,
                                    height = btnH,
                                    horizontalPadding = 7.dp,
                                    onClick = { onLoadTrack(track, 0) }
                                )
                                TempoActionButton(
                                    label = "B",
                                    accent = TempoDecksColors.DeckBAccent,
                                    style = TempoButtonStyle.PILL,
                                    height = btnH,
                                    horizontalPadding = 7.dp,
                                    onClick = { onLoadTrack(track, 1) }
                                )
                            } else {
                                TempoActionButton(
                                    label = "LIER",
                                    accent = TempoDecksColors.DangerAccent,
                                    style = TempoButtonStyle.PILL,
                                    icon = TempoDecksIcons.Link,
                                    active = true,
                                    height = btnH,
                                    horizontalPadding = 6.dp,
                                    onClick = { onRelinkTrack(track) }
                                )
                            }

                            if (compact) {
                                Box {
                                    TempoIconButton(
                                        icon = TempoDecksIcons.MoreVert,
                                        contentDescription = "Actions piste",
                                        accent = TempoDecksColors.TextMuted,
                                        size = btnH,
                                        onClick = { overflowOpen = true }
                                    )
                                    DropdownMenu(
                                        expanded = overflowOpen,
                                        onDismissRequest = { overflowOpen = false },
                                        modifier = Modifier.background(TempoDecksColors.PanelElevated)
                                    ) {
                                        if (reorderEnabled && idx > 0) {
                                            DropdownMenuItem(
                                                leadingIcon = { Icon(TempoDecksIcons.ArrowUp, contentDescription = null, tint = TempoDecksColors.TextSecondary, modifier = Modifier.size(15.dp)) },
                                                text = { Text("Monter dans la playlist", color = TempoDecksColors.TextPrimary, fontSize = 12.sp) },
                                                onClick = {
                                                    onMoveTrack(track.uri, -1)
                                                    overflowOpen = false
                                                }
                                            )
                                        }
                                        if (reorderEnabled && idx < filtered.lastIndex) {
                                            DropdownMenuItem(
                                                leadingIcon = { Icon(TempoDecksIcons.ArrowDown, contentDescription = null, tint = TempoDecksColors.TextSecondary, modifier = Modifier.size(15.dp)) },
                                                text = { Text("Descendre dans la playlist", color = TempoDecksColors.TextPrimary, fontSize = 12.sp) },
                                                onClick = {
                                                    onMoveTrack(track.uri, 1)
                                                    overflowOpen = false
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            leadingIcon = { Icon(TempoDecksIcons.Trash, contentDescription = null, tint = TempoDecksColors.DangerAccent, modifier = Modifier.size(15.dp)) },
                                            text = { Text("Retirer de la playlist", color = TempoDecksColors.DangerAccent, fontSize = 12.sp) },
                                            onClick = {
                                                onRemoveTrack(track.uri)
                                                overflowOpen = false
                                            }
                                        )
                                    }
                                }
                            } else {
                                TempoIconButton(
                                    icon = TempoDecksIcons.Trash,
                                    contentDescription = "Retirer de la playlist",
                                    accent = TempoDecksColors.DangerAccent,
                                    size = btnH,
                                    onClick = { onRemoveTrack(track.uri) }
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = {
                Text(
                    text = "NOUVELLE PLAYLIST",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp
                )
            },
            text = {
                OutlinedTextField(
                    value = dialogNameInput,
                    onValueChange = { dialogNameInput = it },
                    singleLine = true,
                    label = { Text("Nom de la playlist") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TempoDecksColors.DeckAAccent,
                        unfocusedBorderColor = TempoDecksColors.PanelBorder,
                        focusedLabelColor = TempoDecksColors.DeckAAccent,
                        unfocusedLabelColor = TempoDecksColors.TextSubtle,
                        focusedTextColor = TempoDecksColors.TextPrimary,
                        unfocusedTextColor = TempoDecksColors.TextPrimary,
                        cursorColor = TempoDecksColors.DeckAAccent
                    )
                )
            },
            confirmButton = {
                TempoActionButton(
                    label = "CRÉER",
                    accent = TempoDecksColors.SuccessAccent,
                    style = TempoButtonStyle.PRIMARY,
                    height = 32.dp,
                    onClick = {
                        onCreatePlaylist(dialogNameInput)
                        showCreateDialog = false
                    }
                )
            },
            dismissButton = {
                TempoActionButton(
                    label = "ANNULER",
                    accent = TempoDecksColors.TextMuted,
                    style = TempoButtonStyle.SECONDARY,
                    height = 32.dp,
                    onClick = { showCreateDialog = false }
                )
            },
            containerColor = TempoDecksColors.PanelSurface,
            titleContentColor = TempoDecksColors.DeckAAccent,
            textContentColor = TempoDecksColors.TextPrimary
        )
    }

    if (showManageDialog) {
        AlertDialog(
            onDismissRequest = {
                confirmDeletePlaylist = false
                showManageDialog = false
            },
            title = {
                Text(
                    text = "GÉRER LA PLAYLIST",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Md)) {
                    OutlinedTextField(
                        value = dialogNameInput,
                        onValueChange = { dialogNameInput = it },
                        singleLine = true,
                        label = { Text("Renommer la playlist") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TempoDecksColors.DeckAAccent,
                            unfocusedBorderColor = TempoDecksColors.PanelBorder,
                            focusedLabelColor = TempoDecksColors.DeckAAccent,
                            unfocusedLabelColor = TempoDecksColors.TextSubtle,
                            focusedTextColor = TempoDecksColors.TextPrimary,
                            unfocusedTextColor = TempoDecksColors.TextPrimary,
                            cursorColor = TempoDecksColors.DeckAAccent
                        )
                    )
                    if (confirmDeletePlaylist) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(TempoDecksRadii.Sm))
                                .background(TempoDecksColors.UnavailableRowBg)
                                .border(1.dp, TempoDecksColors.DangerAccent.copy(alpha = 0.65f), RoundedCornerShape(TempoDecksRadii.Sm))
                                .padding(TempoDecksSpacing.Md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Sm)
                        ) {
                            Icon(
                                imageVector = TempoDecksIcons.Warning,
                                contentDescription = null,
                                tint = TempoDecksColors.DangerAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Supprimer \"${activePlaylist.name}\" ? Vos fichiers audio originaux restent intacts.",
                                color = TempoDecksColors.TextUnavailable,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TempoActionButton(
                    label = "ENREGISTRER",
                    accent = TempoDecksColors.DeckAAccent,
                    style = TempoButtonStyle.PRIMARY,
                    height = 32.dp,
                    onClick = {
                        onRenamePlaylist(activePlaylist.id, dialogNameInput)
                        confirmDeletePlaylist = false
                        showManageDialog = false
                    }
                )
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Sm)) {
                    if (snapshot.playlists.size > 1) {
                        TempoActionButton(
                            label = if (confirmDeletePlaylist) "CONFIRMER" else "SUPPRIMER",
                            accent = TempoDecksColors.DangerAccent,
                            style = TempoButtonStyle.SECONDARY,
                            icon = TempoDecksIcons.Trash,
                            active = confirmDeletePlaylist,
                            height = 32.dp,
                            onClick = {
                                if (confirmDeletePlaylist) {
                                    onDeletePlaylist(activePlaylist.id)
                                    confirmDeletePlaylist = false
                                    showManageDialog = false
                                } else {
                                    confirmDeletePlaylist = true
                                }
                            }
                        )
                    }
                    TempoActionButton(
                        label = "FERMER",
                        accent = TempoDecksColors.TextMuted,
                        style = TempoButtonStyle.SECONDARY,
                        height = 32.dp,
                        onClick = {
                            confirmDeletePlaylist = false
                            showManageDialog = false
                        }
                    )
                }
            },
            containerColor = TempoDecksColors.PanelSurface,
            titleContentColor = TempoDecksColors.DeckAAccent,
            textContentColor = TempoDecksColors.TextPrimary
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
    val metrics = LocalConsoleMetrics.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(TempoDecksRadii.Sm))
            .background(
                when {
                    !track.available -> TempoDecksColors.UnavailableRowBg
                    even -> TempoDecksColors.PanelElevated
                    else -> TempoDecksColors.RowAltBg
                }
            )
            .border(
                width = if (!track.available) 1.dp else 0.dp,
                color = if (!track.available) TempoDecksColors.DangerAccent.copy(alpha = 0.50f) else Color.Transparent,
                shape = RoundedCornerShape(TempoDecksRadii.Sm)
            )
            .padding(horizontal = TempoDecksSpacing.Sm, vertical = if (compact) 3.dp else 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs)
            ) {
                Text(
                    text = "$indexPrefix${track.title}",
                    color = if (track.available) TempoDecksColors.TextPrimary else TempoDecksColors.TextUnavailable,
                    fontSize = metrics.labelFontSp.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!track.available) {
                    TempoStatusBadge(
                        label = "INDISP.",
                        accent = TempoDecksColors.DangerAccent,
                        active = true,
                        showLed = false
                    )
                }
            }
            Text(
                text = WorkspaceMetadataFormatter.formatTrackSubtitle(track, compact = compact),
                color = TempoDecksColors.TextSubtle,
                fontSize = metrics.microFontSp.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        trailingActions()
    }
}

@Composable
private fun TempoSearchField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(TempoDecksRadii.Xs))
            .background(TempoDecksColors.LcdBg)
            .border(
                width = 1.dp,
                color = if (value.isNotEmpty()) TempoDecksColors.DeckBAccent.copy(alpha = 0.65f) else TempoDecksColors.PanelBorder,
                shape = RoundedCornerShape(TempoDecksRadii.Xs)
            )
            .padding(horizontal = TempoDecksSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Xs)
    ) {
        Icon(
            imageVector = TempoDecksIcons.Search,
            contentDescription = null,
            tint = if (value.isNotEmpty()) TempoDecksColors.DeckBAccent else TempoDecksColors.TextHint,
            modifier = Modifier.size(12.dp)
        )
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = TempoDecksColors.TextHint,
                    fontSize = metrics.microFontSp.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                cursorBrush = SolidColor(TempoDecksColors.DeckAAccent),
                textStyle = TextStyle(
                    color = TempoDecksColors.TextPrimary,
                    fontSize = metrics.microFontSp.sp
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                imageVector = TempoDecksIcons.Close,
                contentDescription = "Effacer la recherche",
                tint = TempoDecksColors.TextSubtle,
                modifier = Modifier
                    .size(13.dp)
                    .clickable { onValueChange("") }
            )
        }
    }
}

@Composable
private fun WorkspaceEmptyState(
    icon: ImageVector,
    accent: Color,
    message: String,
    ctaLabel: String?,
    onCta: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val metrics = LocalConsoleMetrics.current
    Column(
        modifier = modifier.padding(horizontal = TempoDecksSpacing.Md),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent.copy(alpha = 0.55f),
            modifier = Modifier.size(if (metrics.isCompact) 18.dp else 24.dp)
        )
        Spacer(Modifier.height(TempoDecksSpacing.Xs))
        Text(
            text = message,
            color = TempoDecksColors.TextSubtle,
            fontSize = metrics.microFontSp.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (ctaLabel != null && onCta != null) {
            Spacer(Modifier.height(TempoDecksSpacing.Sm))
            TempoActionButton(
                label = ctaLabel,
                accent = accent,
                style = TempoButtonStyle.PILL,
                active = true,
                height = if (metrics.isCompact) 24.dp else 28.dp,
                onClick = onCta
            )
        }
    }
}

@Composable
private fun ModuleRoadmapCard(module: WorkspaceModule) {
    val metrics = LocalConsoleMetrics.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = TempoDecksSpacing.Md),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = module.label,
            color = TempoDecksColors.TextPrimary,
            fontSize = metrics.bodyFontSp.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Spacer(Modifier.height(TempoDecksSpacing.Xxs))
        Text(
            text = module.description,
            color = TempoDecksColors.TextSubtle,
            fontSize = metrics.microFontSp.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(TempoDecksSpacing.Sm))
        TempoStatusBadge(
            label = "PROCHAINE PRIORITÉ · SANS COMMANDES FACTICES",
            accent = TempoDecksColors.DeckAAccent,
            active = true,
            showLed = false
        )
    }
}
