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

        val initializationMessage = runCatching {
            AudioBridge.nativeInitialize(this)
        }.getOrElse {
            "Initialisation JUCE impossible : ${it.javaClass.simpleName}: ${it.message.orEmpty()}"
        }

        val engineVersion = runCatching {
            AudioBridge.nativeGetEngineVersion()
        }.getOrElse {
            "Moteur natif indisponible : ${it.javaClass.simpleName}"
        }

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFFFC247),
                    secondary = Color(0xFF42D6C5),
                    background = Color(0xFF101319),
                    surface = Color(0xFF1A2029)
                )
            ) {
                Surface(
                    Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    FoundationScreen(
                        engineVersion = engineVersion,
                        initializationMessage = initializationMessage
                    )
                }
            }
        }
    }

    override fun onStop() {
        runCatching { AudioBridge.nativeStopTestTone() }
        super.onStop()
    }
}

@Composable
private fun FoundationScreen(
    engineVersion: String,
    initializationMessage: String
) {
    var audioRunning by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf(initializationMessage) }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "BPM-DSK STUDIO PRO",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFFFFC247)
                )
                Text(
                    "Moteur audio JUCE · Android",
                    color = Color.LightGray,
                    fontSize = 13.sp
                )
            }
            Text(
                "AUDIO TEST 0.3",
                color = Color(0xFF42D6C5),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "MOTEUR NATIF",
                    color = Color(0xFF42D6C5),
                    fontWeight = FontWeight.Bold
                )
                Text(engineVersion, fontSize = 16.sp)
                Text(
                    statusMessage,
                    color = if (statusMessage.startsWith("Erreur") ||
                        statusMessage.contains("impossible", ignoreCase = true)
                    ) Color(0xFFFF8A80) else Color.LightGray,
                    fontSize = 13.sp
                )
            }
        }

        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "SORTIE AUDIO ANDROID",
                    color = Color(0xFFFFC247),
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Signal sinusoïdal de test · 440 Hz",
                    color = Color.White,
                    fontSize = 16.sp
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = {
                            val error = runCatching {
                                AudioBridge.nativeStartTestTone()
                            }.getOrElse {
                                "Erreur JNI : ${it.javaClass.simpleName}: ${it.message.orEmpty()}"
                            }
                            if (error.isBlank()) {
                                audioRunning = true
                                statusMessage = "Signal de test actif · sortie JUCE ouverte."
                            } else {
                                audioRunning = false
                                statusMessage = "Erreur audio : $error"
                            }
                        },
                        enabled = !audioRunning,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("DÉMARRER")
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching { AudioBridge.nativeStopTestTone() }
                            audioRunning = false
                            statusMessage = "Sortie audio arrêtée proprement."
                        },
                        enabled = audioRunning,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("ARRÊTER")
                    }
                }
                Text(
                    if (audioRunning) "État : lecture active" else "État : arrêt",
                    color = if (audioRunning) Color(0xFF42D6C5) else Color.LightGray
                )
            }
        }

        Text(
            "Cette étape valide uniquement l'initialisation JUCE et la sortie audio. " +
                "Les lecteurs Deck A/B et le mixeur seront ajoutés après ce test.",
            color = Color.LightGray,
            fontSize = 13.sp
        )
    }
}
