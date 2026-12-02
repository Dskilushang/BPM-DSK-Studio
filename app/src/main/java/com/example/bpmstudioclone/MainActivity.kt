package com.dskilushang.bpmdskstudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFFFFC247),
                secondary = Color(0xFF42D6C5),
                background = Color(0xFF101319),
                surface = Color(0xFF1A2029)
            )) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    FoundationScreen()
                }
            }
        }
    }
}

@Composable
private fun FoundationScreen() {
    val engineVersion = remember {
        runCatching { AudioBridge.nativeGetEngineVersion() }
            .getOrElse { "Pont natif indisponible : ${it.javaClass.simpleName}" }
    }
    var masterGain by remember { mutableFloatStateOf(0.85f) }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("BPM-DSK STUDIO PRO", fontSize = 24.sp, fontWeight = FontWeight.Black,
                    color = Color(0xFFFFC247))
                Text("Fondation technique · Android", color = Color.LightGray, fontSize = 13.sp)
            }
            Text("FOUNDATION 0.1", color = Color(0xFF42D6C5), fontSize = 12.sp,
                fontWeight = FontWeight.Bold)
        }

        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ÉTAT DU MOTEUR", color = Color(0xFF42D6C5), fontWeight = FontWeight.Bold)
                Text(engineVersion, fontSize = 16.sp)
                Text(
                    "Cette étape valide le démarrage Android et la liaison Kotlin/JNI. " +
                        "La lecture audio et les Decks ne sont pas encore activés.",
                    color = Color.LightGray, fontSize = 13.sp
                )
            }
        }

        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("MASTER · CONTRAT DE COMMANDE", color = Color(0xFFFFC247),
                    fontWeight = FontWeight.Bold)
                Text("Gain : ${(masterGain * 100).toInt()} %", fontSize = 18.sp)
                Slider(value = masterGain, onValueChange = { value ->
                    masterGain = value
                    runCatching { AudioBridge.nativeSetMasterGain(value) }
                }, valueRange = 0f..1f)
            }
        }

        Spacer(Modifier.height(2.dp))
        Text("ÉTAPES SUIVANTES", color = Color(0xFF42D6C5), fontWeight = FontWeight.Bold)
        Text("1. Intégration du moteur JUCE et validation Android.", color = Color.White)
        Text("2. Pipeline de décodage PCM stéréo et préchargement.", color = Color.White)
        Text("3. Deck A/B, mixeur, Cue et Crossfader.", color = Color.White)
        Text("4. Tests audio réels et stabilité prolongée.", color = Color.White)
    }
}
