package com.dskilushang.bpmdskstudio

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.ClipboardManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.content.pm.PackageManager
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskilushang.bpmdskstudio.audio.AudioBridge
import com.dskilushang.bpmdskstudio.diagnostics.DiagnosticJournal
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontFamily
import java.io.File
import android.widget.Toast
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private var engineInitialized = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DiagnosticJournal.initialize(this)
        DiagnosticJournal.write("INFO", "MainActivity onCreate.")
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4202)
        }

        // Keep native JUCE/JNI initialization out of Activity startup.
        // The UI must be able to render independently of the audio engine.
        val initializationMessage = "Interface prête. Initialisez le moteur audio pour continuer."
        val engineVersion = "BPM-DSK Studio Pro · Android"

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFFFC247),
                    secondary = Color(0xFF42D6C5),
                    background = Color(0xFF101319),
                    surface = Color(0xFF1A2029)
                )
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    DeckStudioScreen(
                        engineVersion = engineVersion,
                        initializationMessage = initializationMessage,
                        onStartPlaybackService = { deck, title -> startAudioPlaybackService(deck, title) },
                        onStopPlaybackServiceIfIdle = { stopAudioPlaybackServiceIfIdle() },
                        onInitializeEngine = {
                            DiagnosticJournal.write("INFO", "Action utilisateur : initialiser le moteur audio.")
                            runCatching {
                                val message = AudioBridge.initializeEngine(this)
                                val running = AudioBridge.nativeIsAudioRunning()
                                engineInitialized = running
                                DiagnosticJournal.write(if (running) "INFO" else "ERROR", "État moteur audio=${running}; résultat=${message}")
                                val version = if (running) AudioBridge.nativeGetEngineVersion() else "Échec : sortie audio non démarrée."
                                version to message
                            }.getOrElse {
                                DiagnosticJournal.write("ERROR", "Échec initialisation : ${it.javaClass.name}: ${it.message}; ${it.stackTraceToString()}")
                                "Échec JUCE/JNI : ${it.javaClass.simpleName}: ${it.message.orEmpty()}" to ""
                            }
                        },
                        copySelectedAudio = { uri, deck ->
                            DiagnosticJournal.write("INFO", "Copie du fichier sélectionné pour Deck ${if (deck == 0) "A" else "B"}.")
                            copyAudioToCache(uri, deck)
                        },
                        loadSavedPlaylist = { MusicLibraryStore(this).getPlaylist() },
                        addPlaylistTrack = { uri, title ->
                            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                            MusicLibraryStore(this).addToPlaylist(uri, title)
                        },
                        removePlaylistTrack = { uri -> MusicLibraryStore(this).removeFromPlaylist(uri) },
                        movePlaylistTrack = { uri, direction -> MusicLibraryStore(this).moveTrack(uri, direction) },
                        loadPlaylistTrack = { uri, deck -> copyAudioToCache(Uri.parse(uri), deck) },
                        readJournal = { DiagnosticJournal.read() },
                        clearJournal = { DiagnosticJournal.clear() },
                        copyJournal = {
                            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText(
                                    "BPM-DSK Studio Pro - Journal de diagnostic",
                                    DiagnosticJournal.read()
                                )
                            )
                            Toast.makeText(this, "Journal copié. Collez-le directement dans la conversation.", Toast.LENGTH_LONG).show()
                            DiagnosticJournal.write("INFO", "Journal de diagnostic copié dans le presse-papiers.")
                        }
                    )
                }
            }
        }
    }

    private fun copyAudioToCache(uri: Uri, deckIndex: Int): Pair<String, String> {
        val displayName = contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameIndex >= 0) cursor.getString(nameIndex) else null
        } ?: "Audio sélectionné"

        val extension = displayName.substringAfterLast('.', "audio").let {
            if (it.length in 2..8) it else "audio"
        }
        val target = File(cacheDir, "deck_${if (deckIndex == 0) "A" else "B"}.$extension")
        contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Impossible d'ouvrir le fichier sélectionné." }
            target.outputStream().use { output -> input.copyTo(output) }
        }
        DiagnosticJournal.write("INFO", "Fichier copié : ${displayName}; taille=${target.length()} octets.")
        return target.absolutePath to displayName
    }

    override fun onStop() {
        // Do not stop JUCE here: Android invokes onStop when the document
        // picker opens and when the user briefly switches apps.
        DiagnosticJournal.write("INFO", "onStop : interface en arrière-plan; moteur audio laissé au service de lecture.")
        super.onStop()
    }

    private fun startAudioPlaybackService(deckIndex: Int, trackTitle: String) {
        ContextCompat.startForegroundService(
            this,
            Intent(this, AudioPlaybackService::class.java)
                .setAction(AudioPlaybackService.ACTION_START)
                .putExtra(AudioPlaybackService.EXTRA_DECK_INDEX, deckIndex)
                .putExtra(AudioPlaybackService.EXTRA_TRACK_TITLE, trackTitle)
        )
        DiagnosticJournal.write("INFO", "Service Android mediaPlayback demandé.")
    }

    private fun stopAudioPlaybackServiceIfIdle() {
        // Keep the foreground service alive while either deck is actually playing.
        // A loaded-but-paused deck must not keep the media service running forever.
        val deckAPlaying = runCatching { AudioBridge.nativeIsDeckPlaying(0) }.getOrDefault(false)
        val deckBPlaying = runCatching { AudioBridge.nativeIsDeckPlaying(1) }.getOrDefault(false)
        if (!deckAPlaying && !deckBPlaying) {
            stopService(Intent(this, AudioPlaybackService::class.java))
            DiagnosticJournal.write("INFO", "Aucun Deck en lecture : arrêt du service mediaPlayback demandé.")
        }
    }
}

