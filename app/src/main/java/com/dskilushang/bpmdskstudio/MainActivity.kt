package com.dskilushang.bpmdskstudio

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.dskilushang.bpmdskstudio.audio.AudioBridge
import com.dskilushang.bpmdskstudio.diagnostics.DiagnosticJournal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    private val activeCacheFiles = arrayOfNulls<File>(2)
    private val cacheSlotCounters = intArrayOf(0, 0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DiagnosticJournal.initialize(this)
        DiagnosticJournal.write("INFO", "MainActivity onCreate.")
        cleanupStaleDeckCacheIfIdle()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4202)
        }

        val initializationMessage = "Prêt · Initialisez l'audio ou chargez un titre (Deck A / B)."

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = DeckAAccent,
                    secondary = DeckBAccent,
                    background = ConsoleBg,
                    surface = PanelSurface
                )
            ) {
                Surface(Modifier.fillMaxSize(), color = ConsoleBg) {
                    DeckStudioScreen(
                        initializationMessage = initializationMessage,
                        onStartPlaybackService = { deck, title -> startAudioPlaybackService(deck, title) },
                        onStopPlaybackServiceIfIdle = { stopAudioPlaybackServiceIfIdle() },
                        onInitializeEngine = { initializeNativeAudio() },
                        copySelectedAudio = { uri, deck -> copyAudioToCache(uri, deck) },
                        onDeckFileCommitted = { deck, newPath -> commitDeckCacheFile(deck, newPath) },
                        loadSavedPlaylist = { MusicLibraryStore(this).getPlaylist() },
                        addPlaylistTrack = { uri, title ->
                            runCatching {
                                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }.onFailure {
                                DiagnosticJournal.write("WARN", "Permission persistante URI refusée : ${it.message}")
                            }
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
                            Toast.makeText(this, "Journal copié dans le presse-papiers.", Toast.LENGTH_LONG).show()
                            DiagnosticJournal.write("INFO", "Journal de diagnostic copié dans le presse-papiers.")
                        }
                    )
                }
            }
        }
    }

    private fun initializeNativeAudio(): Pair<String, String> {
        DiagnosticJournal.write("INFO", "Initialisation moteur audio demandée.")
        return runCatching {
            val message = AudioBridge.initializeEngine(this)
            val running = AudioBridge.nativeIsAudioRunning()
            DiagnosticJournal.write(if (running) "INFO" else "ERROR", "État moteur audio=$running; résultat=$message")
            val version = if (running) AudioBridge.nativeGetEngineVersion() else "Échec : sortie audio non démarrée."
            version to message
        }.getOrElse {
            DiagnosticJournal.write("ERROR", "Échec initialisation : ${it.javaClass.name}: ${it.message}; ${it.stackTraceToString()}")
            "Échec JUCE/JNI : ${it.javaClass.simpleName}: ${it.message.orEmpty()}" to ""
        }
    }

    private fun copyAudioToCache(uri: Uri, deckIndex: Int): Pair<String, String> {
        val displayName = contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameIndex >= 0) cursor.getString(nameIndex) else null
        } ?: "Audio sélectionné"

        val extension = displayName.substringAfterLast('.', "audio")
            .lowercase()
            .filter { it.isLetterOrDigit() }
            .let { if (it.length in 2..8) it else "audio" }

        val slot = synchronized(cacheSlotCounters) {
            cacheSlotCounters[deckIndex] = (cacheSlotCounters[deckIndex] + 1) % 2
            cacheSlotCounters[deckIndex]
        }
        val target = File(cacheDir, "deck_${if (deckIndex == 0) "A" else "B"}_$slot.$extension")
        contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Impossible d'ouvrir le fichier sélectionné." }
            target.outputStream().use { output -> input.copyTo(output) }
        }
        DiagnosticJournal.write("INFO", "Fichier copié : $displayName; taille=${target.length()} octets.")
        return target.absolutePath to displayName
    }

    private fun cleanupStaleDeckCacheIfIdle() {
        val anyLoaded = AudioBridge.isSubsystemInitialized() &&
            (runCatching { AudioBridge.nativeIsDeckLoaded(0) }.getOrDefault(false) ||
                runCatching { AudioBridge.nativeIsDeckLoaded(1) }.getOrDefault(false))
        if (anyLoaded) return
        cacheDir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.startsWith("deck_A") || file.name.startsWith("deck_B"))) {
                runCatching { file.delete() }
            }
        }
    }

    private fun commitDeckCacheFile(deckIndex: Int, newPath: String) {
        val newFile = File(newPath)
        val previous = activeCacheFiles[deckIndex]
        activeCacheFiles[deckIndex] = newFile
        if (previous != null && previous.absolutePath != newFile.absolutePath) {
            runCatching { previous.delete() }
        }
    }

    override fun onStop() {
        DiagnosticJournal.write("INFO", "onStop : interface en arrière-plan; moteur audio conservé.")
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing && !isChangingConfigurations) {
            stopService(Intent(this, AudioPlaybackService::class.java))
            if (AudioBridge.isSubsystemInitialized()) {
                runCatching { AudioBridge.nativeShutdown() }
            }
            for (i in activeCacheFiles.indices) {
                activeCacheFiles[i]?.let { file -> runCatching { file.delete() } }
                activeCacheFiles[i] = null
            }
        }
        super.onDestroy()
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
        if (!AudioBridge.isSubsystemInitialized()) return
        val deckAPlaying = runCatching { AudioBridge.nativeIsDeckPlaying(0) }.getOrDefault(false)
        val deckBPlaying = runCatching { AudioBridge.nativeIsDeckPlaying(1) }.getOrDefault(false)
        if (!deckAPlaying && !deckBPlaying) {
            stopService(Intent(this, AudioPlaybackService::class.java))
            DiagnosticJournal.write("INFO", "Aucun Deck en lecture : arrêt du service mediaPlayback demandé.")
        }
    }
}

