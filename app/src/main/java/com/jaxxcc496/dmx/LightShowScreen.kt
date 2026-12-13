package com.jaxxcc496.dmx

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val ShowAccent = Color(0xFF65D6C5)
private val ShowSubtle = Color(0xFF9AA8B8)
private val ShowPanel = Color(0xFF202A38)

private data class LightShowPreset(
    val id: String,
    val name: String,
    val description: String,
    val colors: List<Color>,
    val intervalMs: Long
)

private val lightShowPresets = listOf(
    LightShowPreset("party", "Party", "Snelle, energieke kleurwissels", listOf(Color.Red, Color(0xFFFFD600), Color.Green, Color.Cyan, Color.Magenta, Color.Blue), 450),
    LightShowPreset("rainbow", "Regenboog", "Vloeiende regenboogkleuren", listOf(Color.Red, Color(0xFFFF8A00), Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta), 850),
    LightShowPreset("chill", "Chill", "Rustige tinten voor een ontspannen sfeer", listOf(Color(0xFF173B9A), Color(0xFF287FC2), Color(0xFF45B6A6), Color(0xFF8B75C8)), 1800),
    LightShowPreset("warm", "Warm", "Warme amber-, oranje- en roodtinten", listOf(Color(0xFFFFB347), Color(0xFFFF7A30), Color(0xFFE94B3C), Color(0xFFFFD08A)), 1300),
    LightShowPreset("pulse", "Pulse", "Langzame lichtpulsen in blauw en paars", listOf(Color(0xFF2637B8), Color(0xFF8A42C8), Color(0xFF2637B8), Color(0xFF161B45)), 1000)
)

@Composable
fun LightShowScreen(state: DmxUiState, vm: DmxViewModel) {
    var selectedId by remember { mutableStateOf("party") }
    var running by remember { mutableStateOf(false) }
    var step by remember { mutableIntStateOf(0) }
    var speed by remember { mutableFloatStateOf(1f) }
    val selected = lightShowPresets.first { it.id == selectedId }
    val preview = selected.colors[step % selected.colors.size]

    LaunchedEffect(running, selectedId, speed) {
        if (!running) return@LaunchedEffect
        while (true) {
            val color = selected.colors[step % selected.colors.size]
            val look = SavedLook("lightshow", selected.name, (color.red * 255).toInt(),
                (color.green * 255).toInt(), (color.blue * 255).toInt())
            state.fixtures.forEach { fixture -> vm.applyLook(look, fixture) }
            delay((selected.intervalMs / speed).toLong().coerceAtLeast(120L))
            step = (step + 1) % selected.colors.size
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("LICHTSHOW MODUS", color = ShowAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            Text("Laat je lampen automatisch bewegen", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
            Text("Kies een show en druk op Start. De app wisselt de kleuren automatisch via je ingestelde fixtures.", color = ShowSubtle, fontSize = 13.sp)
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = ShowPanel), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(54.dp).background(preview, RoundedCornerShape(16.dp)))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(selected.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text(if (running) "SHOW ACTIEF" else "KLAAR OM TE STARTEN", color = if (running) ShowAccent else ShowSubtle, fontSize = 11.sp)
                        }
                        Icon(Icons.Default.AutoAwesome, null, tint = preview, modifier = Modifier.size(28.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { running = true }, modifier = Modifier.weight(1f), enabled = !running) {
                            Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("START")
                        }
                        OutlinedButton(onClick = { running = false }, modifier = Modifier.weight(1f), enabled = running) {
                            Icon(Icons.Default.Stop, null); Spacer(Modifier.width(6.dp)); Text("STOP")
                        }
                    }
                    Text("Snelheid  •  ${String.format("%.1f", speed)}×", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.5f..2.5f)
                    Text(if (state.fixtures.isEmpty()) "Voeg eerst RGB-fixtures toe bij Lampen om deze show op je lampen te zien." else "${state.fixtures.size} fixture(s) worden aangestuurd.", color = ShowSubtle, fontSize = 12.sp)
                    if (!state.connected && !state.demo) Text("Je kunt de show kiezen; verbind USB-DMX om echte lampen aan te sturen.", color = Color(0xFFFFC078), fontSize = 12.sp)
                }
            }
        }
        item { Text("KIES EEN LICHTSHOW", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
        items(lightShowPresets) { preset ->
            val active = preset.id == selectedId
            Card(
                modifier = Modifier.fillMaxWidth().clickable { selectedId = preset.id; step = 0 },
                colors = CardDefaults.cardColors(containerColor = if (active) Color(0xFF263849) else ShowPanel),
                shape = RoundedCornerShape(18.dp)
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        preset.colors.take(5).forEach { c -> Box(Modifier.size(width = 10.dp, height = 38.dp).background(c, RoundedCornerShape(5.dp))) }
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(preset.name, color = Color.White, fontWeight = FontWeight.Bold)
                        Text(preset.description, color = ShowSubtle, fontSize = 11.sp)
                    }
                    RadioButton(selected = active, onClick = { selectedId = preset.id; step = 0 })
                }
            }
        }
    }
}