@Composable
private fun DeckStudioScreen(
    engineVersion: String,
    initializationMessage: String,
    onStartPlaybackService: (Int, String) -> Unit,
    onStopPlaybackServiceIfIdle: () -> Unit,
    onInitializeEngine: () -> Pair<String, String>,
    copySelectedAudio: (Uri, Int) -> Pair<String, String>,
    loadSavedPlaylist: () -> List<PlaylistTrack>,
    addPlaylistTrack: (Uri, String) -> List<PlaylistTrack>,
    removePlaylistTrack: (String) -> List<PlaylistTrack>,
    movePlaylistTrack: (String, Int) -> List<PlaylistTrack>,
    loadPlaylistTrack: (String, Int) -> Pair<String, String>,
    readJournal: () -> String,
    clearJournal: () -> Unit,
    copyJournal: () -> Unit
) {
    var status by remember { mutableStateOf(initializationMessage) }
    var deckAName by remember { mutableStateOf("Aucun fichier chargé") }
    var deckBName by remember { mutableStateOf("Aucun fichier chargé") }
    var deckALoaded by remember { mutableStateOf(false) }
    var deckBLoaded by remember { mutableStateOf(false) }
    var deckAPlaying by remember { mutableStateOf(false) }
    var deckBPlaying by remember { mutableStateOf(false) }
    var deckAPosition by remember { mutableFloatStateOf(0f) }
    var deckBPosition by remember { mutableFloatStateOf(0f) }
    var deckADuration by remember { mutableFloatStateOf(0f) }
    var deckBDuration by remember { mutableFloatStateOf(0f) }
    var crossfader by remember { mutableFloatStateOf(0.5f) }
    var selectingDeck by remember { mutableIntStateOf(0) }
    var engineReady by remember { mutableStateOf(false) }
    var showJournal by remember { mutableStateOf(false) }
    var journalContent by remember { mutableStateOf("") }
    val playlist = remember { mutableStateListOf<PlaylistTrack>().apply { addAll(loadSavedPlaylist()) } }

    fun loadPlaylistItem(track: PlaylistTrack, deckIndex: Int) {
        runCatching {
            if (!engineReady || !AudioBridge.nativeIsAudioRunning()) {
                val (version, message) = onInitializeEngine()
                engineReady = !version.startsWith("Échec") &&
                    message.startsWith("Moteur audio prêt") &&
                    AudioBridge.nativeIsAudioRunning()
                if (!engineReady) error(version.ifBlank { message.ifBlank { "Le moteur audio n'a pas pu démarrer." } })
            }
            val (path, name) = loadPlaylistTrack(track.uri, deckIndex)
            val error = AudioBridge.nativeLoadDeck(deckIndex, path)
            if (error.isNotBlank()) error("Deck ${if (deckIndex == 0) "A" else "B"} : $error")
            if (deckIndex == 0) {
                deckAName = name
                deckALoaded = true
                deckAPlaying = false
                deckAPosition = 0f
                deckADuration = AudioBridge.nativeGetDeckDurationSeconds(0).toFloat().coerceAtLeast(0f)
            } else {
                deckBName = name
                deckBLoaded = true
                deckBPlaying = false
                deckBPosition = 0f
                deckBDuration = AudioBridge.nativeGetDeckDurationSeconds(1).toFloat().coerceAtLeast(0f)
            }
            status = "\"$name\" chargé dans le Deck ${if (deckIndex == 0) "A" else "B"}."
            DiagnosticJournal.write("INFO", "Playlist : chargement de ${track.uri} dans Deck $deckIndex.")
        }.onFailure {
            status = "Impossible de charger ce titre : ${it.message.orEmpty()}"
            DiagnosticJournal.write("ERROR", "Échec chargement depuis Playlist : ${it.javaClass.name}: ${it.message}")
        }
    }

    LaunchedEffect(deckAPlaying, deckBPlaying, deckALoaded, deckBLoaded) {
        while (deckAPlaying || deckBPlaying) {
            if (deckALoaded) {
                deckAPlaying = AudioBridge.nativeIsDeckPlaying(0)
                deckAPosition = AudioBridge.nativeGetDeckPositionSeconds(0).toFloat().coerceAtLeast(0f)
                deckADuration = AudioBridge.nativeGetDeckDurationSeconds(0).toFloat().coerceAtLeast(0f)
            }
            if (deckBLoaded) {
                deckBPlaying = AudioBridge.nativeIsDeckPlaying(1)
                deckBPosition = AudioBridge.nativeGetDeckPositionSeconds(1).toFloat().coerceAtLeast(0f)
                deckBDuration = AudioBridge.nativeGetDeckDurationSeconds(1).toFloat().coerceAtLeast(0f)
            }
            delay(250)
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            DiagnosticJournal.write("INFO", "Sélection audio reçue pour Deck ${if (selectingDeck == 0) "A" else "B"}.")
            runCatching {
                // Ensure JUCE and the Android output are ready before the first deck load.
                val (version, message) = onInitializeEngine()
                engineReady = !version.startsWith("Échec") &&
                    message.startsWith("Moteur audio prêt") &&
                    AudioBridge.nativeIsAudioRunning()
                if (!engineReady) {
                    error(version.ifBlank { message.ifBlank { "Le moteur audio n'a pas pu démarrer." } })
                }
                val (path, name) = copySelectedAudio(uri, selectingDeck)
                val error = AudioBridge.nativeLoadDeck(selectingDeck, path)
                DiagnosticJournal.write(if (error.isBlank()) "INFO" else "ERROR", "nativeLoadDeck(${selectingDeck}) : ${error.ifBlank { "OK" }}")
                if (error.isNotBlank()) error("Deck ${if (selectingDeck == 0) "A" else "B"} : $error")
                if (selectingDeck == 0) {
                    deckAName = name
                    deckALoaded = true
                    deckAPlaying = false
                    deckAPosition = 0f
                    deckADuration = AudioBridge.nativeGetDeckDurationSeconds(0).toFloat().coerceAtLeast(0f)
                } else {
                    deckBName = name
                    deckBLoaded = true
                    deckBPlaying = false
                    deckBPosition = 0f
                    deckBDuration = AudioBridge.nativeGetDeckDurationSeconds(1).toFloat().coerceAtLeast(0f)
                }
                playlist.clear()
                playlist.addAll(addPlaylistTrack(uri, name))
                status = "Fichier chargé dans le Deck ${if (selectingDeck == 0) "A" else "B"} ; ajouté à la Playlist."
            }.onFailure {
                DiagnosticJournal.write("ERROR", "Échec chargement Deck : ${it.javaClass.name}: ${it.message}; ${it.stackTraceToString()}")
                status = "Erreur de chargement : ${it.message.orEmpty()}"
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 430.dp
        Column(
            modifier = Modifier.fillMaxSize().padding(
                horizontal = if (compact) 6.dp else 20.dp,
                vertical = if (compact) 4.dp else 14.dp
            ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "BPM-DSK STUDIO PRO",
                        color = Color(0xFFFFC247),
                        fontSize = if (compact) 15.sp else 23.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                    Text(
                        if (compact) "DOUBLE DECK · JUCE 9" else "JUCE 9 · Double Deck Android",
                        color = Color.LightGray,
                        fontSize = if (compact) 9.sp else 12.sp,
                        maxLines = 1
                    )
                }
                if (compact) {
                    CompactHeaderAction("INIT", onClick = {
                        val (version, message) = onInitializeEngine()
                        engineReady = !version.startsWith("Échec") && message.startsWith("Moteur audio prêt")
                        status = when {
                            version.startsWith("Échec") -> version
                            message.isNotBlank() -> message
                            else -> version
                        }
                    }, accent = Color(0xFFFFC247))
                    Spacer(Modifier.width(4.dp))
                    CompactHeaderAction("LOGS", onClick = {
                        journalContent = readJournal()
                        showJournal = true
                    }, accent = Color(0xFF42D6C5))
                } else {
                    Text("ENGINE 0.5", color = Color(0xFF42D6C5), fontWeight = FontWeight.Bold)
                }
            }

            if (!compact) {
                Text(engineVersion, color = Color.LightGray, fontSize = 11.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val (version, message) = onInitializeEngine()
                        engineReady = !version.startsWith("Échec") && message.startsWith("Moteur audio prêt")
                        status = when {
                            version.startsWith("Échec") -> version
                            message.isNotBlank() -> message
                            else -> version
                        }
                    }, modifier = Modifier.weight(1.4f)) { Text("INITIALISER LE MOTEUR AUDIO") }
                    OutlinedButton(onClick = {
                        journalContent = readJournal()
                        showJournal = true
                    }, modifier = Modifier.weight(1f)) { Text("JOURNAL LOGS") }
                }
            }

            Row(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 12.dp)
            ) {
                DeckPanel(
                    modifier = Modifier.weight(1f),
                    title = "DECK A",
                    fileName = deckAName,
                    loaded = deckALoaded,
                    playing = deckAPlaying,
                    positionSeconds = deckAPosition,
                    durationSeconds = deckADuration,
                    onSeek = { value -> AudioBridge.nativeSeekDeck(0, value.toDouble()); deckAPosition = value },
                    accent = Color(0xFFFFC247),
                    compact = compact,
                    onLoad = {
                        selectingDeck = 0
                        filePicker.launch(arrayOf("audio/*"))
                    },
                    onPlay = {
                        val error = AudioBridge.nativePlayDeck(0)
                        DiagnosticJournal.write(if (error.isBlank()) "INFO" else "ERROR", "PLAY Deck A : ${error.ifBlank { "OK" }}")
                        if (error.isBlank()) {
                            deckAPlaying = true
                            onStartPlaybackService(0, deckAName)
                            status = "Deck A en lecture."
                        } else status = "Deck A : $error"
                    },
                    onPause = {
                        AudioBridge.nativePauseDeck(0)
                        DiagnosticJournal.write("INFO", "PAUSE Deck A.")
                        deckAPlaying = false
                        onStopPlaybackServiceIfIdle()
                        status = "Deck A en pause."
                    },
                    onStop = {
                        AudioBridge.nativeStopDeck(0)
                        DiagnosticJournal.write("INFO", "STOP Deck A.")
                        deckAPlaying = false
                        onStopPlaybackServiceIfIdle()
                        status = "Deck A arrêté."
                    }
                )
                DeckPanel(
                    modifier = Modifier.weight(1f),
                    title = "DECK B",
                    fileName = deckBName,
                    loaded = deckBLoaded,
                    playing = deckBPlaying,
                    positionSeconds = deckBPosition,
                    durationSeconds = deckBDuration,
                    onSeek = { value -> AudioBridge.nativeSeekDeck(1, value.toDouble()); deckBPosition = value },
                    accent = Color(0xFF42D6C5),
                    compact = compact,
                    onLoad = {
                        selectingDeck = 1
                        filePicker.launch(arrayOf("audio/*"))
                    },
                    onPlay = {
                        val error = AudioBridge.nativePlayDeck(1)
                        DiagnosticJournal.write(if (error.isBlank()) "INFO" else "ERROR", "PLAY Deck B : ${error.ifBlank { "OK" }}")
                        if (error.isBlank()) {
                            deckBPlaying = true
                            onStartPlaybackService(1, deckBName)
                            status = "Deck B en lecture."
                        } else status = "Deck B : $error"
                    },
                    onPause = {
                        AudioBridge.nativePauseDeck(1)
                        DiagnosticJournal.write("INFO", "PAUSE Deck B.")
                        deckBPlaying = false
                        onStopPlaybackServiceIfIdle()
                        status = "Deck B en pause."
                    },
                    onStop = {
                        AudioBridge.nativeStopDeck(1)
                        DiagnosticJournal.write("INFO", "STOP Deck B.")
                        deckBPlaying = false
                        onStopPlaybackServiceIfIdle()
                        status = "Deck B arrêté."
                    }
                )
            }

            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("PLAYLIST", color = Color(0xFFFFC247), fontWeight = FontWeight.Bold, fontSize = if (compact) 10.sp else 13.sp)
                        Text("${playlist.size} TITRES · AUTO-SAUVEGARDE", color = Color.LightGray, fontSize = 8.sp)
                    }
                    if (playlist.isEmpty()) {
                        Text("Chargez un morceau avec LOAD pour l'ajouter à votre Playlist.", color = Color.LightGray, fontSize = 9.sp)
                    } else {
                        Column(Modifier.fillMaxWidth().heightIn(max = if (compact) 48.dp else 72.dp).verticalScroll(rememberScrollState())) {
                            playlist.forEachIndexed { index, track ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${index + 1}. ${track.title}", color = Color.White, fontSize = 9.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                    TextButton(enabled = index > 0, onClick = {
                                        playlist.clear()
                                        playlist.addAll(movePlaylistTrack(track.uri, -1))
                                    }, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)) {
                                        Text("↑", color = if (index > 0) Color.White else Color.DarkGray, fontSize = 10.sp)
                                    }
                                    TextButton(enabled = index < playlist.lastIndex, onClick = {
                                        playlist.clear()
                                        playlist.addAll(movePlaylistTrack(track.uri, 1))
                                    }, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)) {
                                        Text("↓", color = if (index < playlist.lastIndex) Color.White else Color.DarkGray, fontSize = 10.sp)
                                    }
                                    TextButton(onClick = { loadPlaylistItem(track, 0) }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                                        Text("A", color = Color(0xFFFFC247), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    }
                                    TextButton(onClick = { loadPlaylistItem(track, 1) }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                                        Text("B", color = Color(0xFF42D6C5), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    }
                                    TextButton(onClick = {
                                        playlist.clear()
                                        playlist.addAll(removePlaylistTrack(track.uri))
                                        status = "Titre retiré de la Playlist. Le fichier original reste intact."
                                    }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                                        Text("RETIRER", color = Color(0xFFFF8A80), fontSize = 8.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(
                    horizontal = if (compact) 10.dp else 18.dp,
                    vertical = if (compact) 2.dp else 10.dp
                )) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("CROSSFADER", color = Color(0xFFFFC247), fontWeight = FontWeight.Bold, fontSize = if (compact) 10.sp else 14.sp)
                        Text("A                                      B", color = Color.LightGray, fontSize = if (compact) 9.sp else 12.sp)
                    }
                    Slider(
                        value = crossfader,
                        onValueChange = {
                            crossfader = it
                            if (engineReady) {
                                AudioBridge.nativeSetCrossfader(it)
                                DiagnosticJournal.write("DEBUG", "Crossfader=$it")
                            } else {
                                DiagnosticJournal.write("WARN", "Crossfader ignoré : moteur non initialisé.")
                            }
                        },
                        modifier = Modifier.height(if (compact) 28.dp else 40.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFFFFC247),
                            activeTrackColor = Color(0xFFFFC247),
                            inactiveTrackColor = Color.DarkGray
                        )
                    )
                }
            }
            if (!compact) {
                Text(status, color = Color.LightGray, fontSize = 12.sp, maxLines = 2)
            }
        }
    }

    if (showJournal) {
        AlertDialog(
            onDismissRequest = { showJournal = false },
            title = { Text("JOURNAL DES LOGS") },
            text = {
                Text(
                    journalContent.ifBlank { "Aucun événement enregistré." },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = Color(0xFFD5E1E8),
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                TextButton(onClick = { showJournal = false }) { Text("FERMER") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = copyJournal) { Text("COPIER LE JOURNAL") }
                    TextButton(onClick = {
                        clearJournal()
                        journalContent = readJournal()
                    }) { Text("EFFACER") }
                }
            },
            containerColor = Color(0xFF1A2029),
            titleContentColor = Color(0xFFFFC247),
            textContentColor = Color.White
        )
    }
}

