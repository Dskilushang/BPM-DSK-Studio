package com.dskilushang.bpmdskstudio

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
import com.dskilushang.bpmdskstudio.ui.components.TempoActionButton
import com.dskilushang.bpmdskstudio.ui.components.TempoButtonStyle
import com.dskilushang.bpmdskstudio.ui.components.TempoStatusBadge
import com.dskilushang.bpmdskstudio.ui.theme.BpmHardwareColors
import com.dskilushang.bpmdskstudio.ui.theme.ConsoleResponsiveCalculator
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksColors
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksIcons
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksRadii
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksSpacing
import com.dskilushang.bpmdskstudio.ui.theme.TempoDecksTheme
import com.dskilushang.bpmdskstudio.ui.theme.bpmBrushedFaceplate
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
                        onCreateRecordingPath = { createMixRecordingPath() },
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

    private fun createMixRecordingPath(): String {
        val baseDir = getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: filesDir
        val recDir = File(baseDir, "Recordings")
        recDir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        return File(recDir, "BPM-DSK-Mix-$stamp.wav").absolutePath
    }

    private fun stopAudioPlaybackServiceIfIdle() {
        if (!AudioBridge.isSubsystemInitialized()) return
        val deckAPlaying = runCatching { AudioBridge.nativeIsDeckPlaying(0) }.getOrDefault(false)
        val deckBPlaying = runCatching { AudioBridge.nativeIsDeckPlaying(1) }.getOrDefault(false)
        val samplesPlaying = runCatching { AudioBridge.nativeGetSamplePadsPlayingMask() != 0 }.getOrDefault(false)
        val recording = runCatching { AudioBridge.nativeIsRecording() }.getOrDefault(false)
        if (!deckAPlaying && !deckBPlaying && !samplesPlaying && !recording) {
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
    onCreateRecordingPath: () -> String,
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
    var syncSafetyLimit by remember { mutableStateOf(DjConsoleMath.SyncSafetyLimit.EXTENDED_50) }
    var masterDeckIndex by remember { mutableIntStateOf(-1) }
    var mixerState by remember { mutableStateOf(MixerConsoleState()) }
    val telemetry = remember { StudioTelemetryState() }
    val deckUserStopped = remember { booleanArrayOf(true, true) }
    val consumedEndGeneration = remember { longArrayOf(-1L, -1L) }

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
    var isRecording by remember { mutableStateOf(false) }
    var currentRecordingPath by remember { mutableStateOf<String?>(null) }
    val autoFadeTracker = remember { AutoFadeDiagnosticTracker() }
    var lastLimiterLogMs by remember { mutableStateOf(0L) }
    val lastEqLogMs = remember { LongArray(8) } // 4 params (G,L,M,H) x 2 decks
    val lastEqLogDb = remember { FloatArray(8) { Float.NaN } }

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
        val eff = state.toEffectiveNativeValues()
        AudioBridge.nativeSetDeckVolume(0, eff.deckAVolume)
        AudioBridge.nativeSetDeckVolume(1, eff.deckBVolume)
        AudioBridge.nativeSetMasterVolume(eff.masterVolume)
        AudioBridge.nativeSetCrossfaderCurve(state.fadeCurve.nativeId)
        AudioBridge.nativeSetCrossfader(state.crossfader)
        AudioBridge.nativeSetDeckGainDb(0, eff.deckAGainDb)
        AudioBridge.nativeSetDeckEq(0, 0, eff.deckALowDb)
        AudioBridge.nativeSetDeckEq(0, 1, eff.deckAMidDb)
        AudioBridge.nativeSetDeckEq(0, 2, eff.deckAHighDb)
        AudioBridge.nativeSetDeckGainDb(1, eff.deckBGainDb)
        AudioBridge.nativeSetDeckEq(1, 0, eff.deckBLowDb)
        AudioBridge.nativeSetDeckEq(1, 1, eff.deckBMidDb)
        AudioBridge.nativeSetDeckEq(1, 2, eff.deckBHighDb)
        AudioBridge.nativeSetMasterAgcEnabled(state.masterAgcEnabled)
        AudioBridge.nativeSetDeckPflEnabled(0, state.deckAPfl)
        AudioBridge.nativeSetDeckPflEnabled(1, state.deckBPfl)
        AudioBridge.nativeSetSamplePflEnabled(state.samplePfl)
        AudioBridge.nativeSetSyncSafetyLimits(syncSafetyLimit.minRatio, syncSafetyLimit.maxRatio)
        if (masterDeckIndex in 0..1) {
            AudioBridge.nativeSetMasterDeck(masterDeckIndex)
        }
        AudioBridge.nativeSetDeckPitchEnabled(0, deckA.pitchEnabled)
        AudioBridge.nativeSetDeckPitchPercent(0, deckA.pitchPercent)
        AudioBridge.nativeSetDeckMasterTempoEnabled(0, deckA.masterTempo)
        AudioBridge.nativeSetDeckPitchEnabled(1, deckB.pitchEnabled)
        AudioBridge.nativeSetDeckPitchPercent(1, deckB.pitchPercent)
        AudioBridge.nativeSetDeckMasterTempoEnabled(1, deckB.masterTempo)
        DiagnosticJournal.write(
            "INFO",
            "DSP sync: HPF4=30Hz EQ=110/1k/5kHz LookaheadLim=2.5ms AGC=${if (state.masterAgcEnabled) "ON" else "OFF"} " +
                "volA=${(eff.deckAVolume * 100).roundToInt()}% volB=${(eff.deckBVolume * 100).roundToInt()}% " +
                "mstr=${(eff.masterVolume * 100).roundToInt()}% x=${String.format(java.util.Locale.US, "%.2f", state.crossfader)} " +
                "curve=${state.fadeCurve.shortLabel} | " +
                "A[eq=${if (state.deckAEq.enabled) "ON" else "OFF"} G=${DjConsoleMath.formatDb(eff.deckAGainDb)} L=${DjConsoleMath.formatDb(eff.deckALowDb)} M=${DjConsoleMath.formatDb(eff.deckAMidDb)} H=${DjConsoleMath.formatDb(eff.deckAHighDb)}] " +
                "B[eq=${if (state.deckBEq.enabled) "ON" else "OFF"} G=${DjConsoleMath.formatDb(eff.deckBGainDb)} L=${DjConsoleMath.formatDb(eff.deckBLowDb)} M=${DjConsoleMath.formatDb(eff.deckBMidDb)} H=${DjConsoleMath.formatDb(eff.deckBHighDb)}]"
        )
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
        knownTrack: LibraryTrack? = null,
        autoPlayOnLoaded: Boolean = false
    ) {
        deckUserStopped[deckIndex] = true
        scope.launch {
            updateDeckState(deckIndex) { it.copy(loading = true) }
            status = "Chargement Deck ${if (deckIndex == 0) "A" else "B"}…"
            runCatching {
                if (!ensureEngineReady()) error(status)
                val cachedLibraryTrack = knownTrack
                    ?: librarySnapshot.library.firstOrNull { it.uri == sourceUri.toString() && it.metadataLoaded }
                val loadResult = withContext(Dispatchers.IO) {
                    val (copiedPath, displayName) = copySelectedAudio(sourceUri, deckIndex)
                    val error = AudioBridge.nativeLoadDeck(deckIndex, copiedPath)
                    DiagnosticJournal.write(if (error.isBlank()) "INFO" else "ERROR", "nativeLoadDeck($deckIndex) : ${error.ifBlank { "OK" }}")
                    if (error.isNotBlank()) {
                        runCatching { File(copiedPath).delete() }
                        error("Deck ${if (deckIndex == 0) "A" else "B"} : $error")
                    }
                    onDeckFileCommitted(deckIndex, copiedPath)
                    val len = AudioBridge.nativeGetDeckDurationSeconds(deckIndex).toFloat().coerceAtLeast(0f)
                    val nativeBpm = AudioBridge.nativeGetDeckDetectedBpm(deckIndex).takeIf { it in 40.0..250.0 }
                    val nativeFirstBeat = AudioBridge.nativeGetDeckFirstBeatSeconds(deckIndex).coerceAtLeast(0.0)
                    val nativeConf = AudioBridge.nativeGetDeckBpmConfidence(deckIndex).coerceIn(0.0, 1.0)

                    // Reuse already-extracted metadata whenever available to avoid redundant MediaMetadataRetriever I/O
                    val baseExtracted = if (cachedLibraryTrack != null && cachedLibraryTrack.metadataLoaded) {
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
                    val extracted = if (baseExtracted.bpm == null && nativeBpm != null) {
                        baseExtracted.copy(bpm = nativeBpm)
                    } else {
                        baseExtracted
                    }
                    // Keep C++ BeatGrid activeBpm in sync with verified ID3/library BPM when present
                    if (extracted.bpm != null && (nativeBpm == null || kotlin.math.abs(extracted.bpm - nativeBpm) > 0.25)) {
                        AudioBridge.nativeSetDeckBpmOverride(deckIndex, extracted.bpm)
                    }
                    val finalConf = AudioBridge.nativeGetDeckBpmConfidence(deckIndex).coerceIn(0.0, 1.0)
                    val nativeMaster = AudioBridge.nativeGetMasterDeck()
                    DiagnosticJournal.write(
                        "INFO",
                        String.format(
                            java.util.Locale.US,
                            "Deck %s BeatGrid : BPM=%.2f (native=%s) firstBeat=%.3fs conf=%.2f master=%s",
                            if (deckIndex == 0) "A" else "B",
                            extracted.bpm ?: 0.0,
                            nativeBpm?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "--",
                            nativeFirstBeat,
                            finalConf,
                            if (nativeMaster == 0) "A" else if (nativeMaster == 1) "B" else "--"
                        )
                    )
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
                    Pair(Quadruple(copiedPath, metadata, len, snap), Triple(nativeFirstBeat, finalConf, nativeMaster))
                }
                val (path, trackMetadata, duration, updatedSnapshot) = loadResult.first
                val (loadedFirstBeat, loadedBpmConf, loadedNativeMaster) = loadResult.second
                librarySnapshot = updatedSnapshot
                if (loadedNativeMaster in 0..1) {
                    masterDeckIndex = loadedNativeMaster
                }
                val playlistTracks = updatedSnapshot.tracksForPlaylist(updatedSnapshot.activePlaylistId)
                val resolvedTrackNumber = trackMetadata.uri?.let { uri ->
                    playlistTracks.indexOfFirst { it.uri == uri }.takeIf { it >= 0 }?.plus(1)
                }
                telemetry.setPositionForDeck(deckIndex, 0f)
                val previousDeck = if (deckIndex == 0) deckA else deckB
                val nextGeneration = previousDeck.loadGenerationId + 1L
                consumedEndGeneration[deckIndex] = -1L
                val resolvedRole = if (masterDeckIndex == deckIndex) DeckSyncRole.MASTER else DeckSyncRole.NONE
                updateDeckState(deckIndex) {
                    DeckUiState(
                        metadata = trackMetadata,
                        loaded = true,
                        loading = false,
                        playing = false,
                        durationSeconds = duration,
                        cueSeconds = 0f,
                        trackNumber = resolvedTrackNumber,
                        modes = it.modes,
                        loadGenerationId = nextGeneration,
                        pitchEnabled = it.pitchEnabled,
                        pitchPercent = it.pitchPercent,
                        masterTempo = it.masterTempo,
                        syncRole = resolvedRole,
                        syncLocked = false,
                        syncMultiplier = 1.0,
                        firstBeatSeconds = loadedFirstBeat,
                        bpmConfidence = loadedBpmConf
                    )
                }
                if (autoPlayOnLoaded) {
                    val playErr = AudioBridge.nativePlayDeck(deckIndex)
                    if (playErr.isBlank()) {
                        deckUserStopped[deckIndex] = false
                        updateDeckState(deckIndex) { it.copy(playing = true) }
                        onStartPlaybackService(deckIndex, trackMetadata.title)
                        status = "Deck ${if (deckIndex == 0) "A" else "B"} · lecture \"${trackMetadata.title}\"."
                    } else {
                        onStopPlaybackServiceIfIdle()
                        status = "Deck ${if (deckIndex == 0) "A" else "B"} : $playErr"
                    }
                } else {
                    onStopPlaybackServiceIfIdle()
                    status = "\"${trackMetadata.title}\" prêt dans Deck ${if (deckIndex == 0) "A" else "B"}."
                }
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
        var wasDeckAPlaying = false
        var wasDeckBPlaying = false
        while (engineReady) {
            val running = AudioBridge.isSubsystemInitialized() && AudioBridge.nativeIsAudioRunning()
            if (!running) {
                engineReady = false
                break
            }
            val aPlaying = AudioBridge.nativeIsDeckPlaying(0)
            val bPlaying = AudioBridge.nativeIsDeckPlaying(1)
            val fading = AudioBridge.nativeIsAutoFadeActive()

            var posA = telemetry.deckAPositionSeconds
            var durA = deckA.durationSeconds
            if (deckA.loaded) {
                posA = AudioBridge.nativeGetDeckPositionSeconds(0).toFloat().coerceAtLeast(0f)
                durA = AudioBridge.nativeGetDeckDurationSeconds(0).toFloat().coerceAtLeast(0f)
                val cueA = AudioBridge.nativeGetDeckCueSeconds(0).toFloat().coerceAtLeast(0f)
                telemetry.setPositionForDeck(0, posA)
                if (TelemetryPolicy.shouldUpdateDeckStructural(deckA, aPlaying, durA, cueA)) {
                    deckA = deckA.copy(playing = aPlaying, durationSeconds = durA, cueSeconds = cueA)
                }
            }
            var posB = telemetry.deckBPositionSeconds
            var durB = deckB.durationSeconds
            if (deckB.loaded) {
                posB = AudioBridge.nativeGetDeckPositionSeconds(1).toFloat().coerceAtLeast(0f)
                durB = AudioBridge.nativeGetDeckDurationSeconds(1).toFloat().coerceAtLeast(0f)
                val cueB = AudioBridge.nativeGetDeckCueSeconds(1).toFloat().coerceAtLeast(0f)
                telemetry.setPositionForDeck(1, posB)
                if (TelemetryPolicy.shouldUpdateDeckStructural(deckB, bPlaying, durB, cueB)) {
                    deckB = deckB.copy(playing = bPlaying, durationSeconds = durB, cueSeconds = cueB)
                }
            }

            // Guarded natural end-of-track handling for Auto-Next (->), Repeat, and Shuffle
            val activePlaylistTracks = librarySnapshot.tracksForPlaylist(librarySnapshot.activePlaylistId)
            for (deckIdx in 0..1) {
                val deckState = if (deckIdx == 0) deckA else deckB
                val wasPlaying = if (deckIdx == 0) wasDeckAPlaying else wasDeckBPlaying
                val nowPlaying = if (deckIdx == 0) aPlaying else bPlaying
                val pos = if (deckIdx == 0) posA else posB
                val dur = if (deckIdx == 0) durA else durB
                if (DeckAutoAdvancePolicy.isNaturalTrackEnd(
                        wasPlaying = wasPlaying,
                        nowPlaying = nowPlaying,
                        userStoppedOrPaused = deckUserStopped[deckIdx],
                        alreadyConsumedForGeneration = consumedEndGeneration[deckIdx] == deckState.loadGenerationId,
                        loaded = deckState.loaded,
                        loading = deckState.loading,
                        positionSeconds = pos,
                        durationSeconds = dur
                    )
                ) {
                    consumedEndGeneration[deckIdx] = deckState.loadGenerationId
                    val decision = DeckAutoAdvancePolicy.resolveTrackEndAction(
                        modes = deckState.modes,
                        currentTrackUri = deckState.metadata.uri,
                        playlistTracks = activePlaylistTracks
                    )
                    when (decision.action) {
                        TrackEndActionType.REPEAT_CURRENT -> {
                            AudioBridge.nativeSeekDeck(deckIdx, 0.0)
                            telemetry.setPositionForDeck(deckIdx, 0f)
                            val err = AudioBridge.nativePlayDeck(deckIdx)
                            if (err.isBlank()) {
                                deckUserStopped[deckIdx] = false
                                consumedEndGeneration[deckIdx] = -1L
                                updateDeckState(deckIdx) { it.copy(playing = true) }
                                onStartPlaybackService(deckIdx, deckState.fileName)
                                DiagnosticJournal.write("INFO", "Deck ${if (deckIdx == 0) "A" else "B"} · Repeat relancé.")
                            }
                        }
                        TrackEndActionType.LOAD_AND_PLAY_TRACK -> {
                            val nextTrack = decision.targetTrack
                            if (nextTrack != null) {
                                DiagnosticJournal.write(
                                    "INFO",
                                    "Deck ${if (deckIdx == 0) "A" else "B"} · Auto-Next -> ${nextTrack.title}"
                                )
                                loadAudioAsync(
                                    deckIndex = deckIdx,
                                    sourceUri = Uri.parse(nextTrack.uri),
                                    addToActivePlaylist = false,
                                    knownTitle = nextTrack.title,
                                    knownTrack = nextTrack,
                                    autoPlayOnLoaded = true
                                )
                            }
                        }
                        TrackEndActionType.NONE -> Unit
                    }
                }
            }
            wasDeckAPlaying = aPlaying
            wasDeckBPlaying = bPlaying

            val syncCrossfader = fading || wasFading
            val liveCrossfader = if (syncCrossfader) AudioBridge.nativeGetCrossfader() else mixerState.crossfader
            val liveProgress = if (fading) AudioBridge.nativeGetAutoFadeProgress() else if (wasFading) 1f else 0f
            val liveGainA = AudioBridge.nativeGetDeckFadeGain(0)
            val liveGainB = AudioBridge.nativeGetDeckFadeGain(1)
            telemetry.updateFadeTelemetry(
                crossfader = liveCrossfader,
                progress = liveProgress,
                gainA = liveGainA,
                gainB = liveGainB
            )
            autoFadeTracker.onTelemetryTick(
                engineFading = fading,
                crossfader = liveCrossfader,
                progress = liveProgress,
                gainA = liveGainA,
                gainB = liveGainB
            ).forEach { event ->
                DiagnosticJournal.write("INFO", event)
            }

            val levelA = AudioBridge.nativeGetDeckLevel(0)
            val levelB = AudioBridge.nativeGetDeckLevel(1)
            val preEqA = AudioBridge.nativeGetDeckPreEqPeak(0)
            val preEqB = AudioBridge.nativeGetDeckPreEqPeak(1)
            val prePeakA = AudioBridge.nativeGetDeckPreFaderPeak(0)
            val prePeakB = AudioBridge.nativeGetDeckPreFaderPeak(1)
            val sampleLevel = AudioBridge.nativeGetSampleMixLevel()
            val preLimMaster = AudioBridge.nativeGetMasterPreLimiterPeak()
            val masterLvl = AudioBridge.nativeGetMasterLevel()
            val limiterGrDb = AudioBridge.nativeGetMasterLimiterGainReductionDb()
            val nanCount = AudioBridge.nativeGetDspNonFiniteCount()
            val clipCount = AudioBridge.nativeGetDspClipCount()
            telemetry.updateLevels(
                levelA = levelA,
                levelB = levelB,
                master = masterLvl,
                preFaderPeakA = prePeakA,
                preFaderPeakB = prePeakB,
                sampleLevel = sampleLevel,
                limiterGrDb = limiterGrDb,
                preEqPeakA = preEqA,
                preEqPeakB = preEqB,
                masterPreLimPeak = preLimMaster
            )
            // Poll Beatgrid phase & Pro SYNC telemetry (isolated from structural recomposition)
            val phaseA = AudioBridge.nativeGetDeckBeatPhase(0).toFloat()
            val phaseB = AudioBridge.nativeGetDeckBeatPhase(1).toFloat()
            val errBeatsA = AudioBridge.nativeGetDeckPhaseErrorBeats(0).toFloat()
            val errBeatsB = AudioBridge.nativeGetDeckPhaseErrorBeats(1).toFloat()
            val errMsA = AudioBridge.nativeGetDeckPhaseErrorMs(0).toFloat()
            val errMsB = AudioBridge.nativeGetDeckPhaseErrorMs(1).toFloat()
            telemetry.updateSyncTelemetry(
                phaseA = phaseA,
                phaseB = phaseB,
                errBeatsA = errBeatsA,
                errBeatsB = errBeatsB,
                errMsA = errMsA,
                errMsB = errMsB
            )
            val nativeMaster = AudioBridge.nativeGetMasterDeck()
            if (nativeMaster != masterDeckIndex) {
                masterDeckIndex = nativeMaster
            }
            val syncLockedA = AudioBridge.nativeIsDeckSyncLocked(0)
            val syncLockedB = AudioBridge.nativeIsDeckSyncLocked(1)
            val roleA = when {
                nativeMaster == 0 -> DeckSyncRole.MASTER
                syncLockedA -> DeckSyncRole.SLAVE
                else -> DeckSyncRole.NONE
            }
            val roleB = when {
                nativeMaster == 1 -> DeckSyncRole.MASTER
                syncLockedB -> DeckSyncRole.SLAVE
                else -> DeckSyncRole.NONE
            }
            val livePitchA = if (syncLockedA) {
                ((AudioBridge.nativeGetDeckEffectiveSpeedRatio(0) - 1.0) * 100.0).toFloat()
            } else {
                deckA.pitchPercent
            }
            val livePitchB = if (syncLockedB) {
                ((AudioBridge.nativeGetDeckEffectiveSpeedRatio(1) - 1.0) * 100.0).toFloat()
            } else {
                deckB.pitchPercent
            }
            if (deckA.syncRole != roleA || deckA.syncLocked != syncLockedA ||
                (syncLockedA && kotlin.math.abs(deckA.pitchPercent - livePitchA) >= 0.08f)
            ) {
                deckA = deckA.copy(
                    syncRole = roleA,
                    syncLocked = syncLockedA,
                    pitchPercent = livePitchA,
                    syncMultiplier = if (syncLockedA) AudioBridge.nativeGetDeckSyncMultiplier(0) else 1.0
                )
            }
            if (deckB.syncRole != roleB || deckB.syncLocked != syncLockedB ||
                (syncLockedB && kotlin.math.abs(deckB.pitchPercent - livePitchB) >= 0.08f)
            ) {
                deckB = deckB.copy(
                    syncRole = roleB,
                    syncLocked = syncLockedB,
                    pitchPercent = livePitchB,
                    syncMultiplier = if (syncLockedB) AudioBridge.nativeGetDeckSyncMultiplier(1) else 1.0
                )
            }
            val anyEqActive = kotlin.math.abs(mixerState.deckAEq.gainDb) >= 0.3f ||
                kotlin.math.abs(mixerState.deckAEq.lowDb) >= 0.3f ||
                kotlin.math.abs(mixerState.deckAEq.midDb) >= 0.3f ||
                kotlin.math.abs(mixerState.deckAEq.highDb) >= 0.3f ||
                kotlin.math.abs(mixerState.deckBEq.gainDb) >= 0.3f ||
                kotlin.math.abs(mixerState.deckBEq.lowDb) >= 0.3f ||
                kotlin.math.abs(mixerState.deckBEq.midDb) >= 0.3f ||
                kotlin.math.abs(mixerState.deckBEq.highDb) >= 0.3f
            val shouldAuditLog = (aPlaying || bPlaying) && (
                anyEqActive ||
                    limiterGrDb <= -0.3f ||
                    preLimMaster >= 0.85f ||
                    nanCount > 0L ||
                    clipCount > 0L
                )
            if (shouldAuditLog) {
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastLimiterLogMs >= 2000L) {
                    lastLimiterLogMs = nowMs
                    DiagnosticJournal.write(
                        if (nanCount > 0L || clipCount > 0L) "WARN" else "INFO",
                        DspDiagnosticFormatter.formatStageAuditSnapshot(
                            deckAEq = mixerState.deckAEq,
                            deckBEq = mixerState.deckBEq,
                            preEqA = preEqA,
                            postEqA = prePeakA,
                            postFaderA = levelA,
                            preEqB = preEqB,
                            postEqB = prePeakB,
                            postFaderB = levelB,
                            samplePeak = sampleLevel,
                            preLimMaster = preLimMaster,
                            postLimMaster = masterLvl,
                            limiterGrDb = limiterGrDb,
                            nanCount = nanCount,
                            clipCount = clipCount
                        )
                    )
                }
            }
            if (TelemetryPolicy.shouldUpdateMixerStructural(mixerState, fading, wasFading, liveCrossfader)) {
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

            val recActive = AudioBridge.nativeIsRecording()
            if (isRecording != recActive) {
                isRecording = recActive
            }
            if (recActive) {
                telemetry.recordingDurationSeconds =
                    AudioBridge.nativeGetRecordingDurationSeconds().toFloat().coerceAtLeast(0f)
            }

            val anyPlaying = aPlaying || bPlaying || sampleMask != 0 || recActive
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
            deckUserStopped[deckIndex] = false
            consumedEndGeneration[deckIndex] = -1L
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
        deckUserStopped[deckIndex] = true
        AudioBridge.nativePauseDeck(deckIndex)
        val label = if (deckIndex == 0) "A" else "B"
        DiagnosticJournal.write("INFO", "PAUSE Deck $label.")
        updateDeckState(deckIndex) { it.copy(playing = false) }
        onStopPlaybackServiceIfIdle()
        status = "Deck $label en pause."
    }

    fun handleDeckStop(deckIndex: Int) {
        deckUserStopped[deckIndex] = true
        AudioBridge.nativeStopDeck(deckIndex)
        val label = if (deckIndex == 0) "A" else "B"
        DiagnosticJournal.write("INFO", "STOP Deck $label.")
        telemetry.setPositionForDeck(deckIndex, 0f)
        updateDeckState(deckIndex) { it.copy(playing = false) }
        onStopPlaybackServiceIfIdle()
        status = "Deck $label arrêté (00:00)."
    }

    fun handleDeckCue(deckIndex: Int) {
        deckUserStopped[deckIndex] = true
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
            deckUserStopped[deckIndex] = false
            consumedEndGeneration[deckIndex] = -1L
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

    fun handleDeckSeek(deckIndex: Int, targetSeconds: Float) {
        val deck = if (deckIndex == 0) deckA else deckB
        val clamped = targetSeconds.coerceIn(0f, deck.durationSeconds.coerceAtLeast(0f))
        if (deck.durationSeconds > 1f && clamped >= deck.durationSeconds - 0.5f) {
            deckUserStopped[deckIndex] = true
        }
        if (engineReady) AudioBridge.nativeSeekDeck(deckIndex, clamped.toDouble())
        telemetry.setPositionForDeck(deckIndex, clamped)
    }

    fun handleDeckSearch(deckIndex: Int, deltaSeconds: Float) {
        val deck = if (deckIndex == 0) deckA else deckB
        if (!deck.loaded || deck.durationSeconds <= 0f) return
        val nextPos = DeckAutoAdvancePolicy.computeSearchPosition(
            currentPositionSeconds = telemetry.positionForDeck(deckIndex),
            durationSeconds = deck.durationSeconds,
            deltaSeconds = deltaSeconds
        )
        handleDeckSeek(deckIndex, nextPos)
    }

    fun handleDeckTrackStep(deckIndex: Int, step: Int) {
        val deck = if (deckIndex == 0) deckA else deckB
        val currentPos = telemetry.positionForDeck(deckIndex)
        if (step < 0 && DeckAutoAdvancePolicy.shouldRestartCurrentOnPrev(deck.loaded, currentPos)) {
            handleDeckSeek(deckIndex, 0f)
            status = "Deck ${if (deckIndex == 0) "A" else "B"} · retour début piste (00:00)."
            return
        }
        val activeTracks = librarySnapshot.tracksForPlaylist(librarySnapshot.activePlaylistId)
        val target = DeckAutoAdvancePolicy.resolveTrackStep(step, deck.metadata.uri, activeTracks)
        if (target == null) {
            status = "Playlist active vide ou sans piste disponible."
            return
        }
        loadAudioAsync(
            deckIndex = deckIndex,
            sourceUri = Uri.parse(target.uri),
            addToActivePlaylist = false,
            knownTitle = target.title,
            knownTrack = target,
            autoPlayOnLoaded = deck.playing
        )
    }

    fun handleStartAutoFadeDirection(direction: AutoFadeDirection) {
        scope.launch {
            if (ensureEngineReady()) {
                val dur = mixerState.fadeDurationSeconds
                val curve = mixerState.fadeCurve
                val currentX = AudioBridge.nativeGetCrossfader()
                val outcome = autoFadeTracker.onStartCommand(
                    newDirection = direction,
                    newCurve = curve,
                    newDurationSeconds = dur,
                    currentCrossfader = currentX
                )
                outcome.logEvents.forEach { DiagnosticJournal.write("INFO", it) }

                if (!outcome.shouldStartEngine) {
                    val targetX = direction.targetCrossfader
                    val (gA, gB) = DjConsoleMath.evaluateFadeCurve(curve, targetX)
                    telemetry.updateFadeTelemetry(crossfader = targetX, progress = 1f, gainA = gA, gainB = gB)
                    mixerState = mixerState.copy(
                        crossfader = targetX,
                        fadeDirection = direction,
                        autoFadeActive = false
                    )
                    status = "Crossfader déjà en position cible (${direction.shortLabel})."
                    return@launch
                }

                AudioBridge.nativeStartAutoFade(direction.nativeId, dur, curve.nativeId)
                // Authentic BPM Studio Pro "W" (Wait/Auto-Start): launch destination Deck automatically
                if (mixerState.autoFadeAutoStartDeck) {
                    val destIdx = if (direction == AutoFadeDirection.A_TO_B) 1 else 0
                    val destDeck = if (destIdx == 0) deckA else deckB
                    if (destDeck.loaded && !destDeck.playing) {
                        DiagnosticJournal.write("INFO", "AutoFade W(Auto-Start) -> PLAY Deck ${if (destIdx == 0) "A" else "B"}.")
                        handleDeckPlay(destIdx)
                    }
                }
                telemetry.autoFadeProgress = 0f
                mixerState = mixerState.copy(
                    fadeDirection = direction,
                    autoFadeActive = true
                )
                status = "Transition ${direction.label} · ${curve.label} (${dur.roundToInt()}s)."
            }
        }
    }

    fun handleToggleDeckPitch(deckIndex: Int) {
        val current = if (deckIndex == 0) deckA else deckB
        val next = !current.pitchEnabled
        updateDeckState(deckIndex) {
            it.copy(
                pitchEnabled = next,
                syncLocked = if (!next) false else it.syncLocked,
                syncRole = if (!next && it.syncRole == DeckSyncRole.SLAVE) DeckSyncRole.NONE else it.syncRole
            )
        }
        if (engineReady) AudioBridge.nativeSetDeckPitchEnabled(deckIndex, next)
        val label = if (deckIndex == 0) "A" else "B"
        DiagnosticJournal.write("INFO", "Deck $label PITCH : ${if (next) "ON (${DjConsoleMath.formatPitchPercent(current.pitchPercent, true)})" else "OFF"}")
        status = "Player $label · Pitch ${if (next) "ON (${DjConsoleMath.formatPitchPercent(current.pitchPercent, true)})" else "OFF"}."
    }

    fun handleDeckPitchPercentChange(deckIndex: Int, percent: Float) {
        val clamped = DjConsoleMath.clampExtendedPitchPercent(percent, syncSafetyLimit)
        val autoEnable = kotlin.math.abs(clamped) >= 0.15f
        val current = if (deckIndex == 0) deckA else deckB
        val nextEnabled = if (autoEnable) true else current.pitchEnabled
        updateDeckState(deckIndex) {
            it.copy(
                pitchEnabled = nextEnabled,
                pitchPercent = clamped,
                syncLocked = false,
                syncRole = if (it.syncRole == DeckSyncRole.SLAVE) DeckSyncRole.NONE else it.syncRole
            )
        }
        if (engineReady) {
            AudioBridge.nativeSetDeckPitchEnabled(deckIndex, nextEnabled)
            AudioBridge.nativeSetDeckPitchPercent(deckIndex, clamped)
        }
    }

    fun handleDeckPitchBendChange(deckIndex: Int, direction: Int) {
        val clampedDir = direction.coerceIn(-1, 1)
        updateDeckState(deckIndex) { it.copy(pitchBendDirection = clampedDir) }
        if (engineReady) {
            AudioBridge.nativeSetDeckPitchBendPercent(deckIndex, clampedDir * DjConsoleMath.PITCH_BEND_PERCENT)
        }
    }

    fun handleToggleDeckMasterTempo(deckIndex: Int) {
        val current = if (deckIndex == 0) deckA else deckB
        val next = !current.masterTempo
        updateDeckState(deckIndex) { it.copy(masterTempo = next) }
        if (engineReady) AudioBridge.nativeSetDeckMasterTempoEnabled(deckIndex, next)
        val label = if (deckIndex == 0) "A" else "B"
        DiagnosticJournal.write("INFO", "Deck $label Master Tempo (Key-Lock) : ${if (next) "ON" else "OFF"}")
        status = "Player $label · Master Tempo ${if (next) "ON (tonalité verrouillée)" else "OFF"}."
    }

    fun handleSetMasterDeck(deckIndex: Int) {
        val otherIndex = 1 - deckIndex
        val targetDeck = if (deckIndex == 0) deckA else deckB
        if (!targetDeck.loaded) return
        if (engineReady) {
            AudioBridge.nativeSetMasterDeck(deckIndex)
        }
        masterDeckIndex = deckIndex
        // CRITICAL RULE: Master deck keeps its exact current pitch & BPM untouched
        updateDeckState(deckIndex) {
            it.copy(syncRole = DeckSyncRole.MASTER, syncLocked = false, syncMultiplier = 1.0)
        }
        updateDeckState(otherIndex) {
            it.copy(syncRole = if (it.syncLocked) DeckSyncRole.SLAVE else DeckSyncRole.NONE)
        }
        val label = if (deckIndex == 0) "A" else "B"
        val effTxt = targetDeck.effectiveBpm()?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "--"
        DiagnosticJournal.write("INFO", "Deck $label défini comme MASTER (BPM réf=$effTxt · pitch inchangé).")
        status = "Player $label · MASTER ($effTxt BPM)."
    }

    fun handleCycleSyncSafetyLimit() {
        val next = syncSafetyLimit.next()
        syncSafetyLimit = next
        if (engineReady) {
            AudioBridge.nativeSetSyncSafetyLimits(next.minRatio, next.maxRatio)
            // Refresh any currently locked Slave deck against the new limit
            if (deckA.syncLocked) {
                AudioBridge.nativeEnableDeckSync(0, beatAlign = false, allowHalfDouble = true)
            } else if (deckB.syncLocked) {
                AudioBridge.nativeEnableDeckSync(1, beatAlign = false, allowHalfDouble = true)
            }
        }
        DiagnosticJournal.write("INFO", "SYNC limite de sécurité : ${next.label} (${next.minRatio}x..${next.maxRatio}x).")
        status = "Plage SYNC/Pitch : ${next.label} (${next.minRatio}x..${next.maxRatio}x)."
    }

    fun handleSyncDeckBpm(deckIndex: Int) {
        val otherIndex = 1 - deckIndex
        val source = if (deckIndex == 0) deckA else deckB
        val target = if (deckIndex == 0) deckB else deckA
        val label = if (deckIndex == 0) "A" else "B"
        val otherLabel = if (deckIndex == 0) "B" else "A"

        // Toggle OFF if already locked in SYNC
        if (source.syncLocked) {
            if (engineReady) AudioBridge.nativeDisableDeckSync(deckIndex)
            updateDeckState(deckIndex) {
                it.copy(syncLocked = false, syncRole = DeckSyncRole.NONE, syncMultiplier = 1.0)
            }
            DiagnosticJournal.write("INFO", "Deck $label SYNC OFF (vitesse libre à ${DjConsoleMath.formatPitchPercent(source.pitchPercent, source.pitchEnabled)}).")
            status = "Player $label · SYNC désactivé."
            return
        }

        val plan = DjConsoleMath.computeProSyncPlan(
            slaveBaseBpm = source.metadata.bpm,
            masterEffectiveBpm = target.effectiveBpm(),
            safetyLimit = syncSafetyLimit,
            allowHalfDouble = true
        )
        if (plan == null) {
            status = "Sync $label→$otherLabel indisponible : BPM requis sur les deux Decks."
            DiagnosticJournal.write("WARN", "Sync Deck $label ignoré (BPM manquant sur A ou B).")
            return
        }

        var appliedPitch = plan.pitchPercent
        var appliedMult = plan.relation.multiplier
        var phaseErrMs = 0.0
        if (engineReady) {
            source.metadata.bpm?.let { AudioBridge.nativeSetDeckBpmOverride(deckIndex, it) }
            target.metadata.bpm?.let { AudioBridge.nativeSetDeckBpmOverride(otherIndex, it) }
            AudioBridge.nativeSetSyncSafetyLimits(syncSafetyLimit.minRatio, syncSafetyLimit.maxRatio)
            val ok = AudioBridge.nativeEnableDeckSync(deckIndex, beatAlign = true, allowHalfDouble = true)
            if (ok) {
                val liveRatio = AudioBridge.nativeGetDeckEffectiveSpeedRatio(deckIndex)
                appliedPitch = ((liveRatio - 1.0) * 100.0).toFloat()
                appliedMult = AudioBridge.nativeGetDeckSyncMultiplier(deckIndex)
                phaseErrMs = AudioBridge.nativeGetDeckPhaseErrorMs(deckIndex)
                telemetry.setPositionForDeck(deckIndex, AudioBridge.nativeGetDeckPositionSeconds(deckIndex).toFloat().coerceAtLeast(0f))
            }
        }

        masterDeckIndex = otherIndex
        // NEVER alter Master deck pitch/BPM — only mark its role as MASTER
        updateDeckState(otherIndex) {
            it.copy(syncRole = DeckSyncRole.MASTER, syncLocked = false, syncMultiplier = 1.0)
        }
        updateDeckState(deckIndex) {
            it.copy(
                pitchEnabled = true,
                pitchPercent = appliedPitch,
                syncRole = DeckSyncRole.SLAVE,
                syncLocked = true,
                syncMultiplier = appliedMult
            )
        }

        val eff = DjConsoleMath.computeEffectiveBpm(source.metadata.bpm, true, appliedPitch)
        val pctTxt = DjConsoleMath.formatPitchPercent(appliedPitch, true)
        val modeTag = when {
            appliedMult < 0.75 -> "1:2 HALF"
            appliedMult > 1.5 -> "2:1 DBL"
            else -> "1:1"
        }
        val clampNote = if (plan.clampedBySafetyLimit) " [LIM ${syncSafetyLimit.label}]" else ""
        DiagnosticJournal.write(
            "INFO",
            String.format(
                java.util.Locale.US,
                "SYNC ON: Slave %s (%.1f->%.1f BPM, %s, %s) -> Master %s (%.1f BPM) | err=%.1fms conf=%.2f%s",
                label,
                source.metadata.bpm ?: 0.0,
                eff ?: 0.0,
                pctTxt,
                modeTag,
                otherLabel,
                plan.masterEffectiveBpm,
                phaseErrMs,
                source.bpmConfidence,
                clampNote
            )
        )
        status = "Player $label SYNC $modeTag -> $otherLabel ($pctTxt · ${String.format(java.util.Locale.US, "%.1f", eff ?: 0.0)} BPM)$clampNote."
    }

    fun handleTriggerHotCue(deckIndex: Int, slot: Int) {
        if (!engineReady) return
        val current = if (deckIndex == 0) deckA else deckB
        if (!current.loaded) return
        val wasSet = current.hotCuesSeconds.getOrNull(slot) != null
        val pos = AudioBridge.nativeTriggerDeckHotCue(deckIndex, slot).toFloat()
        if (pos < 0f) return
        val nextCues = current.hotCuesSeconds.toMutableList()
        while (nextCues.size < 3) nextCues.add(null)
        nextCues[slot] = pos
        if (wasSet) {
            telemetry.setPositionForDeck(deckIndex, pos)
        }
        updateDeckState(deckIndex) { it.copy(hotCuesSeconds = nextCues) }
        val label = if (deckIndex == 0) "A" else "B"
        val slotChar = listOf("A", "B", "C").getOrElse(slot) { "?" }
        val timeTxt = DjConsoleMath.formatDeckTime(pos)
        DiagnosticJournal.write("INFO", "Deck $label HotCue $slotChar ${if (wasSet) "JUMP" else "SET"} -> $timeTxt")
        status = "Player $label · Hot Cue $slotChar ${if (wasSet) "rappelé" else "mémorisé"} ($timeTxt)."
    }

    fun handleClearHotCue(deckIndex: Int, slot: Int) {
        if (engineReady) AudioBridge.nativeClearDeckHotCue(deckIndex, slot)
        val current = if (deckIndex == 0) deckA else deckB
        val nextCues = current.hotCuesSeconds.toMutableList()
        while (nextCues.size < 3) nextCues.add(null)
        nextCues[slot] = null
        updateDeckState(deckIndex) { it.copy(hotCuesSeconds = nextCues) }
        val label = if (deckIndex == 0) "A" else "B"
        val slotChar = listOf("A", "B", "C").getOrElse(slot) { "?" }
        DiagnosticJournal.write("INFO", "Deck $label HotCue $slotChar CLEAR")
        status = "Player $label · Hot Cue $slotChar effacé."
    }

    fun handleToggleDeckLoop(deckIndex: Int) {
        if (!engineReady) return
        val current = if (deckIndex == 0) deckA else deckB
        if (!current.loaded) return
        val autoLen = DjConsoleMath.computeAutoLoopSeconds(current.effectiveBpm(), beats = 4)
        val active = AudioBridge.nativeToggleDeckLoop(deckIndex, autoLen)
        val inSec = AudioBridge.nativeGetDeckLoopInSeconds(deckIndex).toFloat()
        val outSec = AudioBridge.nativeGetDeckLoopOutSeconds(deckIndex).toFloat()
        updateDeckState(deckIndex) {
            it.copy(
                loopActive = active,
                loopInSeconds = if (outSec > inSec) inSec else null,
                loopOutSeconds = if (outSec > inSec) outSec else null
            )
        }
        val label = if (deckIndex == 0) "A" else "B"
        DiagnosticJournal.write(
            "INFO",
            "Deck $label LOOP ${if (active) "ON (${DjConsoleMath.formatDeckTime(inSec)}-${DjConsoleMath.formatDeckTime(outSec)})" else "OFF"}"
        )
        status = if (active) {
            "Player $label · Loop actif (${DjConsoleMath.formatDeckTime(inSec)} → ${DjConsoleMath.formatDeckTime(outSec)})."
        } else {
            "Player $label · Loop désactivé (appui long pour effacer)."
        }
    }

    fun handleClearDeckLoop(deckIndex: Int) {
        if (engineReady) AudioBridge.nativeClearDeckLoop(deckIndex)
        updateDeckState(deckIndex) { it.copy(loopActive = false, loopInSeconds = null, loopOutSeconds = null) }
        val label = if (deckIndex == 0) "A" else "B"
        DiagnosticJournal.write("INFO", "Deck $label LOOP CLEAR")
        status = "Player $label · boucle réinitialisée."
    }

    fun handleToggleDeckPfl(deckIndex: Int) {
        val next = if (deckIndex == 0) !mixerState.deckAPfl else !mixerState.deckBPfl
        mixerState = if (deckIndex == 0) mixerState.copy(deckAPfl = next) else mixerState.copy(deckBPfl = next)
        if (engineReady) AudioBridge.nativeSetDeckPflEnabled(deckIndex, next)
        val anyPfl = mixerState.deckAPfl || mixerState.deckBPfl || mixerState.samplePfl
        val label = if (deckIndex == 0) "A" else "B"
        DiagnosticJournal.write("INFO", "PFL MON Player $label=${if (next) "ON" else "OFF"} (Split-Cue=${if (anyPfl) "L=Master,R=Cue" else "Stereo"})")
        status = if (anyPfl) {
            "MON Player $label ${if (next) "ON" else "OFF"} · Split-Cue actif (G=Master, D=Pré-écoute)."
        } else {
            "Sortie Master stéréo normale rétablie."
        }
    }

    fun handleToggleSamplePfl() {
        val next = !mixerState.samplePfl
        mixerState = mixerState.copy(samplePfl = next)
        if (engineReady) AudioBridge.nativeSetSamplePflEnabled(next)
        val anyPfl = mixerState.deckAPfl || mixerState.deckBPfl || mixerState.samplePfl
        DiagnosticJournal.write("INFO", "PFL MON Sampler=${if (next) "ON" else "OFF"} (Split-Cue=${if (anyPfl) "L=Master,R=Cue" else "Stereo"})")
        status = if (anyPfl) "MON Sampler ${if (next) "ON" else "OFF"} · Split-Cue (G=Master, D=Pré-écoute)." else "Sortie Master stéréo normale rétablie."
    }

    fun handleToggleMasterAgc() {
        val next = !mixerState.masterAgcEnabled
        mixerState = mixerState.copy(masterAgcEnabled = next)
        if (engineReady) AudioBridge.nativeSetMasterAgcEnabled(next)
        DiagnosticJournal.write("INFO", "Master AGC : ${if (next) "ON (-14 dBFS RMS)" else "OFF"}")
        status = "Master AGC (contrôle auto de gain) : ${if (next) "ON" else "OFF"}."
    }

    fun handleToggleAutoFadeWait() {
        val next = !mixerState.autoFadeAutoStartDeck
        mixerState = mixerState.copy(autoFadeAutoStartDeck = next)
        DiagnosticJournal.write("INFO", "AutoFade W (Auto-Start Deck cible) : ${if (next) "ON" else "OFF"}")
        status = "AutoFade W (démarrage auto du Deck cible) : ${if (next) "ON" else "OFF"}."
    }

    fun handleToggleRecording() {
        scope.launch {
            if (isRecording) {
                val dur = telemetry.recordingDurationSeconds
                val path = currentRecordingPath
                withContext(Dispatchers.IO) {
                    AudioBridge.nativeStopRecording()
                }
                isRecording = false
                telemetry.recordingDurationSeconds = 0f
                val fileName = path?.let { File(it).name } ?: "mix.wav"
                DiagnosticJournal.write("INFO", "REC STOP : $fileName (${DjConsoleMath.formatDeckTime(dur)}) -> ${path.orEmpty()}")
                status = "Enregistrement sauvegardé : $fileName (${DjConsoleMath.formatDeckTime(dur)})."
                onStopPlaybackServiceIfIdle()
            } else {
                if (!ensureEngineReady()) return@launch
                val path = onCreateRecordingPath()
                val err = withContext(Dispatchers.IO) { AudioBridge.nativeStartRecording(path) }
                if (err.isBlank()) {
                    currentRecordingPath = path
                    isRecording = true
                    telemetry.recordingDurationSeconds = 0f
                    onStartPlaybackService(0, "REC · ${File(path).name}")
                    DiagnosticJournal.write("INFO", "REC START : $path")
                    status = "Enregistrement Master WAV en cours (${File(path).name})…"
                } else {
                    DiagnosticJournal.write("ERROR", "REC START échoué : $err")
                    status = "Erreur enregistrement : $err"
                }
            }
        }
    }

    fun logEqParamIfNeeded(deckIndex: Int, slotIndex: Int, paramName: String, requestedDb: Float, eqState: DeckEqState) {
        val idx = (deckIndex.coerceIn(0, 1) * 4) + slotIndex.coerceIn(0, 3)
        val nowMs = System.currentTimeMillis()
        val prevDb = lastEqLogDb[idx]
        val delta = if (prevDb.isNaN()) Float.MAX_VALUE else kotlin.math.abs(requestedDb - prevDb)
        val elapsed = nowMs - lastEqLogMs[idx]
        if (elapsed >= 250L || delta >= 1.5f || (kotlin.math.abs(requestedDb) < 0.05f && delta >= 0.1f)) {
            lastEqLogMs[idx] = nowMs
            lastEqLogDb[idx] = requestedDb
            val natGain = if (engineReady) AudioBridge.nativeGetDeckGainDb(deckIndex) else Float.NaN
            val natLow = if (engineReady) AudioBridge.nativeGetDeckEqDb(deckIndex, 0) else Float.NaN
            val natMid = if (engineReady) AudioBridge.nativeGetDeckEqDb(deckIndex, 1) else Float.NaN
            val natHigh = if (engineReady) AudioBridge.nativeGetDeckEqDb(deckIndex, 2) else Float.NaN
            DiagnosticJournal.write(
                "INFO",
                DspDiagnosticFormatter.formatEqParamChange(
                    deckIndex = deckIndex,
                    paramName = paramName,
                    requestedDb = requestedDb,
                    eqState = eqState,
                    nativeGainDb = natGain,
                    nativeLowDb = natLow,
                    nativeMidDb = natMid,
                    nativeHighDb = natHigh
                )
            )
        }
    }

    fun handleDeckGainChange(deckIndex: Int, gainDb: Float) {
        val clamped = gainDb.coerceIn(-12f, 12f)
        val updatedEq = if (deckIndex == 0) {
            mixerState.deckAEq.copy(gainDb = clamped)
        } else {
            mixerState.deckBEq.copy(gainDb = clamped)
        }
        mixerState = if (deckIndex == 0) {
            mixerState.copy(deckAEq = updatedEq)
        } else {
            mixerState.copy(deckBEq = updatedEq)
        }
        if (engineReady) AudioBridge.nativeSetDeckGainDb(deckIndex, clamped)
        logEqParamIfNeeded(deckIndex, 0, "GAIN", clamped, updatedEq)
    }

    fun handleDeckEqChange(deckIndex: Int, band: Int, gainDb: Float) {
        val clamped = gainDb.coerceIn(-18f, 12f)
        fun DeckEqState.withBand() = when (band) {
            0 -> copy(lowDb = clamped)
            1 -> copy(midDb = clamped)
            else -> copy(highDb = clamped)
        }
        val targetEq = if (deckIndex == 0) mixerState.deckAEq.withBand() else mixerState.deckBEq.withBand()
        mixerState = if (deckIndex == 0) {
            mixerState.copy(deckAEq = targetEq)
        } else {
            mixerState.copy(deckBEq = targetEq)
        }
        if (engineReady && targetEq.enabled) AudioBridge.nativeSetDeckEq(deckIndex, band, clamped)
        val bandName = when (band) {
            0 -> "LOW"
            1 -> "MID"
            else -> "HIGH"
        }
        logEqParamIfNeeded(deckIndex, band + 1, bandName, clamped, targetEq)
    }

    fun handleToggleDeckEqEnabled(deckIndex: Int) {
        val current = if (deckIndex == 0) mixerState.deckAEq else mixerState.deckBEq
        val next = current.copy(enabled = !current.enabled)
        mixerState = if (deckIndex == 0) mixerState.copy(deckAEq = next) else mixerState.copy(deckBEq = next)
        if (engineReady) {
            AudioBridge.nativeSetDeckEq(deckIndex, 0, if (next.enabled) next.lowDb else 0f)
            AudioBridge.nativeSetDeckEq(deckIndex, 1, if (next.enabled) next.midDb else 0f)
            AudioBridge.nativeSetDeckEq(deckIndex, 2, if (next.enabled) next.highDb else 0f)
        }
        val label = if (deckIndex == 0) "A" else "B"
        DiagnosticJournal.write("INFO", "EQ Player $label : ${if (next.enabled) "ON" else "BYPASS"} (L=${next.lowDb.roundToInt()} M=${next.midDb.roundToInt()} H=${next.highDb.roundToInt()} dB)")
        status = "Égaliseur Player $label : ${if (next.enabled) "ON" else "BYPASS"}."
    }

    fun handleResetDeckEq(deckIndex: Int) {
        mixerState = if (deckIndex == 0) {
            mixerState.copy(deckAEq = DeckEqState())
        } else {
            mixerState.copy(deckBEq = DeckEqState())
        }
        if (engineReady) {
            AudioBridge.nativeSetDeckGainDb(deckIndex, 0f)
            for (band in 0..2) AudioBridge.nativeSetDeckEq(deckIndex, band, 0f)
        }
        val label = if (deckIndex == 0) "A" else "B"
        DiagnosticJournal.write("INFO", "EQ Player $label RESET -> 0 dB (GAIN/LOW/MID/HIGH).")
        status = "EQ Player $label réinitialisé à 0 dB."
    }

    fun handleResetEq() {
        mixerState = mixerState.copy(deckAEq = DeckEqState(), deckBEq = DeckEqState())
        if (engineReady) {
            for (deck in 0..1) {
                AudioBridge.nativeSetDeckGainDb(deck, 0f)
                for (band in 0..2) AudioBridge.nativeSetDeckEq(deck, band, 0f)
            }
        }
        DiagnosticJournal.write("INFO", "EQ & GAIN A+B RESET -> 0 dB.")
        status = "EQ & Gain réinitialisés à 0 dB."
    }

    fun handleToggleDeckMute(deckIndex: Int) {
        if (deckIndex == 0) {
            val nextMuted = !mixerState.deckAMuted
            mixerState = mixerState.copy(deckAMuted = nextMuted)
            if (engineReady) AudioBridge.nativeSetDeckVolume(0, if (nextMuted) 0f else mixerState.deckAVolume)
            DiagnosticJournal.write("INFO", "Mixer Player A : ${if (nextMuted) "MUTE" else "ACTIF (${(mixerState.deckAVolume * 100).roundToInt()}%)"}")
            status = "Player A : ${if (nextMuted) "MUTE" else "ACTIF"}."
        } else {
            val nextMuted = !mixerState.deckBMuted
            mixerState = mixerState.copy(deckBMuted = nextMuted)
            if (engineReady) AudioBridge.nativeSetDeckVolume(1, if (nextMuted) 0f else mixerState.deckBVolume)
            DiagnosticJournal.write("INFO", "Mixer Player B : ${if (nextMuted) "MUTE" else "ACTIF (${(mixerState.deckBVolume * 100).roundToInt()}%)"}")
            status = "Player B : ${if (nextMuted) "MUTE" else "ACTIF"}."
        }
    }

    fun handleToggleMasterMute() {
        val nextMuted = !mixerState.masterMuted
        mixerState = mixerState.copy(masterMuted = nextMuted)
        if (engineReady) AudioBridge.nativeSetMasterVolume(if (nextMuted) 0f else mixerState.masterVolume)
        DiagnosticJournal.write("INFO", "Mixer Master : ${if (nextMuted) "MUTE" else "ACTIF (${(mixerState.masterVolume * 100).roundToInt()}%)"}")
        status = "Master : ${if (nextMuted) "MUTE" else "ACTIF"}."
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(BpmHardwareColors.ChassisBg)
            .safeDrawingPadding()
    ) {
        val metrics = remember(maxWidth, maxHeight) {
            ConsoleResponsiveCalculator.calculate(maxWidth.value, maxHeight.value)
        }
        val compact = metrics.isCompact
        val workspaceOpen = leftModule != null || rightModule != null
        val topBtnHeight = if (compact) 22.dp else 26.dp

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
            // Top Console Header (Authentic BPM Studio Pro Brushed Titanium Bar)
            val isMixerRackOpen = leftModule == WorkspaceModule.MIXER && rightModule == WorkspaceModule.EQ_FX
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(metrics.topBarHeightDp.dp)
                    .bpmBrushedFaceplate(cornerRadius = 5.dp)
                    .padding(horizontal = TempoDecksSpacing.Md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Sm)
            ) {
                Text(
                    text = if (compact) "BPM-DSK PRO" else "BPM-DSK STUDIO PRO",
                    color = BpmHardwareColors.LcdAmber,
                    fontSize = if (compact) 11.sp else metrics.titleFontSp.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.7.sp,
                    maxLines = 1
                )
                Box(Modifier.width(1.dp).height(16.dp).background(BpmHardwareColors.RimSilver.copy(alpha = 0.55f)))
                Text(
                    text = status,
                    color = BpmHardwareColors.SilkscreenText,
                    fontSize = metrics.microFontSp.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (metrics.showEngineVersionInTopBar) {
                    Text(
                        text = engineVersion,
                        color = BpmHardwareColors.SilkscreenSubtle,
                        fontSize = metrics.microFontSp.sp,
                        maxLines = 1
                    )
                }
                // Authentic BPM Studio Pro 1-tap MIXER / LISTS hardware switcher
                TempoActionButton(
                    label = if (isMixerRackOpen) "LISTS" else "MIXER",
                    accent = if (isMixerRackOpen) BpmHardwareColors.LcdAmber else BpmHardwareColors.LedGreen,
                    style = TempoButtonStyle.PILL,
                    icon = if (isMixerRackOpen) TempoDecksIcons.Playlist else TempoDecksIcons.Equalizer,
                    active = isMixerRackOpen,
                    height = topBtnHeight,
                    horizontalPadding = if (compact) 5.dp else 7.dp,
                    onClick = {
                        if (isMixerRackOpen) {
                            leftModule = WorkspaceModule.PLAYLIST
                            rightModule = WorkspaceModule.LIBRARY
                        } else {
                            leftModule = WorkspaceModule.MIXER
                            rightModule = WorkspaceModule.EQ_FX
                        }
                    }
                )
                Box {
                    TempoActionButton(
                        label = "MÉDIA",
                        accent = BpmHardwareColors.LcdAmber,
                        style = TempoButtonStyle.PILL,
                        icon = TempoDecksIcons.Playlist,
                        active = leftModule != null || rightModule != null,
                        height = topBtnHeight,
                        horizontalPadding = if (compact) 5.dp else 7.dp,
                        onClick = { mediaMenuOpen = true }
                    )
                    DropdownMenu(
                        expanded = mediaMenuOpen,
                        onDismissRequest = { mediaMenuOpen = false },
                        modifier = Modifier.background(TempoDecksColors.PanelElevated)
                    ) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(TempoDecksIcons.Playlist, contentDescription = null, tint = BpmHardwareColors.LcdAmber, modifier = Modifier.size(16.dp)) },
                            text = { Text("Playlist (Multi-Playlists)", color = BpmHardwareColors.LcdAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                            onClick = {
                                openModuleInWorkspace(WorkspaceModule.PLAYLIST)
                                mediaMenuOpen = false
                            }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(TempoDecksIcons.Library, contentDescription = null, tint = BpmHardwareColors.LcdCurveCyan, modifier = Modifier.size(16.dp)) },
                            text = { Text("Bibliothèque musicale", color = BpmHardwareColors.LcdCurveCyan, fontSize = 12.sp) },
                            onClick = {
                                openModuleInWorkspace(WorkspaceModule.LIBRARY)
                                mediaMenuOpen = false
                            }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(TempoDecksIcons.Equalizer, contentDescription = null, tint = BpmHardwareColors.LedGreen, modifier = Modifier.size(16.dp)) },
                            text = { Text("Mixer (Canaux A/B, Sampler, Master)", color = BpmHardwareColors.LedGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                            onClick = {
                                openModuleInWorkspace(WorkspaceModule.MIXER)
                                mediaMenuOpen = false
                            }
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(TempoDecksIcons.Equalizer, contentDescription = null, tint = BpmHardwareColors.LcdDigits, modifier = Modifier.size(16.dp)) },
                            text = { Text("Égaliseur graphique (EQ)", color = BpmHardwareColors.LcdDigits, fontSize = 12.sp) },
                            onClick = {
                                openModuleInWorkspace(WorkspaceModule.EQ_FX)
                                mediaMenuOpen = false
                            }
                        )
                    }
                }
                Box {
                    TempoActionButton(
                        label = if (compact) "VUE" else "FENÊTRES",
                        accent = BpmHardwareColors.SilkscreenText,
                        style = TempoButtonStyle.PILL,
                        icon = TempoDecksIcons.LayoutSplit,
                        active = !workspaceOpen,
                        height = topBtnHeight,
                        horizontalPadding = if (compact) 5.dp else 7.dp,
                        onClick = { windowMenuOpen = true }
                    )
                    DropdownMenu(
                        expanded = windowMenuOpen,
                        onDismissRequest = { windowMenuOpen = false },
                        modifier = Modifier.background(TempoDecksColors.PanelElevated)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Vue LISTS (Playlist + Bibliothèque)", color = BpmHardwareColors.LcdAmber, fontSize = 12.sp) },
                            onClick = {
                                leftModule = WorkspaceModule.PLAYLIST
                                rightModule = WorkspaceModule.LIBRARY
                                windowMenuOpen = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Vue MIXER (Mixer + Égaliseur)", color = BpmHardwareColors.LedGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                            onClick = {
                                leftModule = WorkspaceModule.MIXER
                                rightModule = WorkspaceModule.EQ_FX
                                windowMenuOpen = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Playlist + Égaliseur", color = BpmHardwareColors.LcdCurveCyan, fontSize = 12.sp) },
                            onClick = {
                                leftModule = WorkspaceModule.PLAYLIST
                                rightModule = WorkspaceModule.EQ_FX
                                windowMenuOpen = false
                            }
                        )
                        if (leftModule != null && rightModule != null) {
                            DropdownMenuItem(
                                text = { Text("Agrandir volet gauche", color = TempoDecksColors.TextSecondary, fontSize = 12.sp) },
                                onClick = {
                                    rightModule = null
                                    windowMenuOpen = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Agrandir volet droit", color = TempoDecksColors.TextSecondary, fontSize = 12.sp) },
                                onClick = {
                                    leftModule = null
                                    windowMenuOpen = false
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Console pleine hauteur (replier le bas)", color = TempoDecksColors.SuccessAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                            onClick = {
                                leftModule = null
                                rightModule = null
                                windowMenuOpen = false
                            }
                        )
                    }
                }
                TempoStatusBadge(
                    label = if (engineReady) "AUDIO OK" else "INIT AUDIO",
                    accent = if (engineReady) TempoDecksColors.SuccessAccent else TempoDecksColors.DeckAAccent,
                    active = engineReady,
                    showLed = true,
                    onClick = { scope.launch { ensureEngineReady() } }
                )
                TempoActionButton(
                    label = if (isRecording) "● ${DjConsoleMath.formatDeckTime(telemetry.recordingDurationSeconds)}" else "REC",
                    accent = BpmHardwareColors.LedRed,
                    style = TempoButtonStyle.PILL,
                    active = isRecording,
                    height = topBtnHeight,
                    horizontalPadding = if (compact) 5.dp else 7.dp,
                    onClick = { handleToggleRecording() }
                )
                TempoActionButton(
                    label = "LOGS",
                    accent = TempoDecksColors.DeckBAccent,
                    style = TempoButtonStyle.PILL,
                    icon = TempoDecksIcons.Terminal,
                    height = topBtnHeight,
                    horizontalPadding = if (compact) 6.dp else 8.dp,
                    onClick = {
                        journalContent = readJournal()
                        showJournal = true
                    }
                )
            }

            // Upper BPM Studio Pro Console: PLAYER A | SAMPLE PLAYER + CROSSFADE | PLAYER B
            // Expands cleanly when the lower workspace is collapsed to its dock bar.
            val hasAvailablePlaylistTracks = remember(librarySnapshot) {
                librarySnapshot.tracksForPlaylist(librarySnapshot.activePlaylistId).any { it.available }
            }
            Row(
                modifier = Modifier
                    .weight(if (workspaceOpen) metrics.upperConsoleWeightOpen else 1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(metrics.sectionGapDp.dp)
            ) {
                DeckPanel(
                    deckIndex = 0,
                    title = "PLAYER A",
                    state = deckA,
                    positionProvider = { telemetry.deckAPositionSeconds },
                    levelProvider = { if (mixerState.deckAMuted) 0f else telemetry.deckALevel },
                    accent = BpmHardwareColors.LcdAmber,
                    hasPlaylistTracks = hasAvailablePlaylistTracks,
                    workspaceOpen = workspaceOpen,
                    onSeek = { value -> handleDeckSeek(0, value) },
                    onLoad = {
                        selectingDeck = 0
                        deckFilePicker.launch(arrayOf("audio/*"))
                    },
                    onPlay = { handleDeckPlay(0) },
                    onPause = { handleDeckPause(0) },
                    onStop = { handleDeckStop(0) },
                    onCue = { handleDeckCue(0) },
                    onCup = { handleDeckCup(0) },
                    onTrackPrev = { handleDeckTrackStep(0, -1) },
                    onTrackNext = { handleDeckTrackStep(0, +1) },
                    onSearchBack = { handleDeckSearch(0, -DeckAutoAdvancePolicy.DEFAULT_SEARCH_STEP_SECONDS) },
                    onSearchForward = { handleDeckSearch(0, +DeckAutoAdvancePolicy.DEFAULT_SEARCH_STEP_SECONDS) },
                    onToggleAutoNext = {
                        deckA = deckA.copy(modes = deckA.modes.copy(autoNext = !deckA.modes.autoNext))
                        status = "Player A · Auto-Next ${if (deckA.modes.autoNext) "activé" else "désactivé"}."
                    },
                    onToggleRepeat = {
                        deckA = deckA.copy(modes = deckA.modes.copy(repeat = !deckA.modes.repeat))
                        status = "Player A · Repeat ${if (deckA.modes.repeat) "activé" else "désactivé"}."
                    },
                    onToggleShuffle = {
                        deckA = deckA.copy(modes = deckA.modes.copy(shuffle = !deckA.modes.shuffle))
                        status = "Player A · Shuffle ${if (deckA.modes.shuffle) "activé" else "désactivé"}."
                    },
                    onTogglePitch = { handleToggleDeckPitch(0) },
                    onPitchPercentChange = { pct -> handleDeckPitchPercentChange(0, pct) },
                    onPitchBendChange = { dir -> handleDeckPitchBendChange(0, dir) },
                    onToggleMasterTempo = { handleToggleDeckMasterTempo(0) },
                    onSyncBpm = { handleSyncDeckBpm(0) },
                    onSetMasterDeck = { handleSetMasterDeck(0) },
                    onCycleSyncSafetyLimit = { handleCycleSyncSafetyLimit() },
                    syncSafetyLimit = syncSafetyLimit,
                    referenceBpm = if (masterDeckIndex == 1) deckB.effectiveBpm() else null,
                    phaseErrorBeatsProvider = { telemetry.deckAPhaseErrorBeats },
                    phaseErrorMsProvider = { telemetry.deckAPhaseErrorMs },
                    onTriggerHotCue = { slot -> handleTriggerHotCue(0, slot) },
                    onClearHotCue = { slot -> handleClearHotCue(0, slot) },
                    onToggleLoop = { handleToggleDeckLoop(0) },
                    onClearLoop = { handleClearDeckLoop(0) },
                    modifier = Modifier.weight(1f)
                )

                MixerPanel(
                    state = mixerState,
                    telemetry = telemetry,
                    samplePads = samplePads,
                    compact = compact,
                    workspaceOpen = workspaceOpen,
                    onDeckAVolumeChange = { v ->
                        mixerState = mixerState.copy(deckAVolume = v, deckAMuted = false)
                        if (engineReady) AudioBridge.nativeSetDeckVolume(0, v)
                    },
                    onDeckBVolumeChange = { v ->
                        mixerState = mixerState.copy(deckBVolume = v, deckBMuted = false)
                        if (engineReady) AudioBridge.nativeSetDeckVolume(1, v)
                    },
                    onMasterVolumeChange = { v ->
                        mixerState = mixerState.copy(masterVolume = v, masterMuted = false)
                        if (engineReady) AudioBridge.nativeSetMasterVolume(v)
                    },
                    onToggleDeckAMute = { handleToggleDeckMute(0) },
                    onToggleDeckBMute = { handleToggleDeckMute(1) },
                    onToggleMasterMute = { handleToggleMasterMute() },
                    onToggleDeckAPfl = { handleToggleDeckPfl(0) },
                    onToggleDeckBPfl = { handleToggleDeckPfl(1) },
                    onToggleSamplePfl = { handleToggleSamplePfl() },
                    onToggleMasterAgc = { handleToggleMasterAgc() },
                    onToggleAutoFadeWait = { handleToggleAutoFadeWait() },
                    onToggleDeckEqEnabled = { deck -> handleToggleDeckEqEnabled(deck) },
                    onResetDeckEq = { deck -> handleResetDeckEq(deck) },
                    onCrossfaderChange = { x ->
                        val (gA, gB) = DjConsoleMath.evaluateFadeCurve(mixerState.fadeCurve, x)
                        if (mixerState.autoFadeActive || autoFadeTracker.isTrackingActive()) {
                            autoFadeTracker.onCancel(
                                reason = AutoFadeCancelReason.MANUAL_CROSSFADER_OVERRIDE,
                                currentCrossfader = x,
                                gainA = gA,
                                gainB = gB
                            )?.let { DiagnosticJournal.write("INFO", it) }
                        }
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
                        DiagnosticJournal.write(
                            "INFO",
                            "Crossfade curve=${curve.shortLabel} x=${String.format(java.util.Locale.US, "%.2f", activeX)} gA=${(gA * 100).roundToInt()}% gB=${(gB * 100).roundToInt()}%"
                        )
                        status = "Courbe de fondu : ${curve.label}."
                    },
                    onFadeDurationChange = { sec ->
                        val clamped = DjConsoleMath.clampAutoFadeDuration(sec)
                        mixerState = mixerState.copy(fadeDurationSeconds = clamped)
                    },
                    onStartAutoFadeDirection = { dir -> handleStartAutoFadeDirection(dir) },
                    onCancelAutoFade = {
                        if (engineReady) AudioBridge.nativeCancelAutoFade()
                        val stopX = telemetry.crossfaderLive
                        val (gA, gB) = DjConsoleMath.evaluateFadeCurve(mixerState.fadeCurve, stopX)
                        autoFadeTracker.onCancel(
                            reason = AutoFadeCancelReason.USER_STOP,
                            currentCrossfader = stopX,
                            gainA = gA,
                            gainB = gB
                        )?.let { DiagnosticJournal.write("INFO", it) }
                        telemetry.autoFadeProgress = 0f
                        mixerState = mixerState.copy(
                            crossfader = stopX,
                            autoFadeActive = false
                        )
                        status = "Auto Fade annulé · contrôle manuel actif."
                    },
                    onDeckGainChange = { deck, db -> handleDeckGainChange(deck, db) },
                    onDeckEqChange = { deck, band, db -> handleDeckEqChange(deck, band, db) },
                    onResetEq = { handleResetEq() },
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
                    modifier = Modifier.width(metrics.mixerWidthDp.dp)
                )

                DeckPanel(
                    deckIndex = 1,
                    title = "PLAYER B",
                    state = deckB,
                    positionProvider = { telemetry.deckBPositionSeconds },
                    levelProvider = { if (mixerState.deckBMuted) 0f else telemetry.deckBLevel },
                    accent = BpmHardwareColors.LcdCurveCyan,
                    hasPlaylistTracks = hasAvailablePlaylistTracks,
                    workspaceOpen = workspaceOpen,
                    onSeek = { value -> handleDeckSeek(1, value) },
                    onLoad = {
                        selectingDeck = 1
                        deckFilePicker.launch(arrayOf("audio/*"))
                    },
                    onPlay = { handleDeckPlay(1) },
                    onPause = { handleDeckPause(1) },
                    onStop = { handleDeckStop(1) },
                    onCue = { handleDeckCue(1) },
                    onCup = { handleDeckCup(1) },
                    onTrackPrev = { handleDeckTrackStep(1, -1) },
                    onTrackNext = { handleDeckTrackStep(1, +1) },
                    onSearchBack = { handleDeckSearch(1, -DeckAutoAdvancePolicy.DEFAULT_SEARCH_STEP_SECONDS) },
                    onSearchForward = { handleDeckSearch(1, +DeckAutoAdvancePolicy.DEFAULT_SEARCH_STEP_SECONDS) },
                    onToggleAutoNext = {
                        deckB = deckB.copy(modes = deckB.modes.copy(autoNext = !deckB.modes.autoNext))
                        status = "Player B · Auto-Next ${if (deckB.modes.autoNext) "activé" else "désactivé"}."
                    },
                    onToggleRepeat = {
                        deckB = deckB.copy(modes = deckB.modes.copy(repeat = !deckB.modes.repeat))
                        status = "Player B · Repeat ${if (deckB.modes.repeat) "activé" else "désactivé"}."
                    },
                    onToggleShuffle = {
                        deckB = deckB.copy(modes = deckB.modes.copy(shuffle = !deckB.modes.shuffle))
                        status = "Player B · Shuffle ${if (deckB.modes.shuffle) "activé" else "désactivé"}."
                    },
                    onTogglePitch = { handleToggleDeckPitch(1) },
                    onPitchPercentChange = { pct -> handleDeckPitchPercentChange(1, pct) },
                    onPitchBendChange = { dir -> handleDeckPitchBendChange(1, dir) },
                    onToggleMasterTempo = { handleToggleDeckMasterTempo(1) },
                    onSyncBpm = { handleSyncDeckBpm(1) },
                    onSetMasterDeck = { handleSetMasterDeck(1) },
                    onCycleSyncSafetyLimit = { handleCycleSyncSafetyLimit() },
                    syncSafetyLimit = syncSafetyLimit,
                    referenceBpm = if (masterDeckIndex == 0) deckA.effectiveBpm() else null,
                    phaseErrorBeatsProvider = { telemetry.deckBPhaseErrorBeats },
                    phaseErrorMsProvider = { telemetry.deckBPhaseErrorMs },
                    onTriggerHotCue = { slot -> handleTriggerHotCue(1, slot) },
                    onClearHotCue = { slot -> handleClearHotCue(1, slot) },
                    onToggleLoop = { handleToggleDeckLoop(1) },
                    onClearLoop = { handleClearDeckLoop(1) },
                    modifier = Modifier.weight(1f)
                )
            }

            // Lower Independent Dual-Pane Modular Workspace (collapses cleanly to dock height when closed)
            WorkspaceArea(
                leftModule = leftModule,
                rightModule = rightModule,
                onLeftModuleChange = { leftModule = it },
                onRightModuleChange = { rightModule = it },
                snapshot = librarySnapshot,
                libraryBusy = libraryBusy,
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
                onDeckGainChange = { deck, db -> handleDeckGainChange(deck, db) },
                onDeckEqChange = { deck, band, db -> handleDeckEqChange(deck, band, db) },
                onResetEq = { handleResetEq() },
                mixerState = mixerState,
                telemetry = telemetry,
                samplePads = samplePads,
                onDeckAVolumeChange = { v ->
                    mixerState = mixerState.copy(deckAVolume = v, deckAMuted = false)
                    if (engineReady) AudioBridge.nativeSetDeckVolume(0, v)
                },
                onDeckBVolumeChange = { v ->
                    mixerState = mixerState.copy(deckBVolume = v, deckBMuted = false)
                    if (engineReady) AudioBridge.nativeSetDeckVolume(1, v)
                },
                onMasterVolumeChange = { v ->
                    mixerState = mixerState.copy(masterVolume = v, masterMuted = false)
                    if (engineReady) AudioBridge.nativeSetMasterVolume(v)
                },
                onToggleDeckAMute = { handleToggleDeckMute(0) },
                onToggleDeckBMute = { handleToggleDeckMute(1) },
                onToggleMasterMute = { handleToggleMasterMute() },
                onSamplePadVolumeChange = { padIdx, vol -> setSamplePadVolume(padIdx, vol) },
                onStopAllSamplePads = { stopAllSamplePads() },
                onToggleDeckEqEnabled = { deck -> handleToggleDeckEqEnabled(deck) },
                onResetDeckEq = { deck -> handleResetDeckEq(deck) },
                onToggleDeckAPfl = { handleToggleDeckPfl(0) },
                onToggleDeckBPfl = { handleToggleDeckPfl(1) },
                onToggleSamplePfl = { handleToggleSamplePfl() },
                onToggleMasterAgc = { handleToggleMasterAgc() },
                modifier = if (workspaceOpen) {
                    Modifier.weight(metrics.lowerWorkspaceWeightOpen)
                } else {
                    Modifier.height(metrics.collapsedDockHeightDp.dp)
                }
            )
            }
        }
    }

    if (showJournal) {
        AlertDialog(
            onDismissRequest = { showJournal = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Sm)
                ) {
                    Icon(
                        imageVector = TempoDecksIcons.Terminal,
                        contentDescription = null,
                        tint = TempoDecksColors.DeckAAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "JOURNAL DE DIAGNOSTIC",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.5.sp
                    )
                }
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 320.dp)
                        .clip(RoundedCornerShape(TempoDecksRadii.Sm))
                        .background(TempoDecksColors.LcdBg)
                        .border(1.dp, TempoDecksColors.LcdBorder, RoundedCornerShape(TempoDecksRadii.Sm))
                        .padding(TempoDecksSpacing.Md)
                ) {
                    Text(
                        text = journalContent.ifBlank { "Aucun événement enregistré." },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = TempoDecksColors.TextSecondary,
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    )
                }
            },
            confirmButton = {
                TempoActionButton(
                    label = "FERMER",
                    accent = TempoDecksColors.DeckAAccent,
                    style = TempoButtonStyle.PRIMARY,
                    height = 32.dp,
                    onClick = { showJournal = false }
                )
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(TempoDecksSpacing.Sm)) {
                    TempoActionButton(
                        label = "COPIER",
                        accent = TempoDecksColors.DeckBAccent,
                        style = TempoButtonStyle.SECONDARY,
                        height = 32.dp,
                        onClick = copyJournal
                    )
                    TempoActionButton(
                        label = "EFFACER",
                        accent = TempoDecksColors.DangerAccent,
                        style = TempoButtonStyle.SECONDARY,
                        icon = TempoDecksIcons.Trash,
                        height = 32.dp,
                        onClick = {
                            clearJournal()
                            journalContent = readJournal()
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

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

