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
import com.dskilushang.bpmdskstudio.ui.components.TempoHorizontalSlider
import com.dskilushang.bpmdskstudio.ui.theme.ConsoleResponsiveCalculator
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val activeCacheFiles = arrayOfNulls<File>(2)
    private val cacheSlotCounters = intArrayOf(0, 0)
    private lateinit var libraryStore: MusicLibraryStore
    private lateinit var samplePadStore: SamplePadStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        libraryStore = MusicLibraryStore(this)
        samplePadStore = SamplePadStore(this)
        DiagnosticJournal.initialize(this)
        DiagnosticJournal.write("INFO", "MainActivity onCreate.")
        cleanupStaleDeckCacheIfIdle()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4202)
        }

        val initializationMessage = "Prêt · Decks, Auto Fader 5 courbes, Bibliothèque & Sample Player 9 pads."

        setContent {
            TempoDecksTheme {
                Surface(Modifier.fillMaxSize(), color = ConsoleBg) {
                    DeckStudioScreen(
                        initializationMessage = initializationMessage,
                        libraryStore = libraryStore,
                        samplePadStore = samplePadStore,
                        onTakePersistableRead = { uri -> takePersistableReadPermission(uri) },
                        onIsUriAccessible = { uriStr -> AudioMetadataExtractor.isUriAccessible(this, uriStr) },
                        onReadSampleBytes = { uri -> readSampleBytesFromUri(uri) },
                        onExtractMetadata = { uri -> AudioMetadataExtractor.extractTrack(this, uri) },
                        onRefreshLibraryIo = { libraryStore.refreshLibrary(this) },
                        onImportPlaylistJsonIo = { uri -> importPlaylistFromUri(uri) },
                        onExportPlaylistJsonIo = { uri, json -> writeTextToUri(uri, json) },
                        onStartPlaybackService = { deck, title -> startAudioPlaybackService(deck, title) },
                        onStopPlaybackServiceIfIdle = { stopAudioPlaybackServiceIfIdle() },
                        onInitializeEngine = { initializeNativeAudio() },
                        copySelectedAudio = { uri, deck -> copyAudioToCache(uri, deck) },
                        onDeckFileCommitted = { deck, newPath -> commitDeckCacheFile(deck, newPath) },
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

    private fun readSampleBytesFromUri(uri: Uri): ByteArray {
        val maxBytes = 32 * 1024 * 1024
        contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Impossible d'ouvrir l'échantillon sélectionné." }
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16384)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    error("Échantillon trop volumineux (> 32 Mo) pour un Pad.")
                }
                out.write(buf, 0, read)
            }
            return out.toByteArray()
        }
    }

    private fun takePersistableReadPermission(uri: Uri) {
        runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.onFailure {
            DiagnosticJournal.write("WARN", "Permission persistante URI refusée : ${it.message}")
        }
    }

    private fun importPlaylistFromUri(uri: Uri): PlaylistImportReport {
        val json = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: error("Impossible de lire le fichier de playlist sélectionné.")
        return libraryStore.importPlaylistJson(this, json)
    }

    private fun writeTextToUri(uri: Uri, content: String) {
        contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) }
            ?: error("Impossible d'écrire le fichier de playlist.")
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
        DiagnosticJournal.write("INFO", "Fichier copié pour lecture Deck : $displayName; taille=${target.length()} octets.")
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
        val samplesPlaying = runCatching { AudioBridge.nativeGetSamplePadsPlayingMask() != 0 }.getOrDefault(false)
        if (!deckAPlaying && !deckBPlaying && !samplesPlaying) {
            stopService(Intent(this, AudioPlaybackService::class.java))
            DiagnosticJournal.write("INFO", "Aucun Deck ni Sample en lecture : arrêt du service mediaPlayback demandé.")
        }
    }
}