private data class DeckUiState(
    val fileName: String = "Aucun fichier chargé",
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val playing: Boolean = false,
    val positionSeconds: Float = 0f,
    val durationSeconds: Float = 0f,
    val cueSeconds: Float = 0f
)

@Composable
private fun DeckStudioScreen(
    initializationMessage: String,
    onStartPlaybackService: (Int, String) -> Unit,
    onStopPlaybackServiceIfIdle: () -> Unit,
    onInitializeEngine: () -> Pair<String, String>,
    copySelectedAudio: (Uri, Int) -> Pair<String, String>,
    onDeckFileCommitted: (Int, String) -> Unit,
    loadSavedPlaylist: () -> List<PlaylistTrack>,
    addPlaylistTrack: (Uri, String) -> List<PlaylistTrack>,
    removePlaylistTrack: (String) -> List<PlaylistTrack>,
    movePlaylistTrack: (String, Int) -> List<PlaylistTrack>,
    loadPlaylistTrack: (String, Int) -> Pair<String, String>,
    readJournal: () -> String,
    clearJournal: () -> Unit,
    copyJournal: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf(initializationMessage) }
    var engineVersion by remember { mutableStateOf("JUCE 9.0.6 · Android") }
    var engineReady by remember { mutableStateOf(false) }

    var deckA by remember { mutableStateOf(DeckUiState()) }
    var deckB by remember { mutableStateOf(DeckUiState()) }
    var mixerState by remember { mutableStateOf(MixerConsoleState()) }

    var selectingDeck by remember { mutableIntStateOf(0) }
    var showJournal by remember { mutableStateOf(false) }
    var journalContent by remember { mutableStateOf("") }
    val playlist = remember { mutableStateListOf<PlaylistTrack>().apply { addAll(loadSavedPlaylist()) } }

    fun applyMixerSettingsToNative(state: MixerConsoleState) {
        if (!AudioBridge.isSubsystemInitialized()) return
        AudioBridge.nativeSetDeckVolume(0, state.deckAVolume)
        AudioBridge.nativeSetDeckVolume(1, state.deckBVolume)
        AudioBridge.nativeSetMasterVolume(state.masterVolume)
        AudioBridge.nativeSetCrossfader(state.crossfader)
        AudioBridge.nativeSetDeckGainDb(0, state.deckAEq.gainDb)
        AudioBridge.nativeSetDeckEq(0, 0, state.deckAEq.lowDb)
        AudioBridge.nativeSetDeckEq(0, 1, state.deckAEq.midDb)
        AudioBridge.nativeSetDeckEq(0, 2, state.deckAEq.highDb)
        AudioBridge.nativeSetDeckGainDb(1, state.deckBEq.gainDb)
        AudioBridge.nativeSetDeckEq(1, 0, state.deckBEq.lowDb)
        AudioBridge.nativeSetDeckEq(1, 1, state.deckBEq.midDb)
        AudioBridge.nativeSetDeckEq(1, 2, state.deckBEq.highDb)
    }

    suspend fun ensureEngineReady(): Boolean {
        if (engineReady && AudioBridge.isSubsystemInitialized() && AudioBridge.nativeIsAudioRunning()) {
            return true
        }
        val (version, message) = withContext(Dispatchers.IO) { onInitializeEngine() }
        val ok = !version.startsWith("Échec") &&
            message.startsWith("Moteur audio prêt") &&
            AudioBridge.isSubsystemInitialized() &&
            AudioBridge.nativeIsAudioRunning()
        engineReady = ok
        if (ok) {
            engineVersion = version
            applyMixerSettingsToNative(mixerState)
            status = message
        } else {
            status = version.ifBlank { message.ifBlank { "Le moteur audio n'a pas pu démarrer." } }
        }
        return ok
    }

    fun updateDeckState(deckIndex: Int, transform: (DeckUiState) -> DeckUiState) {
        if (deckIndex == 0) deckA = transform(deckA) else deckB = transform(deckB)
    }

    fun loadAudioAsync(
        deckIndex: Int,
        addToPlaylistUri: Uri?,
        copyBlock: () -> Pair<String, String>
    ) {
        scope.launch {
            updateDeckState(deckIndex) { it.copy(loading = true) }
            status = "Chargement Deck ${if (deckIndex == 0) "A" else "B"}…"
            runCatching {
                if (!ensureEngineReady()) error(status)
                val (path, name, duration) = withContext(Dispatchers.IO) {
                    val (copiedPath, displayName) = copyBlock()
                    val error = AudioBridge.nativeLoadDeck(deckIndex, copiedPath)
                    DiagnosticJournal.write(if (error.isBlank()) "INFO" else "ERROR", "nativeLoadDeck($deckIndex) : ${error.ifBlank { "OK" }}")
                    if (error.isNotBlank()) {
                        runCatching { File(copiedPath).delete() }
                        error("Deck ${if (deckIndex == 0) "A" else "B"} : $error")
                    }
                    onDeckFileCommitted(deckIndex, copiedPath)
                    val len = AudioBridge.nativeGetDeckDurationSeconds(deckIndex).toFloat().coerceAtLeast(0f)
                    Triple(copiedPath, displayName, len)
                }
                updateDeckState(deckIndex) {
                    DeckUiState(
                        fileName = name,
                        loaded = true,
                        loading = false,
                        playing = false,
                        positionSeconds = 0f,
                        durationSeconds = duration,
                        cueSeconds = 0f
                    )
                }
                if (addToPlaylistUri != null) {
                    val updated = withContext(Dispatchers.IO) { addPlaylistTrack(addToPlaylistUri, name) }
                    playlist.clear()
                    playlist.addAll(updated)
                }
                onStopPlaybackServiceIfIdle()
                status = "\"$name\" prêt dans Deck ${if (deckIndex == 0) "A" else "B"}."
                DiagnosticJournal.write("INFO", "Deck $deckIndex chargé ($path).")
            }.onFailure { err ->
                updateDeckState(deckIndex) { it.copy(loading = false) }
                DiagnosticJournal.write("ERROR", "Échec chargement Deck $deckIndex : ${err.javaClass.name}: ${err.message}")
                status = "Erreur chargement : ${err.message.orEmpty()}"
            }
        }
    }

    // Continuous synchronization with native engine (VU meters, Auto Fade, MediaSession, track end)
    LaunchedEffect(engineReady) {
        var wasAnyPlaying = false
        var wasFading = false
        while (engineReady) {
            val running = AudioBridge.isSubsystemInitialized() && AudioBridge.nativeIsAudioRunning()
            if (!running) {
                engineReady = false
                break
            }
            val aPlaying = AudioBridge.nativeIsDeckPlaying(0)
            val bPlaying = AudioBridge.nativeIsDeckPlaying(1)
            val fading = AudioBridge.nativeIsAutoFadeActive()

            if (deckA.loaded) {
                deckA = deckA.copy(
                    playing = aPlaying,
                    positionSeconds = AudioBridge.nativeGetDeckPositionSeconds(0).toFloat().coerceAtLeast(0f),
                    durationSeconds = AudioBridge.nativeGetDeckDurationSeconds(0).toFloat().coerceAtLeast(0f),
                    cueSeconds = AudioBridge.nativeGetDeckCueSeconds(0).toFloat().coerceAtLeast(0f)
                )
            }
            if (deckB.loaded) {
                deckB = deckB.copy(
                    playing = bPlaying,
                    positionSeconds = AudioBridge.nativeGetDeckPositionSeconds(1).toFloat().coerceAtLeast(0f),
                    durationSeconds = AudioBridge.nativeGetDeckDurationSeconds(1).toFloat().coerceAtLeast(0f),
                    cueSeconds = AudioBridge.nativeGetDeckCueSeconds(1).toFloat().coerceAtLeast(0f)
                )
            }

            val syncCrossfader = fading || wasFading
            mixerState = mixerState.copy(
                crossfader = if (syncCrossfader) AudioBridge.nativeGetCrossfader() else mixerState.crossfader,
                autoFadeActive = fading,
                deckALevel = AudioBridge.nativeGetDeckLevel(0),
                deckBLevel = AudioBridge.nativeGetDeckLevel(1),
                masterLevel = AudioBridge.nativeGetMasterLevel()
            )

            val anyPlaying = aPlaying || bPlaying
            if (wasAnyPlaying && !anyPlaying) {
                onStopPlaybackServiceIfIdle()
            }
            wasAnyPlaying = anyPlaying
            wasFading = fading

            delay(if (anyPlaying || fading) 65L else 300L)
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val targetDeck = selectingDeck
            DiagnosticJournal.write("INFO", "Sélection audio reçue pour Deck ${if (targetDeck == 0) "A" else "B"}.")
            loadAudioAsync(targetDeck, addToPlaylistUri = uri) { copySelectedAudio(uri, targetDeck) }
        }
    }

    fun handleDeckPlay(deckIndex: Int) {
        val error = AudioBridge.nativePlayDeck(deckIndex)
        val label = if (deckIndex == 0) "A" else "B"
        DiagnosticJournal.write(if (error.isBlank()) "INFO" else "ERROR", "PLAY Deck $label : ${error.ifBlank { "OK" }}")
        if (error.isBlank()) {
            val currentPos = AudioBridge.nativeGetDeckPositionSeconds(deckIndex).toFloat().coerceAtLeast(0f)
            updateDeckState(deckIndex) { it.copy(playing = true, positionSeconds = currentPos) }
            val title = if (deckIndex == 0) deckA.fileName else deckB.fileName
            onStartPlaybackService(deckIndex, title)
            status = "Deck $label en lecture."
        } else {
            status = "Deck $label : $error"
        }
    }

    fun handleDeckPause(deckIndex: Int) {
        AudioBridge.nativePauseDeck(deckIndex)
        val label = if (deckIndex == 0) "A" else "B"
        DiagnosticJournal.write("INFO", "PAUSE Deck $label.")
        updateDeckState(deckIndex) { it.copy(playing = false) }
        onStopPlaybackServiceIfIdle()
        status = "Deck $label en pause."
    }

    fun handleDeckStop(deckIndex: Int) {
        AudioBridge.nativeStopDeck(deckIndex)
        val label = if (deckIndex == 0) "A" else "B"
        DiagnosticJournal.write("INFO", "STOP Deck $label.")
        updateDeckState(deckIndex) { it.copy(playing = false, positionSeconds = 0f) }
        onStopPlaybackServiceIfIdle()
        status = "Deck $label arrêté (00:00)."
    }

    fun handleDeckCue(deckIndex: Int) {
        val cuePos = AudioBridge.nativeCueDeck(deckIndex).toFloat().coerceAtLeast(0f)
        val playing = AudioBridge.nativeIsDeckPlaying(deckIndex)
        val label = if (deckIndex == 0) "A" else "B"
        updateDeckState(deckIndex) {
            it.copy(
                playing = playing,
                cueSeconds = cuePos,
                positionSeconds = if (!playing) AudioBridge.nativeGetDeckPositionSeconds(deckIndex).toFloat().coerceAtLeast(0f) else it.positionSeconds
            )
        }
        onStopPlaybackServiceIfIdle()
        status = "Deck $label · CUE à ${DjConsoleMath.formatDeckTime(cuePos)}."
    }

    fun handleDeckCup(deckIndex: Int) {
        val error = AudioBridge.nativeCupDeck(deckIndex)
        val label = if (deckIndex == 0) "A" else "B"
        DiagnosticJournal.write(if (error.isBlank()) "INFO" else "ERROR", "CUP Deck $label : ${error.ifBlank { "OK" }}")
        if (error.isBlank()) {
            val cuePos = AudioBridge.nativeGetDeckCueSeconds(deckIndex).toFloat().coerceAtLeast(0f)
            updateDeckState(deckIndex) { it.copy(playing = true, positionSeconds = cuePos) }
            val title = if (deckIndex == 0) deckA.fileName else deckB.fileName
            onStartPlaybackService(deckIndex, title)
            status = "Deck $label · CUP depuis ${DjConsoleMath.formatDeckTime(cuePos)}."
        } else {
            status = "Deck $label : $error"
        }
    }

    fun handleDeckGainChange(deckIndex: Int, gainDb: Float) {
        val clamped = gainDb.coerceIn(-12f, 12f)
        mixerState = if (deckIndex == 0) {
            mixerState.copy(deckAEq = mixerState.deckAEq.copy(gainDb = clamped))
        } else {
            mixerState.copy(deckBEq = mixerState.deckBEq.copy(gainDb = clamped))
        }
        if (engineReady) AudioBridge.nativeSetDeckGainDb(deckIndex, clamped)
    }

    fun handleDeckEqChange(deckIndex: Int, band: Int, gainDb: Float) {
        val clamped = gainDb.coerceIn(-18f, 12f)
        fun DeckEqState.withBand() = when (band) {
            0 -> copy(lowDb = clamped)
            1 -> copy(midDb = clamped)
            else -> copy(highDb = clamped)
        }
        mixerState = if (deckIndex == 0) {
            mixerState.copy(deckAEq = mixerState.deckAEq.withBand())
        } else {
            mixerState.copy(deckBEq = mixerState.deckBEq.withBand())
        }
        if (engineReady) AudioBridge.nativeSetDeckEq(deckIndex, band, clamped)
    }

    fun handleResetEq() {
        mixerState = mixerState.copy(deckAEq = DeckEqState(), deckBEq = DeckEqState())
        if (engineReady) {
            for (deck in 0..1) {
                AudioBridge.nativeSetDeckGainDb(deck, 0f)
                for (band in 0..2) AudioBridge.nativeSetDeckEq(deck, band, 0f)
            }
        }
        status = "EQ & Gain réinitialisés à 0 dB."
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        val compact = maxHeight < 450.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    horizontal = if (compact) 6.dp else 14.dp,
                    vertical = if (compact) 4.dp else 10.dp
                ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)
        ) {
            // Top Console Header (Always shows live status message!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 26.dp else 34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(PanelSurface)
                    .border(1.dp, PanelBorder, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "BPM-DSK STUDIO PRO",
                    color = DeckAAccent,
                    fontSize = if (compact) 11.sp else 14.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1
                )
                Box(Modifier.width(1.dp).height(14.dp).background(PanelBorder))
                Text(
                    status,
                    color = Color(0xFFD5E1EC),
                    fontSize = if (compact) 9.sp else 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!compact) {
                    Text(engineVersion, color = Color(0xFF7D8FA3), fontSize = 9.sp, maxLines = 1)
                }
                MiniPillButton(
                    label = if (engineReady) "AUDIO OK" else "INIT AUDIO",
                    active = engineReady,
                    accent = if (engineReady) Color(0xFF2ECC71) else DeckAAccent,
                    height = if (compact) 20.dp else 24.dp,
                    onClick = { scope.launch { ensureEngineReady() } }
                )
                MiniPillButton(
                    label = "LOGS",
                    active = false,
                    accent = DeckBAccent,
                    height = if (compact) 20.dp else 24.dp,
                    onClick = {
                        journalContent = readJournal()
                        showJournal = true
                    }
                )
            }

            // Upper Pro Console: DECK A | MIXER CENTRAL | DECK B
            Row(
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)
            ) {
                DeckPanel(
                    title = "DECK A",
                    state = deckA,
                    accent = DeckAAccent,
                    compact = compact,
                    onSeek = { value ->
                        if (engineReady) AudioBridge.nativeSeekDeck(0, value.toDouble())
                        deckA = deckA.copy(positionSeconds = value)
                    },
                    onLoad = {
                        selectingDeck = 0
                        filePicker.launch(arrayOf("audio/*"))
                    },
                    onPlay = { handleDeckPlay(0) },
                    onPause = { handleDeckPause(0) },
                    onStop = { handleDeckStop(0) },
                    onCue = { handleDeckCue(0) },
                    onCup = { handleDeckCup(0) },
                    modifier = Modifier.weight(1f)
                )

                MixerPanel(
                    state = mixerState,
                    compact = compact,
                    onDeckAVolumeChange = { v ->
                        mixerState = mixerState.copy(deckAVolume = v)
                        if (engineReady) AudioBridge.nativeSetDeckVolume(0, v)
                    },
                    onDeckBVolumeChange = { v ->
                        mixerState = mixerState.copy(deckBVolume = v)
                        if (engineReady) AudioBridge.nativeSetDeckVolume(1, v)
                    },
                    onMasterVolumeChange = { v ->
                        mixerState = mixerState.copy(masterVolume = v)
                        if (engineReady) AudioBridge.nativeSetMasterVolume(v)
                    },
                    onCrossfaderChange = { x ->
                        mixerState = mixerState.copy(crossfader = x, autoFadeActive = false)
                        if (engineReady) AudioBridge.nativeSetCrossfader(x)
                    },
                    onAutoFadeTo = { target ->
                        if (engineReady) {
                            AudioBridge.nativeTriggerAutoFade(target, 3.0f)
                            mixerState = mixerState.copy(autoFadeActive = true)
                            status = "Auto Fade vers Deck ${if (target < 0.5f) "A" else "B"} (3s)."
                        } else {
                            status = "Initialisez le moteur audio pour utiliser Auto Fade."
                        }
                    },
                    onDeckGainChange = { deck, db -> handleDeckGainChange(deck, db) },
                    onDeckEqChange = { deck, band, db -> handleDeckEqChange(deck, band, db) },
                    onResetEq = { handleResetEq() },
                    modifier = Modifier.width(if (compact) 204.dp else 268.dp)
                )

                DeckPanel(
                    title = "DECK B",
                    state = deckB,
                    accent = DeckBAccent,
                    compact = compact,
                    onSeek = { value ->
                        if (engineReady) AudioBridge.nativeSeekDeck(1, value.toDouble())
                        deckB = deckB.copy(positionSeconds = value)
                    },
                    onLoad = {
                        selectingDeck = 1
                        filePicker.launch(arrayOf("audio/*"))
                    },
                    onPlay = { handleDeckPlay(1) },
                    onPause = { handleDeckPause(1) },
                    onStop = { handleDeckStop(1) },
                    onCue = { handleDeckCue(1) },
                    onCup = { handleDeckCup(1) },
                    modifier = Modifier.weight(1f)
                )
            }

            // Lower Independent Dual-Pane Modular Workspace
            WorkspaceArea(
                playlist = playlist,
                deckAEq = mixerState.deckAEq,
                deckBEq = mixerState.deckBEq,
                compact = compact,
                onMoveTrack = { uri, direction ->
                    val reordered = movePlaylistTrack(uri, direction)
                    playlist.clear()
                    playlist.addAll(reordered)
                    reordered
                },
                onLoadTrack = { track, deckIndex ->
                    loadAudioAsync(deckIndex, addToPlaylistUri = null) { loadPlaylistTrack(track.uri, deckIndex) }
                },
                onRemoveTrack = { uri ->
                    val updated = removePlaylistTrack(uri)
                    playlist.clear()
                    playlist.addAll(updated)
                    updated
                },
                onDeckGainChange = { deck, db -> handleDeckGainChange(deck, db) },
                onDeckEqChange = { deck, band, db -> handleDeckEqChange(deck, band, db) },
                onResetEq = { handleResetEq() },
                onStatus = { status = it },
                modifier = Modifier.weight(0.42f)
            )
        }
    }

    if (showJournal) {
        AlertDialog(
            onDismissRequest = { showJournal = false },
            title = { Text("JOURNAL DE DIAGNOSTIC") },
            text = {
                Text(
                    journalContent.ifBlank { "Aucun événement enregistré." },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = Color(0xFFD5E1E8),
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                TextButton(onClick = { showJournal = false }) { Text("FERMER") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = copyJournal) { Text("COPIER") }
                    TextButton(onClick = {
                        clearJournal()
                        journalContent = readJournal()
                    }) { Text("EFFACER") }
                }
            },
            containerColor = PanelSurface,
            titleContentColor = DeckAAccent,
            textContentColor = Color.White
        )
    }
}

