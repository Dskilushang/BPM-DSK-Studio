package com.dskilushang.bpmdskstudio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class WorkspaceModule(val label: String, val description: String) {
    PLAYLIST("PLAYLIST", "Bibliothèque de lecture et chargement des titres."),
    SAMPLES("SAMPLE PLAYER", "Lecteur de 9 pads indépendants."),
    LOOP("LOOP SAMPLER", "Création et déclenchement de boucles."),
    EQ_FX("EQ / FX", "Égalisation et effets des deux decks."),
    BPM("BPM COUNTER", "Détection et contrôle du tempo."),
    RECORD("RECORD", "Enregistrement du mix principal.")
}

@Composable
internal fun WorkspaceArea(
    playlist: List<PlaylistTrack>,
    compact: Boolean,
    onMoveTrack: (String, Int) -> List<PlaylistTrack>,
    onLoadTrack: (PlaylistTrack, Int) -> Unit,
    onRemoveTrack: (String) -> List<PlaylistTrack>,
    onStatus: (String) -> Unit
) {
    var leftModule by remember { mutableStateOf<WorkspaceModule?>(WorkspaceModule.PLAYLIST) }
    var rightModule by remember { mutableStateOf<WorkspaceModule?>(WorkspaceModule.SAMPLES) }

    Row(
        modifier = Modifier.fillMaxWidth().height(if (compact) 108.dp else 158.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (leftModule != null) {
            WorkspacePane(
                module = leftModule!!,
                compact = compact,
                playlist = playlist,
                onSelect = { leftModule = it },
                onClose = { leftModule = null },
                onMoveTrack = onMoveTrack,
                onLoadTrack = onLoadTrack,
                onRemoveTrack = onRemoveTrack,
                onStatus = onStatus,
                modifier = Modifier.weight(if (rightModule == null) 1f else 1f)
            )
        }
        if (rightModule != null) {
            WorkspacePane(
                module = rightModule!!,
                compact = compact,
                playlist = playlist,
                onSelect = { rightModule = it },
                onClose = { rightModule = null },
                onMoveTrack = onMoveTrack,
                onLoadTrack = onLoadTrack,
                onRemoveTrack = onRemoveTrack,
                onStatus = onStatus,
                modifier = Modifier.weight(if (leftModule == null) 1f else 1f)
            )
        }
        if (leftModule == null && rightModule == null) {
            Card(
                modifier = Modifier.fillMaxWidth().weight(1f).fillMaxHeight(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1A2029))
            ) {
                Column(
                    Modifier.fillMaxSize().padding(8.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("ESPACE DE TRAVAIL VIDE", color = Color(0xFFFFC247), fontWeight = FontWeight.Bold, fontSize = 10.sp)
                    Text("Ajouter un module :", color = Color.LightGray, fontSize = 9.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { leftModule = WorkspaceModule.PLAYLIST }) { Text("PLAYLIST", fontSize = 8.sp) }
                        TextButton(onClick = { leftModule = WorkspaceModule.SAMPLES }) { Text("SAMPLES", fontSize = 8.sp) }
                        TextButton(onClick = { leftModule = WorkspaceModule.LOOP }) { Text("LOOP", fontSize = 8.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspacePane(
    module: WorkspaceModule,
    compact: Boolean,
    playlist: List<PlaylistTrack>,
    onSelect: (WorkspaceModule) -> Unit,
    onClose: () -> Unit,
    onMoveTrack: (String, Int) -> List<PlaylistTrack>,
    onLoadTrack: (PlaylistTrack, Int) -> Unit,
    onRemoveTrack: (String) -> List<PlaylistTrack>,
    onStatus: (String) -> Unit,
    modifier: Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Card(
        modifier = modifier.fillMaxHeight(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A2029)),
        shape = RoundedCornerShape(9.dp)
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 3.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box {
                    TextButton(
                        onClick = { menuExpanded = true },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) {
                        Text(module.label + " ▾", color = Color(0xFFFFC247), fontSize = if (compact) 8.sp else 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        WorkspaceModule.values().forEach { item ->
                            DropdownMenuItem(
                                text = { Text(item.label, fontSize = 12.sp) },
                                onClick = {
                                    onSelect(item)
                                    menuExpanded = false
                                }
                            )
                        }
                    }
                }
                TextButton(
                    onClick = onClose,
                    contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
                ) {
                    Text("×", color = Color(0xFFFF8A80), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
            Divider(color = Color(0xFF354251), thickness = 1.dp)
            when (module) {
                WorkspaceModule.PLAYLIST -> PlaylistWorkspaceContent(
                    playlist = playlist,
                    compact = compact,
                    onMoveTrack = onMoveTrack,
                    onLoadTrack = onLoadTrack,
                    onRemoveTrack = onRemoveTrack,
                    onStatus = onStatus
                )
                else -> ModulePlaceholder(module = module, compact = compact)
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
            Text("Chargez un morceau avec LOAD pour l'ajouter.", color = Color.LightGray, fontSize = 9.sp)
        }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            playlist.forEachIndexed { index, track ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${index + 1}. ${track.title}",
                        color = Color.White,
                        fontSize = if (compact) 8.sp else 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        enabled = index > 0,
                        onClick = { onMoveTrack(track.uri, -1) },
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)
                    ) { Text("↑", color = Color.White, fontSize = 10.sp) }
                    TextButton(
                        enabled = index < playlist.lastIndex,
                        onClick = { onMoveTrack(track.uri, 1) },
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)
                    ) { Text("↓", color = Color.White, fontSize = 10.sp) }
                    TextButton(onClick = { onLoadTrack(track, 0) }, contentPadding = PaddingValues(horizontal = 3.dp, vertical = 0.dp)) {
                        Text("A", color = Color(0xFFFFC247), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { onLoadTrack(track, 1) }, contentPadding = PaddingValues(horizontal = 3.dp, vertical = 0.dp)) {
                        Text("B", color = Color(0xFF42D6C5), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    TextButton(
                        onClick = {
                            onRemoveTrack(track.uri)
                            onStatus("Titre retiré de la Playlist. Le fichier original reste intact.")
                        },
                        contentPadding = PaddingValues(horizontal = 3.dp, vertical = 0.dp)
                    ) { Text("×", color = Color(0xFFFF8A80), fontSize = 12.sp) }
                }
            }
        }
    }
}

@Composable
private fun ModulePlaceholder(module: WorkspaceModule, compact: Boolean) {
    Column(
        Modifier.fillMaxSize().padding(6.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(module.label, color = Color.White, fontSize = if (compact) 9.sp else 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text(module.description, color = Color.LightGray, fontSize = if (compact) 8.sp else 10.sp, maxLines = 2)
        Spacer(Modifier.height(3.dp))
        Text("MODULE EN CONSTRUCTION", color = Color(0xFFFFC247), fontSize = 7.sp, fontWeight = FontWeight.Bold)
    }
}