@Composable
private fun DeckStudioScreen(
    initializationMessage: String,
    libraryStore: MusicLibraryStore,
    samplePadStore: SamplePadStore,
    onTakePersistableRead: (Uri) -> Unit,
    onIsUriAccessible: (String) -> Boolean,
    onReadSampleBytes: (Uri) -> ByteArray,
    onExtractMetadata: (Uri) -> LibraryTrack,
    onRefreshLibraryIo: () -> LibraryRefreshReport,
    onImportPlaylistJsonIo: (Uri) -> PlaylistImportReport,
    onExportPlaylistJsonIo: (Uri, String) -> Unit,
    onStartPlaybackService: (Int, String) -> Unit,
    onStopPlaybackServiceIfIdle: () -> Unit,
    onInitializeEngine: () -> Pair<String, String>,
    copySelectedAudio: (Uri, Int) -> Pair<String, String>,
    onDeckFileCommitted: (Int, String) -> Unit,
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
    val telemetry = remember { StudioTelemetryState() }

    var librarySnapshot by remember { mutableStateOf(libraryStore.loadSnapshot()) }
    var libraryBusy by remember { mutableStateOf(false) }
    var relinkTargetTrack by remember { mutableStateOf<LibraryTrack?>(null) }
    var pendingExportJson by remember { mutableStateOf<String?>(null) }

    var samplePads by remember { mutableStateOf(samplePadStore.loadPads()) }
    var selectingSamplePad by remember { mutableIntStateOf(0) }

    var leftModule by remember { mutableStateOf<WorkspaceModule?>(WorkspaceModule.PLAYLIST) }
    var rightModule by remember { mutableStateOf<WorkspaceModule?>(WorkspaceModule.LIBRARY) }
    var mediaMenuOpen by remember { mutableStateOf(false) }
    var windowMenuOpen by remember { mutableStateOf(false) }

    var selectingDeck by remember { mutableIntStateOf(0) }
    var showJournal by remember { mutableStateOf(false) }
    var journalContent by remember { mutableStateOf("") }

    fun updatePadUi(padIndex: Int, transform: (SamplePadConfig) -> SamplePadConfig) {
        samplePads = samplePads.mapIndexed { idx, pad ->
            if (idx == padIndex) transform(pad).copy(padIndex = idx) else pad
        }
    }

    // Initial background availability check for Library & restored 9 Sample Pads off UI thread
    LaunchedEffect(Unit) {
        if (librarySnapshot.library.isNotEmpty()) {
            libraryBusy = true
            runCatching {
                val report = withContext(Dispatchers.IO) { onRefreshLibraryIo() }
                librarySnapshot = report.snapshot
                if (report.missingTracks > 0) {
                    status = "Bibliothèque vérifiée : ${report.availableTracks} dispo, ${report.missingTracks} indisponible(s)."
                }
            }
            libraryBusy = false
        }
        val persistedPads = samplePads
        if (persistedPads.any { it.hasAssignedSample }) {
            val verifiedPads = withContext(Dispatchers.IO) {
                persistedPads.map { pad ->
                    val uriStr = pad.uri
                    if (uriStr.isNullOrBlank()) pad
                    else pad.copy(available = onIsUriAccessible(uriStr))
                }
            }
            samplePads = verifiedPads
            val missingPads = verifiedPads.count { it.hasAssignedSample && !it.available }
            if (missingPads > 0) {
                status = "Sample Player : $missingPads pad(s) indisponible(s) (fichier déplacé ou accès révoqué)."
            }
        }
    }

    fun applyMixerSettingsToNative(state: MixerConsoleState) {
        if (!AudioBridge.isSubsystemInitialized()) return
        AudioBridge.nativeSetDeckVolume(0, state.deckAVolume)
        AudioBridge.nativeSetDeckVolume(1, state.deckBVolume)
        AudioBridge.nativeSetMasterVolume(state.masterVolume)
        AudioBridge.nativeSetCrossfaderCurve(state.fadeCurve.nativeId)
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

    suspend fun loadPadIntoNativeEngineIo(pad: SamplePadConfig): SamplePadConfig {
        val uriStr = pad.uri ?: return pad
        val uri = Uri.parse(uriStr)
        if (!onIsUriAccessible(uriStr)) {
            return pad.copy(available = false, loadedInEngine = false, loading = false, playing = false)
        }
        val bytes = onReadSampleBytes(uri)
        val err = AudioBridge.nativeLoadSamplePadBytes(pad.padIndex, bytes)
        if (err.isNotBlank()) {
            DiagnosticJournal.write("ERROR", "Sample Pad ${pad.padIndex + 1} : $err")
            error("Pad ${pad.padIndex + 1} : $err")
        }
        AudioBridge.nativeSetSamplePadVolume(pad.padIndex, pad.volume)
        AudioBridge.nativeSetSamplePadMode(pad.padIndex, pad.triggerMode.nativeId)
        val dur = AudioBridge.nativeGetSamplePadDurationSeconds(pad.padIndex).takeIf { it > 0.0 } ?: pad.durationSeconds
        return pad.copy(
            durationSeconds = dur,
            available = true,
            loadedInEngine = true,
            loading = false,
            playing = false
        )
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
            // Restore persisted Sample Pads into JUCE memory off the UI thread
            val toRestore = samplePads.filter { it.hasAssignedSample && it.available && !it.loadedInEngine }
            if (toRestore.isNotEmpty()) {
                scope.launch {
                    for (pad in toRestore) {
                        updatePadUi(pad.padIndex) { it.copy(loading = true) }
                        runCatching {
                            val loaded = withContext(Dispatchers.IO) { loadPadIntoNativeEngineIo(pad) }
                            updatePadUi(pad.padIndex) { loaded }
                        }.onFailure { err ->
                            updatePadUi(pad.padIndex) { it.copy(loading = false, available = false, loadedInEngine = false) }
                            DiagnosticJournal.write("WARN", "Restauration Pad ${pad.padIndex + 1} échouée : ${err.message}")
                        }
                    }
                }
            }
        } else {
            status = version.ifBlank { message.ifBlank { "Le moteur audio n'a pas pu démarrer." } }
        }
        return ok
    }

    fun loadSamplePadAsync(padIndex: Int, uri: Uri) {
        scope.launch {
            updatePadUi(padIndex) { it.copy(loading = true) }
            status = "Chargement Pad ${padIndex + 1}…"
            runCatching {
                if (!ensureEngineReady()) error(status)
                val updatedPad = withContext(Dispatchers.IO) {
                    onTakePersistableRead(uri)
                    val meta = onExtractMetadata(uri)
                    val existing = samplePads[padIndex]
                    val candidate = existing.copy(
                        uri = uri.toString(),
                        title = meta.title.ifBlank { meta.fileName.substringBeforeLast('.').ifBlank { "Sample ${padIndex + 1}" } },
                        fileName = meta.fileName,
                        durationSeconds = meta.durationSeconds,
                        available = true,
                        loading = true
                    )
                    val loaded = loadPadIntoNativeEngineIo(candidate)
                    samplePadStore.updatePad(padIndex) { loaded }
                    loaded
                }
                updatePadUi(padIndex) { updatedPad }
                status = "Pad ${padIndex + 1} prêt : \"${updatedPad.displayName()}\" (${updatedPad.triggerMode.label})."
                DiagnosticJournal.write("INFO", "Pad ${padIndex + 1} chargé sans duplication : ${updatedPad.displayName()}.")
            }.onFailure { err ->
                updatePadUi(padIndex) { it.copy(loading = false) }
                status = "Erreur Pad ${padIndex + 1} : ${err.message.orEmpty()}"
                DiagnosticJournal.write("ERROR", "Échec chargement Pad ${padIndex + 1} : ${err.message}")
            }
        }
    }

    fun triggerSamplePad(padIndex: Int) {
        val pad = samplePads.getOrNull(padIndex) ?: return
        if (!pad.hasAssignedSample || !pad.available) return
        if (engineReady && pad.loadedInEngine && AudioBridge.isSubsystemInitialized()) {
            val err = AudioBridge.nativeTriggerSamplePad(padIndex)
            if (err.isBlank()) {
                updatePadUi(padIndex) { it.copy(playing = true) }
            } else {
                status = "Pad ${padIndex + 1} : $err"
            }
            return
        }
        scope.launch {
            runCatching {
                if (!ensureEngineReady()) error(status)
                val current = samplePads[padIndex]
                val readyPad = if (!current.loadedInEngine) {
                    updatePadUi(padIndex) { it.copy(loading = true) }
                    withContext(Dispatchers.IO) { loadPadIntoNativeEngineIo(current) }.also { loaded ->
                        updatePadUi(padIndex) { loaded }
                    }
                } else {
                    current
                }
                if (readyPad.loadedInEngine) {
                    val err = AudioBridge.nativeTriggerSamplePad(padIndex)
                    if (err.isBlank()) {
                        updatePadUi(padIndex) { it.copy(playing = true) }
                    } else {
                        status = "Pad ${padIndex + 1} : $err"
                    }
                }
            }.onFailure { err ->
                updatePadUi(padIndex) { it.copy(loading = false) }
                status = "Pad ${padIndex + 1} : ${err.message.orEmpty()}"
            }
        }
    }

    fun releaseSamplePad(padIndex: Int) {
        if (engineReady && AudioBridge.isSubsystemInitialized()) {
            AudioBridge.nativeReleaseSamplePad(padIndex)
        }
    }

    fun stopSamplePad(padIndex: Int) {
        if (engineReady && AudioBridge.isSubsystemInitialized()) {
            AudioBridge.nativeStopSamplePad(padIndex)
        }
        updatePadUi(padIndex) { it.copy(playing = false) }
        onStopPlaybackServiceIfIdle()
    }

    fun stopAllSamplePads() {
        if (engineReady && AudioBridge.isSubsystemInitialized()) {
            AudioBridge.nativeStopAllSamplePads()
        }
        samplePads = samplePads.map { it.copy(playing = false) }
        onStopPlaybackServiceIfIdle()
        status = "Sample Player : arrêt général (Decks A & B préservés)."
    }

    fun setSamplePadVolume(padIndex: Int, volume: Float) {
        val clamped = SamplePadEngineMath.clampVolume(volume)
        updatePadUi(padIndex) { it.copy(volume = clamped) }
        if (engineReady && AudioBridge.isSubsystemInitialized()) {
            AudioBridge.nativeSetSamplePadVolume(padIndex, clamped)
        }
        samplePadStore.updatePad(padIndex) { it.copy(volume = clamped) }
    }

    fun setSamplePadMode(padIndex: Int, mode: SampleTriggerMode) {
        updatePadUi(padIndex) { it.copy(triggerMode = mode) }
        if (engineReady && AudioBridge.isSubsystemInitialized()) {
            AudioBridge.nativeSetSamplePadMode(padIndex, mode.nativeId)
        }
        samplePadStore.updatePad(padIndex) { it.copy(triggerMode = mode) }
        status = "Pad ${padIndex + 1} : mode ${mode.label}."
    }

    fun clearSamplePad(padIndex: Int) {
        if (engineReady && AudioBridge.isSubsystemInitialized()) {
            AudioBridge.nativeUnloadSamplePad(padIndex)
        }
        val reset = SamplePadConfig(padIndex = padIndex)
        updatePadUi(padIndex) { reset }
        samplePadStore.updatePad(padIndex) { reset }
        status = "Pad ${padIndex + 1} vidé (fichier original intact)."
    }

    fun openModuleInWorkspace(module: WorkspaceModule) {
        when {
            leftModule == module || rightModule == module -> Unit
            leftModule == null -> leftModule = module
            rightModule == null -> rightModule = module
            else -> rightModule = module
        }
    }

    fun updateDeckState(deckIndex: Int, transform: (DeckUiState) -> DeckUiState) {
        if (deckIndex == 0) deckA = transform(deckA) else deckB = transform(deckB)
    }

    fun loadAudioAsync(
        deckIndex: Int,
        sourceUri: Uri,
        addToActivePlaylist: Boolean,
        knownTitle: String? = null,
        knownTrack: LibraryTrack? = null
    ) {
        scope.launch {
            updateDeckState(deckIndex) { it.copy(loading = true) }
            status = "Chargement Deck ${if (deckIndex == 0) "A" else "B"}…"
            runCatching {
                if (!ensureEngineReady()) error(status)
                val cachedLibraryTrack = knownTrack
                    ?: librarySnapshot.library.firstOrNull { it.uri == sourceUri.toString() && it.metadataLoaded }
                val (path, trackMetadata, duration, updatedSnapshot) = withContext(Dispatchers.IO) {
                    val (copiedPath, displayName) = copySelectedAudio(sourceUri, deckIndex)
                    val error = AudioBridge.nativeLoadDeck(deckIndex, copiedPath)
                    DiagnosticJournal.write(if (error.isBlank()) "INFO" else "ERROR", "nativeLoadDeck($deckIndex) : ${error.ifBlank { "OK" }}")
                    if (error.isNotBlank()) {
                        runCatching { File(copiedPath).delete() }
                        error("Deck ${if (deckIndex == 0) "A" else "B"} : $error")
                    }
                    onDeckFileCommitted(deckIndex, copiedPath)
                    val len = AudioBridge.nativeGetDeckDurationSeconds(deckIndex).toFloat().coerceAtLeast(0f)

                    // Reuse already-extracted metadata whenever available to avoid redundant MediaMetadataRetriever I/O
                    val extracted = if (cachedLibraryTrack != null && cachedLibraryTrack.metadataLoaded) {
                        if (cachedLibraryTrack.durationSeconds == null && len > 0f) {
                            cachedLibraryTrack.copy(durationSeconds = len.toDouble(), available = true)
                        } else {
                            cachedLibraryTrack.copy(available = true)
                        }
                    } else {
                        onExtractMetadata(sourceUri).let { meta ->
                            if (meta.durationSeconds == null && len > 0f) meta.copy(durationSeconds = len.toDouble()) else meta
                        }
                    }
                    val snap = if (addToActivePlaylist) {
                        onTakePersistableRead(sourceUri)
                        libraryStore.addTrackToPlaylist(librarySnapshot.activePlaylistId, extracted)
                    } else if (cachedLibraryTrack == null || !cachedLibraryTrack.metadataLoaded || cachedLibraryTrack.durationSeconds == null) {
                        libraryStore.upsertLibraryTracks(listOf(extracted))
                    } else {
                        librarySnapshot
                    }
                    val metadata = DeckTrackMetadata.fromLibraryTrack(
                        track = extracted,
                        fallbackTitle = knownTitle?.takeIf { it.isNotBlank() } ?: extracted.title.ifBlank { displayName },
                        fallbackDuration = len
                    )
                    Quadruple(copiedPath, metadata, len, snap)
                }
                librarySnapshot = updatedSnapshot
                telemetry.setPositionForDeck(deckIndex, 0f)
                updateDeckState(deckIndex) {
                    DeckUiState(
                        metadata = trackMetadata,
                        loaded = true,
                        loading = false,
                        playing = false,
                        durationSeconds = duration,
                        cueSeconds = 0f
                    )
                }
                onStopPlaybackServiceIfIdle()
                status = "\"${trackMetadata.title}\" prêt dans Deck ${if (deckIndex == 0) "A" else "B"}."
                DiagnosticJournal.write("INFO", "Deck $deckIndex chargé ($path).")
            }.onFailure { err ->
                updateDeckState(deckIndex) { it.copy(loading = false) }
                // If loading failed because the URI became unavailable, reflect it in library
                val refreshedSnap = withContext(Dispatchers.IO) {
                    val existing = librarySnapshot.library.firstOrNull { it.uri == sourceUri.toString() }
                    if (existing != null) libraryStore.upsertLibraryTracks(listOf(existing.copy(available = false)))
                    else librarySnapshot
                }
                librarySnapshot = refreshedSnap
                DiagnosticJournal.write("ERROR", "Échec chargement Deck $deckIndex : ${err.javaClass.name}: ${err.message}")
                status = "Erreur chargement : ${err.message.orEmpty()}"
            }
        }
    }

    // Continuous synchronization with native engine:
    // High-frequency telemetry (positions, VU levels, Auto Fade progress/gains, pad mask)
    // writes into StudioTelemetryState so structural UI (Library, Playlists, TopBar) does NOT recompose at 65 ms.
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
                val posA = AudioBridge.nativeGetDeckPositionSeconds(0).toFloat().coerceAtLeast(0f)
                val durA = AudioBridge.nativeGetDeckDurationSeconds(0).toFloat().coerceAtLeast(0f)
                val cueA = AudioBridge.nativeGetDeckCueSeconds(0).toFloat().coerceAtLeast(0f)
                telemetry.setPositionForDeck(0, posA)
                if (deckA.playing != aPlaying || deckA.durationSeconds != durA || deckA.cueSeconds != cueA) {
                    deckA = deckA.copy(playing = aPlaying, durationSeconds = durA, cueSeconds = cueA)
                }
            }
            if (deckB.loaded) {
                val posB = AudioBridge.nativeGetDeckPositionSeconds(1).toFloat().coerceAtLeast(0f)
                val durB = AudioBridge.nativeGetDeckDurationSeconds(1).toFloat().coerceAtLeast(0f)
                val cueB = AudioBridge.nativeGetDeckCueSeconds(1).toFloat().coerceAtLeast(0f)
                telemetry.setPositionForDeck(1, posB)
                if (deckB.playing != bPlaying || deckB.durationSeconds != durB || deckB.cueSeconds != cueB) {
                    deckB = deckB.copy(playing = bPlaying, durationSeconds = durB, cueSeconds = cueB)
                }
            }

            val syncCrossfader = fading || wasFading
            val liveCrossfader = if (syncCrossfader) AudioBridge.nativeGetCrossfader() else mixerState.crossfader
            val liveProgress = if (fading) AudioBridge.nativeGetAutoFadeProgress() else if (wasFading) 1f else 0f
            telemetry.updateFadeTelemetry(
                crossfader = liveCrossfader,
                progress = liveProgress,
                gainA = AudioBridge.nativeGetDeckFadeGain(0),
                gainB = AudioBridge.nativeGetDeckFadeGain(1)
            )
            telemetry.updateLevels(
                levelA = AudioBridge.nativeGetDeckLevel(0),
                levelB = AudioBridge.nativeGetDeckLevel(1),
                master = AudioBridge.nativeGetMasterLevel()
            )
            if (mixerState.autoFadeActive != fading || (wasFading && !fading && mixerState.crossfader != liveCrossfader)) {
                mixerState = mixerState.copy(
                    crossfader = if (wasFading && !fading) liveCrossfader else mixerState.crossfader,
                    autoFadeActive = fading
                )
            }

            val sampleMask = AudioBridge.nativeGetSamplePadsPlayingMask()
            if (telemetry.samplePadsPlayingMask != sampleMask) {
                telemetry.samplePadsPlayingMask = sampleMask
                val padPlayingStates = SamplePadEngineMath.decodePlayingMask(sampleMask)
                if (samplePads.indices.any { samplePads[it].playing != padPlayingStates[it] }) {
                    samplePads = samplePads.mapIndexed { idx, pad ->
                        if (pad.playing != padPlayingStates[idx]) pad.copy(playing = padPlayingStates[idx]) else pad
                    }
                }
            }

            val anyPlaying = aPlaying || bPlaying || sampleMask != 0
            if (wasAnyPlaying && !anyPlaying) {
                onStopPlaybackServiceIfIdle()
            }
            wasAnyPlaying = anyPlaying
            wasFading = fading

            delay(if (anyPlaying || fading) 65L else 300L)
        }
    }

    // SAF Launchers
    val deckFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val targetDeck = selectingDeck
            DiagnosticJournal.write("INFO", "Sélection audio reçue pour Deck ${if (targetDeck == 0) "A" else "B"}.")
            loadAudioAsync(targetDeck, sourceUri = uri, addToActivePlaylist = true)
        }
    }

    val samplePadFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val padIdx = selectingSamplePad
            DiagnosticJournal.write("INFO", "Sélection audio reçue pour Sample Pad ${padIdx + 1}.")
            loadSamplePadAsync(padIdx, uri)
        }
    }

    val libraryImportPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                libraryBusy = true
                status = "Indexation de ${uris.size} fichier(s) audio…"
                runCatching {
                    val updated = withContext(Dispatchers.IO) {
                        val extracted = uris.map { uri ->
                            onTakePersistableRead(uri)
                            onExtractMetadata(uri)
                        }
                        libraryStore.upsertLibraryTracks(extracted)
                    }
                    librarySnapshot = updated
                    status = "${uris.size} fichier(s) indexé(s) dans la Bibliothèque (sans duplication)."
                    DiagnosticJournal.write("INFO", "Bibliothèque : ${uris.size} fichier(s) indexé(s).")
                }.onFailure { err ->
                    status = "Erreur indexation : ${err.message.orEmpty()}"
                    DiagnosticJournal.write("ERROR", "Indexation bibliothèque : ${err.message}")
                }
                libraryBusy = false
            }
        }
    }

    val relinkSinglePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val missing = relinkTargetTrack
        relinkTargetTrack = null
        if (uri != null && missing != null) {
            scope.launch {
                libraryBusy = true
                runCatching {
                    val updated = withContext(Dispatchers.IO) {
                        onTakePersistableRead(uri)
                        val replacement = onExtractMetadata(uri)
                        libraryStore.relinkTrack(missing.uri, replacement)
                    }
                    librarySnapshot = updated
                    status = "\"${missing.title}\" réassocié avec succès."
                    DiagnosticJournal.write("INFO", "Réassociation URI réussie pour ${missing.title}.")
                }.onFailure { err ->
                    status = "Échec réassociation : ${err.message.orEmpty()}"
                }
                libraryBusy = false
            }
        }
    }

    val batchRelinkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                libraryBusy = true
                status = "Recherche de correspondances pour les fichiers manquants…"
                runCatching {
                    val (updated, relinkedCount) = withContext(Dispatchers.IO) {
                        val candidates = uris.map { uri ->
                            onTakePersistableRead(uri)
                            onExtractMetadata(uri)
                        }
                        var snap = libraryStore.loadSnapshot()
                        val missingTracks = snap.library.filter { !it.available }
                        var count = 0
                        for (missing in missingTracks) {
                            val match = LibraryQueryEngine.findRelinkCandidate(missing, candidates)
                            if (match != null) {
                                snap = libraryStore.relinkTrack(missing.uri, match)
                                count++
                            }
                        }
                        snap to count
                    }
                    librarySnapshot = updated
                    status = if (relinkedCount > 0) {
                        "$relinkedCount fichier(s) manquant(s) réassocié(s) automatiquement."
                    } else {
                        "Aucune correspondance trouvée. Utilisez LIER sur un titre précis."
                    }
                }.onFailure { err ->
                    status = "Erreur réassociation : ${err.message.orEmpty()}"
                }
                libraryBusy = false
            }
        }
    }

    val exportPlaylistLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val payload = pendingExportJson
        pendingExportJson = null
        if (uri != null && payload != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) { onExportPlaylistJsonIo(uri, payload) }
                    status = "Playlist exportée au format JSON léger."
                    DiagnosticJournal.write("INFO", "Export playlist JSON réussi.")
                }.onFailure { err ->
                    status = "Échec export JSON : ${err.message.orEmpty()}"
                    DiagnosticJournal.write("ERROR", "Export JSON : ${err.message}")
                }
            }
        }
    }

    val importPlaylistLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                libraryBusy = true
                status = "Importation et vérification de la playlist JSON…"
                runCatching {
                    val report = withContext(Dispatchers.IO) { onImportPlaylistJsonIo(uri) }
                    librarySnapshot = report.snapshot
                    status = buildString {
                        append("\"${report.playlistName}\" importée (${report.totalTracks}) · ")
                        append("${report.directlyAvailable} OK")
                        if (report.autoRelinked > 0) append(", ${report.autoRelinked} réassocié(s)")
                        if (report.missingCount > 0) append(", ${report.missingCount} indisponible(s) (LIER)")
                    }
                    DiagnosticJournal.write("INFO", "Import JSON : $status")
                }.onFailure { err ->
                    status = "Échec import playlist : ${err.message.orEmpty()}"
                    DiagnosticJournal.write("ERROR", "Import JSON : ${err.message}")
                }
                libraryBusy = false
            }
        }
    }

    fun handleDeckPlay(deckIndex: Int) {
        val error = AudioBridge.nativePlayDeck(deckIndex)
        val label = if (deckIndex == 0) "A" else "B"
        DiagnosticJournal.write(if (error.isBlank()) "INFO" else "ERROR", "PLAY Deck $label : ${error.ifBlank { "OK" }}")
        if (error.isBlank()) {
            val currentPos = AudioBridge.nativeGetDeckPositionSeconds(deckIndex).toFloat().coerceAtLeast(0f)
            telemetry.setPositionForDeck(deckIndex, currentPos)
            updateDeckState(deckIndex) { it.copy(playing = true) }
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
        telemetry.setPositionForDeck(deckIndex, 0f)
        updateDeckState(deckIndex) { it.copy(playing = false) }
        onStopPlaybackServiceIfIdle()
        status = "Deck $label arrêté (00:00)."
    }

    fun handleDeckCue(deckIndex: Int) {
        val cuePos = AudioBridge.nativeCueDeck(deckIndex).toFloat().coerceAtLeast(0f)
        val playing = AudioBridge.nativeIsDeckPlaying(deckIndex)
        val label = if (deckIndex == 0) "A" else "B"
        if (!playing) {
            telemetry.setPositionForDeck(deckIndex, AudioBridge.nativeGetDeckPositionSeconds(deckIndex).toFloat().coerceAtLeast(0f))
        }
        updateDeckState(deckIndex) {
            it.copy(
                playing = playing,
                cueSeconds = cuePos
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
            telemetry.setPositionForDeck(deckIndex, cuePos)
            updateDeckState(deckIndex) { it.copy(playing = true) }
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
        val metrics = remember(maxWidth, maxHeight) {
            ConsoleResponsiveCalculator.calculate(maxWidth.value, maxHeight.value)
        }
        val compact = metrics.isCompact
        TempoDecksTheme(metrics = metrics) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = metrics.outerHorizontalPaddingDp.dp,
                        vertical = metrics.outerVerticalPaddingDp.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(metrics.sectionGapDp.dp)
            ) {
            // Top Console Header (status always visible)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 25.dp else 34.dp)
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
                Box {
                    MiniPillButton(
                        label = "MÉDIA ▾",
                        active = leftModule == WorkspaceModule.SAMPLES || rightModule == WorkspaceModule.SAMPLES,
                        accent = SuccessAccent,
                        height = if (compact) 19.dp else 24.dp,
                        onClick = { mediaMenuOpen = true }
                    )
                    DropdownMenu(
                        expanded = mediaMenuOpen,
                        onDismissRequest = { mediaMenuOpen = false },
                        modifier = Modifier.background(PanelElevated)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Sample Player (9 Pads)", color = SuccessAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                            onClick = {
                                openModuleInWorkspace(WorkspaceModule.SAMPLES)
                                mediaMenuOpen = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Playlist (Multi-Playlists)", color = DeckAAccent, fontSize = 11.sp) },
                            onClick = {
                                openModuleInWorkspace(WorkspaceModule.PLAYLIST)
                                mediaMenuOpen = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Bibliothèque musicale", color = DeckBAccent, fontSize = 11.sp) },
                            onClick = {
                                openModuleInWorkspace(WorkspaceModule.LIBRARY)
                                mediaMenuOpen = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Égaliseur / Gain (EQ)", color = Color.White, fontSize = 11.sp) },
                            onClick = {
                                openModuleInWorkspace(WorkspaceModule.EQ_FX)
                                mediaMenuOpen = false
                            }
                        )
                    }
                }
                Box {
                    MiniPillButton(
                        label = "FENÊTRES ▾",
                        active = false,
                        accent = Color(0xFFB8C5D4),
                        height = if (compact) 19.dp else 24.dp,
                        onClick = { windowMenuOpen = true }
                    )
                    DropdownMenu(
                        expanded = windowMenuOpen,
                        onDismissRequest = { windowMenuOpen = false },
                        modifier = Modifier.background(PanelElevated)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Disposition initiale (Playlist + Biblio)", color = DeckAAccent, fontSize = 11.sp) },
                            onClick = {
                                leftModule = WorkspaceModule.PLAYLIST
                                rightModule = WorkspaceModule.LIBRARY
                                windowMenuOpen = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Playlist + Sample Player (9 Pads)", color = SuccessAccent, fontSize = 11.sp) },
                            onClick = {
                                leftModule = WorkspaceModule.PLAYLIST
                                rightModule = WorkspaceModule.SAMPLES
                                windowMenuOpen = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Bibliothèque + Sample Player (9 Pads)", color = DeckBAccent, fontSize = 11.sp) },
                            onClick = {
                                leftModule = WorkspaceModule.LIBRARY
                                rightModule = WorkspaceModule.SAMPLES
                                windowMenuOpen = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Sample Player (pleine largeur)", color = Color.White, fontSize = 11.sp) },
                            onClick = {
                                leftModule = WorkspaceModule.SAMPLES
                                rightModule = null
                                windowMenuOpen = false
                            }
                        )
                        if (leftModule != null && rightModule != null) {
                            DropdownMenuItem(
                                text = { Text("Agrandir volet gauche", color = Color(0xFFD5E1EC), fontSize = 11.sp) },
                                onClick = {
                                    rightModule = null
                                    windowMenuOpen = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Agrandir volet droit", color = Color(0xFFD5E1EC), fontSize = 11.sp) },
                                onClick = {
                                    leftModule = null
                                    windowMenuOpen = false
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Masquer les panneaux inférieurs", color = DangerAccent, fontSize = 11.sp) },
                            onClick = {
                                leftModule = null
                                rightModule = null
                                windowMenuOpen = false
                            }
                        )
                    }
                }
                MiniPillButton(
                    label = if (engineReady) "AUDIO OK" else "INIT AUDIO",
                    active = engineReady,
                    accent = if (engineReady) SuccessAccent else DeckAAccent,
                    height = if (compact) 19.dp else 24.dp,
                    onClick = { scope.launch { ensureEngineReady() } }
                )
                MiniPillButton(
                    label = "LOGS",
                    active = false,
                    accent = DeckBAccent,
                    height = if (compact) 19.dp else 24.dp,
                    onClick = {
                        journalContent = readJournal()
                        showJournal = true
                    }
                )
            }

            // Upper Pro Console: DECK A | MIXER CENTRAL | DECK B
            Row(
                modifier = Modifier
                    .weight(metrics.upperConsoleWeightOpen)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(metrics.sectionGapDp.dp)
            ) {
                DeckPanel(
                    title = "DECK A",
                    state = deckA,
                    positionProvider = { telemetry.deckAPositionSeconds },
                    accent = DeckAAccent,
                    compact = compact,
                    onSeek = { value ->
                        if (engineReady) AudioBridge.nativeSeekDeck(0, value.toDouble())
                        telemetry.setPositionForDeck(0, value)
                    },
                    onLoad = {
                        selectingDeck = 0
                        deckFilePicker.launch(arrayOf("audio/*"))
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
                    telemetry = telemetry,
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
                        val (gA, gB) = DjConsoleMath.evaluateFadeCurve(mixerState.fadeCurve, x)
                        telemetry.updateFadeTelemetry(crossfader = x, progress = 0f, gainA = gA, gainB = gB)
                        mixerState = mixerState.copy(
                            crossfader = x,
                            autoFadeActive = false
                        )
                        if (engineReady) AudioBridge.nativeSetCrossfader(x)
                    },
                    onFadeCurveChange = { curve ->
                        val activeX = if (mixerState.autoFadeActive) telemetry.crossfaderLive else mixerState.crossfader
                        val (gA, gB) = DjConsoleMath.evaluateFadeCurve(curve, activeX)
                        telemetry.updateFadeTelemetry(crossfader = activeX, progress = telemetry.autoFadeProgress, gainA = gA, gainB = gB)
                        mixerState = mixerState.copy(fadeCurve = curve)
                        if (engineReady) AudioBridge.nativeSetCrossfaderCurve(curve.nativeId)
                        status = "Courbe de fondu : ${curve.label}."
                    },
                    onFadeDirectionChange = { dir ->
                        mixerState = mixerState.copy(fadeDirection = dir)
                    },
                    onFadeDurationChange = { sec ->
                        val clamped = DjConsoleMath.clampAutoFadeDuration(sec)
                        mixerState = mixerState.copy(fadeDurationSeconds = clamped)
                    },
                    onStartAutoFade = {
                        scope.launch {
                            if (ensureEngineReady()) {
                                val dir = mixerState.fadeDirection
                                val dur = mixerState.fadeDurationSeconds
                                val curve = mixerState.fadeCurve
                                AudioBridge.nativeStartAutoFade(dir.nativeId, dur, curve.nativeId)
                                telemetry.autoFadeProgress = 0f
                                mixerState = mixerState.copy(autoFadeActive = true)
                                status = "Transition ${dir.label} · ${curve.label} (${dur.roundToInt()}s)."
                                DiagnosticJournal.write("INFO", "AutoFade START dir=${dir.label} curve=${curve.label} dur=${dur}s")
                            }
                        }
                    },
                    onCancelAutoFade = {
                        if (engineReady) AudioBridge.nativeCancelAutoFade()
                        telemetry.autoFadeProgress = 0f
                        mixerState = mixerState.copy(
                            crossfader = telemetry.crossfaderLive,
                            autoFadeActive = false
                        )
                        status = "Auto Fade annulé · contrôle manuel actif."
                        DiagnosticJournal.write("INFO", "AutoFade CANCEL (reprise manuelle).")
                    },
                    onDeckGainChange = { deck, db -> handleDeckGainChange(deck, db) },
                    onDeckEqChange = { deck, band, db -> handleDeckEqChange(deck, band, db) },
                    onResetEq = { handleResetEq() },
                    modifier = Modifier.width(metrics.mixerWidthDp.dp)
                )

                DeckPanel(
                    title = "DECK B",
                    state = deckB,
                    positionProvider = { telemetry.deckBPositionSeconds },
                    accent = DeckBAccent,
                    compact = compact,
                    onSeek = { value ->
                        if (engineReady) AudioBridge.nativeSeekDeck(1, value.toDouble())
                        telemetry.setPositionForDeck(1, value)
                    },
                    onLoad = {
                        selectingDeck = 1
                        deckFilePicker.launch(arrayOf("audio/*"))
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
                leftModule = leftModule,
                rightModule = rightModule,
                onLeftModuleChange = { leftModule = it },
                onRightModuleChange = { rightModule = it },
                snapshot = librarySnapshot,
                libraryBusy = libraryBusy,
                samplePads = samplePads,
                deckAEq = mixerState.deckAEq,
                deckBEq = mixerState.deckBEq,
                compact = compact,
                onSelectPlaylist = { id ->
                    librarySnapshot = libraryStore.setActivePlaylist(id)
                },
                onCreatePlaylist = { name ->
                    librarySnapshot = libraryStore.createPlaylist(name)
                    status = "Playlist \"${librarySnapshot.activePlaylist().name}\" créée."
                },
                onRenamePlaylist = { id, newName ->
                    librarySnapshot = libraryStore.renamePlaylist(id, newName)
                    status = "Playlist renommée en \"${librarySnapshot.activePlaylist().name}\"."
                },
                onDeletePlaylist = { id ->
                    librarySnapshot = libraryStore.deletePlaylist(id)
                    status = "Playlist supprimée (fichiers audio originaux intacts)."
                },
                onImportLibraryFiles = {
                    libraryImportPicker.launch(arrayOf("audio/*"))
                },
                onRefreshLibrary = {
                    scope.launch {
                        libraryBusy = true
                        status = "Actualisation de la Bibliothèque…"
                        runCatching {
                            val report = withContext(Dispatchers.IO) { onRefreshLibraryIo() }
                            librarySnapshot = report.snapshot
                            status = "Bibliothèque actualisée : ${report.availableTracks}/${report.totalTracks} dispo (${report.missingTracks} indisponible(s))."
                        }.onFailure { err ->
                            status = "Erreur actualisation : ${err.message.orEmpty()}"
                        }
                        libraryBusy = false
                    }
                },
                onAddLibraryTrackToActivePlaylist = { track ->
                    val pl = librarySnapshot.activePlaylist()
                    librarySnapshot = libraryStore.addTrackToPlaylist(pl.id, track)
                    status = "\"${track.title}\" ajouté à \"${pl.name}\"."
                },
                onRemoveLibraryTrack = { uri ->
                    librarySnapshot = libraryStore.removeTrackFromLibrary(uri)
                    status = "Référence retirée de la Bibliothèque (fichier original intact)."
                },
                onMovePlaylistTrack = { uri, direction ->
                    librarySnapshot = libraryStore.moveTrackInPlaylist(librarySnapshot.activePlaylistId, uri, direction)
                },
                onRemovePlaylistTrack = { uri ->
                    librarySnapshot = libraryStore.removeTrackFromPlaylist(librarySnapshot.activePlaylistId, uri)
                    status = "Titre retiré de la Playlist (fichier original intact)."
                },
                onLoadTrackToDeck = { track, deckIndex ->
                    if (!track.available) {
                        status = "Fichier indisponible : utilisez LIER pour le réassocier."
                    } else {
                        loadAudioAsync(
                            deckIndex = deckIndex,
                            sourceUri = Uri.parse(track.uri),
                            addToActivePlaylist = false,
                            knownTitle = track.title,
                            knownTrack = track
                        )
                    }
                },
                onRelinkSingleTrack = { track ->
                    relinkTargetTrack = track
                    relinkSinglePicker.launch(arrayOf("audio/*"))
                },
                onBatchRelinkMissing = {
                    batchRelinkPicker.launch(arrayOf("audio/*"))
                },
                onExportActivePlaylist = {
                    val (plName, json) = libraryStore.exportPlaylistJson(librarySnapshot.activePlaylistId)
                    pendingExportJson = json
                    val safeName = plName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "playlist" }
                    exportPlaylistLauncher.launch("$safeName.bpmdsk.json")
                },
                onImportPlaylistJson = {
                    importPlaylistLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                onLoadSamplePad = { padIdx ->
                    selectingSamplePad = padIdx
                    samplePadFilePicker.launch(arrayOf("audio/*"))
                },
                onTriggerSamplePad = { padIdx -> triggerSamplePad(padIdx) },
                onReleaseSamplePad = { padIdx -> releaseSamplePad(padIdx) },
                onStopSamplePad = { padIdx -> stopSamplePad(padIdx) },
                onStopAllSamplePads = { stopAllSamplePads() },
                onSamplePadVolumeChange = { padIdx, vol -> setSamplePadVolume(padIdx, vol) },
                onSamplePadModeChange = { padIdx, mode -> setSamplePadMode(padIdx, mode) },
                onClearSamplePad = { padIdx -> clearSamplePad(padIdx) },
                onDeckGainChange = { deck, db -> handleDeckGainChange(deck, db) },
                onDeckEqChange = { deck, band, db -> handleDeckEqChange(deck, band, db) },
                onResetEq = { handleResetEq() },
                modifier = Modifier.weight(metrics.lowerWorkspaceWeightOpen)
            )
            }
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

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun DeckPanel(
    title: String,
    state: DeckUiState,
    positionProvider: () -> Float,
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
                DeckElapsedDurationReadout(
                    positionProvider = positionProvider,
                    durationSeconds = state.durationSeconds,
                    accent = accent,
                    compact = compact
                )
                Text(
                    "CUE ${DjConsoleMath.formatDeckTime(state.cueSeconds)}",
                    color = if (state.cueSeconds > 0f) DangerAccent else Color(0xFF6B7B8C),
                    fontFamily = FontFamily.Monospace,
                    fontSize = if (compact) 8.sp else 10.sp
                )
            }
        }

        TempoHorizontalSlider(
            valueProvider = { positionProvider().coerceIn(0f, state.durationSeconds.coerceAtLeast(0.01f)) },
            valueRange = 0f..state.durationSeconds.coerceAtLeast(0.01f),
            accent = accent,
            markerValue = if (state.loaded) state.cueSeconds else null,
            enabled = state.loaded && state.durationSeconds > 0f,
            onValueChange = onSeek,
            modifier = Modifier.fillMaxWidth().height(if (compact) 18.dp else 24.dp)
        )

        Spacer(Modifier.weight(1f))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DeckPadButton("LOAD", accent, enabled = !state.loading, highlighted = false, compact = compact, onClick = onLoad, modifier = Modifier.weight(1f))
            DeckPadButton("CUE", DangerAccent, enabled = state.loaded && !state.loading, highlighted = state.cueSeconds > 0f, compact = compact, onClick = onCue, modifier = Modifier.weight(1f))
            DeckPadButton("CUP", accent, enabled = state.loaded && !state.loading, highlighted = false, compact = compact, onClick = onCup, modifier = Modifier.weight(1f))
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DeckPadButton("PLAY", SuccessAccent, enabled = state.loaded && !state.playing && !state.loading, highlighted = state.playing, compact = compact, onClick = onPlay, modifier = Modifier.weight(1f))
            DeckPadButton("PAUSE", accent, enabled = state.playing, highlighted = false, compact = compact, onClick = onPause, modifier = Modifier.weight(1f))
            DeckPadButton("STOP", Color(0xFFB8C5D4), enabled = state.loaded && !state.loading, highlighted = false, compact = compact, onClick = onStop, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun DeckElapsedDurationReadout(
    positionProvider: () -> Float,
    durationSeconds: Float,
    accent: Color,
    compact: Boolean
) {
    Text(
        "${DjConsoleMath.formatDeckTime(positionProvider())} / ${DjConsoleMath.formatDeckTime(durationSeconds)}",
        color = accent,
        fontFamily = FontFamily.Monospace,
        fontSize = if (compact) 9.sp else 12.sp,
        fontWeight = FontWeight.Bold
    )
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
            .height(if (compact) 25.dp else 34.dp)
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