@Composable
private fun DeckPanel(
    title: String,
    state: DeckUiState,
    accent: Color,
    compact: Boolean,
    onSeek: (Float) -> Unit,
    onLoad: () -> Unit,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onCue: () -> Unit,
    onCup: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(10.dp))
            .background(PanelSurface)
            .border(1.dp, if (state.playing) accent.copy(alpha = 0.65f) else PanelBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = if (compact) 7.dp else 12.dp, vertical = if (compact) 5.dp else 9.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 7.dp)
    ) {
        // Deck Header + Status Badge
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                color = accent,
                fontSize = if (compact) 11.sp else 15.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.6.sp
            )
            val statusLabel = when {
                state.loading -> "LOAD…"
                state.playing -> "PLAY"
                state.loaded -> "READY"
                else -> "EMPTY"
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (state.playing) accent.copy(alpha = 0.22f) else PanelElevated)
                    .border(1.dp, if (state.playing) accent else PanelBorder, RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    statusLabel,
                    color = if (state.playing) accent else Color(0xFF9FB0C2),
                    fontSize = if (compact) 7.sp else 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // BPM Studio inspired dark LCD screen (track title + timers + cue indicator)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF0A0E14))
                .border(1.dp, Color(0xFF232D3B), RoundedCornerShape(6.dp))
                .padding(horizontal = 7.dp, vertical = if (compact) 4.dp else 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                state.fileName,
                color = Color.White,
                fontSize = if (compact) 9.sp else 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${DjConsoleMath.formatDeckTime(state.positionSeconds)} / ${DjConsoleMath.formatDeckTime(state.durationSeconds)}",
                    color = accent,
                    fontFamily = FontFamily.Monospace,
                    fontSize = if (compact) 9.sp else 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "CUE ${DjConsoleMath.formatDeckTime(state.cueSeconds)}",
                    color = if (state.cueSeconds > 0f) DangerAccent else Color(0xFF6B7B8C),
                    fontFamily = FontFamily.Monospace,
                    fontSize = if (compact) 8.sp else 10.sp
                )
            }
        }

        // Custom Seek Bar with Cue Point tick mark
        DjHorizontalSlider(
            value = state.positionSeconds.coerceIn(0f, state.durationSeconds.coerceAtLeast(0.01f)),
            valueRange = 0f..state.durationSeconds.coerceAtLeast(0.01f),
            accent = accent,
            markerValue = if (state.loaded) state.cueSeconds else null,
            enabled = state.loaded && state.durationSeconds > 0f,
            onValueChange = onSeek,
            modifier = Modifier.fillMaxWidth().height(if (compact) 18.dp else 24.dp)
        )

        Spacer(Modifier.weight(1f))

        // Row 1: LOAD | CUE | CUP
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DeckPadButton("LOAD", accent, enabled = !state.loading, highlighted = false, compact = compact, onClick = onLoad, modifier = Modifier.weight(1f))
            DeckPadButton("CUE", DangerAccent, enabled = state.loaded && !state.loading, highlighted = state.cueSeconds > 0f, compact = compact, onClick = onCue, modifier = Modifier.weight(1f))
            DeckPadButton("CUP", accent, enabled = state.loaded && !state.loading, highlighted = false, compact = compact, onClick = onCup, modifier = Modifier.weight(1f))
        }

        // Row 2: PLAY | PAUSE | STOP
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DeckPadButton("PLAY", Color(0xFF2ECC71), enabled = state.loaded && !state.playing && !state.loading, highlighted = state.playing, compact = compact, onClick = onPlay, modifier = Modifier.weight(1f))
            DeckPadButton("PAUSE", accent, enabled = state.playing, highlighted = false, compact = compact, onClick = onPause, modifier = Modifier.weight(1f))
            DeckPadButton("STOP", Color(0xFFB8C5D4), enabled = state.loaded && !state.loading, highlighted = false, compact = compact, onClick = onStop, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun DeckPadButton(
    label: String,
    accent: Color,
    enabled: Boolean,
    highlighted: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = when {
        highlighted -> accent.copy(alpha = 0.30f)
        enabled -> accent.copy(alpha = 0.14f)
        else -> Color(0xFF1A212B)
    }
    val border = when {
        highlighted -> accent
        enabled -> accent.copy(alpha = 0.45f)
        else -> Color(0xFF26303D)
    }
    Box(
        modifier = modifier
            .height(if (compact) 26.dp else 34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (enabled || highlighted) accent else Color(0xFF5A6878),
            fontSize = if (compact) 8.sp else 11.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1
        )
    }
}
