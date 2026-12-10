package com.dskilushang.bpmdskstudio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class WorkspaceModule(val label: String, val description: String, val ready: Boolean) {
    PLAYLIST("PLAYLIST", "Bibliothèque, classement et chargement vers Deck A ou B.", true),
    SAMPLES("SAMPLE PLAYER", "9 pads indépendants avec déclenchement audio et volume.", false),
    LOOP("LOOP SAMPLER", "Création et déclenchement de boucles rythmiques.", false),
    SAMPLE_EDITOR("SAMPLE EDITOR", "Découpe, ajustement et préparation des échantillons.", false),
    EQ_FX("EQ / FX", "Égalisation 3 bandes (HI / MID / LOW) et gain des Decks A & B.", true),
    BPM("BPM / OUTILS", "Compteur BPM, synchronisation et beatmatching.", false),
    RECORD("RECORDER", "Enregistrement du mix Master, niveaux et AGC.", false)
}

@Composable
internal fun WorkspaceArea(
    playlist: List<PlaylistTrack>,
    deckAEq: DeckEqState,
    deckBEq: DeckEqState,
    compact: Boolean,
    onMoveTrack: (String, Int) -> List<PlaylistTrack>,
    onLoadTrack: (PlaylistTrack, Int) -> Unit,
    onRemoveTrack: (String) -> List<PlaylistTrack>,
    onDeckGainChange: (Int, Float) -> Unit,
    onDeckEqChange: (Int, Int, Float) -> Unit,
    onResetEq: () -> Unit,
    onStatus: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var leftModule by remember { mutableStateOf<WorkspaceModule?>(WorkspaceModule.PLAYLIST) }
    var rightModule by remember { mutableStateOf<WorkspaceModule?>(WorkspaceModule.SAMPLES) }

    fun reopenSecondPane(current: WorkspaceModule): WorkspaceModule =
        when (current) {
            WorkspaceModule.PLAYLIST -> WorkspaceModule.SAMPLES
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
                playlist = playlist,
                deckAEq = deckAEq,
                deckBEq = deckBEq,
                onSelect = { leftModule = it },
                onSplit = { rightModule = reopenSecondPane(leftModule!!) },
                onClose = { leftModule = null },
                onMoveTrack = onMoveTrack,
                onLoadTrack = onLoadTrack,
                onRemoveTrack = onRemoveTrack,
                onDeckGainChange = onDeckGainChange,
                onDeckEqChange = onDeckEqChange,
                onResetEq = onResetEq,
                onStatus = onStatus,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
        }
        if (rightModule != null) {
            WorkspacePane(
                module = rightModule!!,
                compact = compact,
                canSplit = leftModule == null,
                playlist = playlist,
                deckAEq = deckAEq,
                deckBEq = deckBEq,
                onSelect = { rightModule = it },
                onSplit = { leftModule = reopenSecondPane(rightModule!!) },
                onClose = { rightModule = null },
                onMoveTrack = onMoveTrack,
                onLoadTrack = onLoadTrack,
                onRemoveTrack = onRemoveTrack,
                onDeckGainChange = onDeckGainChange,
                onDeckEqChange = onDeckEqChange,
                onResetEq = onResetEq,
                onStatus = onStatus,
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
                    MiniPillButton("PLAYLIST + SAMPLES", active = true, accent = DeckAAccent, height = 24.dp, onClick = {
                        leftModule = WorkspaceModule.PLAYLIST
                        rightModule = WorkspaceModule.SAMPLES
                    })
                    MiniPillButton("PLAYLIST", active = false, accent = DeckAAccent, height = 24.dp, onClick = {
                        leftModule = WorkspaceModule.PLAYLIST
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
    playlist: List<PlaylistTrack>,
    deckAEq: DeckEqState,
    deckBEq: DeckEqState,
    onSelect: (WorkspaceModule) -> Unit,
    onSplit: () -> Unit,
    onClose: () -> Unit,
    onMoveTrack: (String, Int) -> List<PlaylistTrack>,
    onLoadTrack: (PlaylistTrack, Int) -> Unit,
    onRemoveTrack: (String) -> List<PlaylistTrack>,
    onDeckGainChange: (Int, Float) -> Unit,
    onDeckEqChange: (Int, Int, Float) -> Unit,
    onResetEq: () -> Unit,
    onStatus: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(PanelSurface)
            .border(1.dp, PanelBorder, RoundedCornerShape(9.dp))
            .padding(horizontal = if (compact) 6.dp else 9.dp, vertical = if (compact) 4.dp else 6.dp)
    ) {
        // Compact custom pane header (22-26dp tall, no Material3 48dp TextButton bloat)
        Row(
            modifier = Modifier.fillMaxWidth().height(if (compact) 22.dp else 26.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box {
                Row(
                    modifier = Modifier
                        .height(if (compact) 20.dp else 24.dp)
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
                        color = DeckAAccent,
                        fontSize = if (compact) 8.sp else 10.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                    if (module == WorkspaceModule.PLAYLIST) {
                        Text(
                            "(${playlist.size})",
                            color = Color(0xFF9FB0C2),
                            fontSize = if (compact) 8.sp else 9.sp
                        )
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
                horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                        .size(if (compact) 20.dp else 22.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(DangerAccent.copy(alpha = 0.14f))
                        .border(1.dp, DangerAccent.copy(alpha = 0.45f), RoundedCornerShape(5.dp))
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Text("×", color = DangerAccent, fontSize = 12.sp, fontWeight = FontWeight.Black)
                }
            }
        }

        Spacer(Modifier.height(3.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(PanelBorder))
        Spacer(Modifier.height(3.dp))

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (module) {
                WorkspaceModule.PLAYLIST -> PlaylistWorkspaceContent(
                    playlist = playlist,
                    compact = compact,
                    onMoveTrack = onMoveTrack,
                    onLoadTrack = onLoadTrack,
                    onRemoveTrack = onRemoveTrack,
                    onStatus = onStatus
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
private fun PlaylistWorkspaceContent(
    playlist: List<PlaylistTrack>,
    compact: Boolean,
    onMoveTrack: (String, Int) -> List<PlaylistTrack>,
    onLoadTrack: (PlaylistTrack, Int) -> Unit,
    onRemoveTrack: (String) -> List<PlaylistTrack>,
    onStatus: (String) -> Unit
) {
    if (playlist.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                "Chargez un morceau via LOAD (Deck A ou B) pour remplir la Playlist.",
                color = Color(0xFF8FA0B2),
                fontSize = if (compact) 9.sp else 11.sp
            )
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        playlist.forEachIndexed { index, track ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (index % 2 == 0) PanelElevated else Color(0xFF19202A))
                    .padding(horizontal = 5.dp, vertical = if (compact) 2.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    "${index + 1}. ${track.title}",
                    color = Color.White,
                    fontSize = if (compact) 9.sp else 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                PlaylistRowButton("↑", enabled = index > 0, accent = Color(0xFFD5E1EC), compact = compact) {
                    onMoveTrack(track.uri, -1)
                }
                PlaylistRowButton("↓", enabled = index < playlist.lastIndex, accent = Color(0xFFD5E1EC), compact = compact) {
                    onMoveTrack(track.uri, 1)
                }
                PlaylistRowButton("A", enabled = true, accent = DeckAAccent, compact = compact) {
                    onLoadTrack(track, 0)
                }
                PlaylistRowButton("B", enabled = true, accent = DeckBAccent, compact = compact) {
                    onLoadTrack(track, 1)
                }
                PlaylistRowButton("×", enabled = true, accent = DangerAccent, compact = compact) {
                    onRemoveTrack(track.uri)
                    onStatus("Titre retiré de la Playlist (fichier original intact).")
                }
            }
        }
    }
}

@Composable
private fun PlaylistRowButton(
    label: String,
    enabled: Boolean,
    accent: Color,
    compact: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(width = if (compact) 20.dp else 24.dp, height = if (compact) 20.dp else 22.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (enabled) accent.copy(alpha = 0.16f) else Color(0xFF1B222C))
            .border(1.dp, if (enabled) accent.copy(alpha = 0.45f) else Color(0xFF28313D), RoundedCornerShape(4.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (enabled) accent else Color(0xFF536172),
            fontSize = if (compact) 9.sp else 10.sp,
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
                "PROCHAINE ÉTAPE · SANS COMMANDES FACTICES",
                color = DeckAAccent,
                fontSize = 7.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
