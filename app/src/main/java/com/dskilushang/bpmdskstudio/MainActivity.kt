package com.dskilushang.bpmdskstudio

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskilushang.bpmdskstudio.audio.AudioBridge
import java.io.File

class MainActivity : ComponentActivity() {
    private var engineInitialized = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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
                        onInitializeEngine = {
                            runCatching {
                                val message = AudioBridge.initializeEngine(this)
                                engineInitialized = true
                                AudioBridge.nativeGetEngineVersion() to message
                            }.getOrElse {
                                "Échec JUCE/JNI : ${it.javaClass.simpleName}: ${it.message.orEmpty()}" to ""
                            }
                        },
                        copySelectedAudio = { uri, deck ->
                            copyAudioToCache(uri, deck)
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
        return target.absolutePath to displayName
    }

    override fun onStop() {
        if (engineInitialized) {
            runCatching { AudioBridge.nativeShutdown() }
            engineInitialized = false
        }
        super.onStop()
    }
}

@Composable
private fun DeckStudioScreen(
    engineVersion: String,
    initializationMessage: String,
    onInitializeEngine: () -> Pair<String, String>,
    copySelectedAudio: (Uri, Int) -> Pair<String, String>
) {
    var status by remember { mutableStateOf(initializationMessage) }
    var deckAName by remember { mutableStateOf("Aucun fichier chargé") }
    var deckBName by remember { mutableStateOf("Aucun fichier chargé") }
    var deckALoaded by remember { mutableStateOf(false) }
    var deckBLoaded by remember { mutableStateOf(false) }
    var deckAPlaying by remember { mutableStateOf(false) }
    var deckBPlaying by remember { mutableStateOf(false) }
    var crossfader by remember { mutableFloatStateOf(0.5f) }
    var selectingDeck by remember { mutableIntStateOf(0) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val (path, name) = copySelectedAudio(uri, selectingDeck)
                val error = AudioBridge.nativeLoadDeck(selectingDeck, path)
                if (error.isNotBlank()) error("Deck ${if (selectingDeck == 0) "A" else "B"} : $error")
                if (selectingDeck == 0) {
                    deckAName = name
                    deckALoaded = true
                    deckAPlaying = false
                } else {
                    deckBName = name
                    deckBLoaded = true
                    deckBPlaying = false
                }
                status = "Fichier chargé dans le Deck ${if (selectingDeck == 0) "A" else "B"}."
            }.onFailure {
                status = "Erreur de chargement : ${it.message.orEmpty()}"
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("BPM-DSK STUDIO PRO", color = Color(0xFFFFC247), fontSize = 23.sp, fontWeight = FontWeight.Black)
                Text("JUCE 9 · Double Deck Android", color = Color.LightGray, fontSize = 12.sp)
            }
            Text("ENGINE 0.4", color = Color(0xFF42D6C5), fontWeight = FontWeight.Bold)
        }

        Text(engineVersion, color = Color.LightGray, fontSize = 11.sp)
        Button(
            onClick = {
                val (version, message) = onInitializeEngine()
                status = when {
                    version.startsWith("Échec") -> version
                    message.isNotBlank() -> message
                    else -> version
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("INITIALISER LE MOTEUR AUDIO")
        }

        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DeckPanel(
                modifier = Modifier.weight(1f),
                title = "DECK A",
                fileName = deckAName,
                loaded = deckALoaded,
                playing = deckAPlaying,
                accent = Color(0xFFFFC247),
                onLoad = {
                    selectingDeck = 0
                    filePicker.launch(arrayOf("audio/*"))
                },
                onPlay = {
                    val error = AudioBridge.nativePlayDeck(0)
                    if (error.isBlank()) {
                        deckAPlaying = true
                        status = "Deck A en lecture."
                    } else status = "Deck A : $error"
                },
                onPause = {
                    AudioBridge.nativePauseDeck(0)
                    deckAPlaying = false
                    status = "Deck A en pause."
                },
                onStop = {
                    AudioBridge.nativeStopDeck(0)
                    deckAPlaying = false
                    status = "Deck A arrêté."
                }
            )
            DeckPanel(
                modifier = Modifier.weight(1f),
                title = "DECK B",
                fileName = deckBName,
                loaded = deckBLoaded,
                playing = deckBPlaying,
                accent = Color(0xFF42D6C5),
                onLoad = {
                    selectingDeck = 1
                    filePicker.launch(arrayOf("audio/*"))
                },
                onPlay = {
                    val error = AudioBridge.nativePlayDeck(1)
                    if (error.isBlank()) {
                        deckBPlaying = true
                        status = "Deck B en lecture."
                    } else status = "Deck B : $error"
                },
                onPause = {
                    AudioBridge.nativePauseDeck(1)
                    deckBPlaying = false
                    status = "Deck B en pause."
                },
                onStop = {
                    AudioBridge.nativeStopDeck(1)
                    deckBPlaying = false
                    status = "Deck B arrêté."
                }
            )
        }

        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("CROSSFADER", color = Color(0xFFFFC247), fontWeight = FontWeight.Bold)
                    Text("A                         B", color = Color.LightGray, fontSize = 12.sp)
                }
                Slider(
                    value = crossfader,
                    onValueChange = {
                        crossfader = it
                        AudioBridge.nativeSetCrossfader(it)
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFFFC247),
                        activeTrackColor = Color(0xFFFFC247),
                        inactiveTrackColor = Color.DarkGray
                    )
                )
            }
        }
        Text(status, color = Color.LightGray, fontSize = 12.sp, maxLines = 2)
    }
}

@Composable
private fun DeckPanel(
    modifier: Modifier,
    title: String,
    fileName: String,
    loaded: Boolean,
    playing: Boolean,
    accent: Color,
    onLoad: () -> Unit,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit
) {
    Card(
        modifier = modifier.fillMaxHeight(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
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
            Spacer(Modifier.weight(1f))
            Button(onClick = onLoad, modifier = Modifier.fillMaxWidth()) {
                Text("CHARGER AUDIO")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = onPlay, enabled = loaded && !playing, modifier = Modifier.weight(1f)) {
                    Text("PLAY")
                }
                OutlinedButton(onClick = onPause, enabled = playing, modifier = Modifier.weight(1f)) {
                    Text("PAUSE")
                }
                OutlinedButton(onClick = onStop, enabled = loaded, modifier = Modifier.weight(1f)) {
                    Text("STOP")
                }
            }
        }
    }
}