@Composable
private fun CompactHeaderAction(
    label: String,
    onClick: () -> Unit,
    accent: Color
) {
    Box(
        modifier = Modifier
            .width(48.dp)
            .height(30.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(7.dp))
            .background(accent.copy(alpha = 0.16f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DeckPanel(
    modifier: Modifier,
    title: String,
    fileName: String,
    loaded: Boolean,
    playing: Boolean,
    positionSeconds: Float,
    durationSeconds: Float,
    onSeek: (Float) -> Unit,
    accent: Color,
    compact: Boolean,
    onLoad: () -> Unit,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit
) {
    Card(
        modifier = modifier.fillMaxHeight(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        if (compact) {
            Column(
                Modifier.fillMaxSize().padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = accent, fontSize = 12.sp, fontWeight = FontWeight.Black)
                    Text(
                        if (playing) "PLAY" else if (loaded) "READY" else "EMPTY",
                        color = if (playing) Color(0xFF42D6C5) else Color.LightGray,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    fileName,
                    color = Color.White,
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatDeckTime(positionSeconds), color = Color.LightGray, fontSize = 8.sp)
                    Text(formatDeckTime(durationSeconds), color = Color.LightGray, fontSize = 8.sp)
                }
                Slider(value = positionSeconds.coerceIn(0f, durationSeconds.coerceAtLeast(0.01f)), onValueChange = onSeek, valueRange = 0f..durationSeconds.coerceAtLeast(0.01f), enabled = loaded && durationSeconds > 0f, modifier = Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    CompactDeckAction("LOAD", accent, true, onLoad, Modifier.weight(1f))
                    CompactDeckAction("PLAY", accent, loaded && !playing, onPlay, Modifier.weight(1f))
                    CompactDeckAction("PAUSE", accent, playing, onPause, Modifier.weight(1f))
                    CompactDeckAction("STOP", accent, loaded, onStop, Modifier.weight(1f))
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text(title, color = accent, fontSize = 20.sp, fontWeight = FontWeight.Black)
                Text(
                    if (playing) "LECTURE" else if (loaded) "PRÊT" else "VIDE",
                    color = if (playing) Color(0xFF42D6C5) else Color.LightGray,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(fileName, color = Color.White, fontSize = 13.sp, maxLines = 2, minLines = 2)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatDeckTime(positionSeconds), color = Color.LightGray, fontSize = 11.sp)
                    Text(formatDeckTime(durationSeconds), color = Color.LightGray, fontSize = 11.sp)
                }
                Slider(value = positionSeconds.coerceIn(0f, durationSeconds.coerceAtLeast(0.01f)), onValueChange = onSeek, valueRange = 0f..durationSeconds.coerceAtLeast(0.01f), enabled = loaded && durationSeconds > 0f)
                Spacer(Modifier.weight(1f))
                Button(onClick = onLoad, modifier = Modifier.fillMaxWidth()) { Text("CHARGER AUDIO") }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = onPlay, enabled = loaded && !playing, modifier = Modifier.weight(1f)) { Text("PLAY") }
                    OutlinedButton(onClick = onPause, enabled = playing, modifier = Modifier.weight(1f)) { Text("PAUSE") }
                    OutlinedButton(onClick = onStop, enabled = loaded, modifier = Modifier.weight(1f)) { Text("STOP") }
                }
            }
        }
    }
}

@Composable
private fun CompactDeckAction(
    label: String,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(30.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .background(if (enabled) accent.copy(alpha = 0.16f) else Color.DarkGray.copy(alpha = 0.45f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (enabled) accent else Color.Gray, fontSize = 8.sp, fontWeight = FontWeight.Bold)
    }
}


private fun formatDeckTime(seconds: Float): String {
    val total = seconds.toInt().coerceAtLeast(0)
    return "%02d:%02d".format(total / 60, total % 60)
}
