package com.jaxxcc496.dmx

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.hoho.android.usbserial.driver.UsbSerialPort

private val Bg = Color(0xFF0B1017)
private val Panel = Color(0xFF151E29)
private val Accent = Color(0xFF46D9C5)
private val Subtle = Color(0xFF9BAABD)

class MainActivity : ComponentActivity() {
    private lateinit var usb: UsbManager
    private var port: UsbSerialPort? = null
    private var vm: DmxViewModel? = null
    private var usbDevices by mutableStateOf<List<UsbDevice>>(emptyList())
    private var usbStatus by mutableStateOf("USB niet gescand")
    private val permissionAction = "com.jaxxcc496.dmx.USB_PERMISSION"

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != permissionAction) return
            @Suppress("DEPRECATION")
            val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
            if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) && device != null) openUsb(device)
            else usbStatus = "USB-toestemming geweigerd"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usb = getSystemService(Context.USB_SERVICE) as UsbManager
        registerReceiver(receiver, IntentFilter(permissionAction), RECEIVER_NOT_EXPORTED)
        val model = DmxViewModel(application)
        vm = model
        setContent { DmxStudioApp(model, usbDevices, usbStatus, ::scanUsb, ::requestUsb, ::disconnectUsb) }
    }

    private fun scanUsb() {
        usbDevices = UsbSerialProber.getDefaultProber().findAllDrivers(usb).map { it.device }
        usbStatus = if (usbDevices.isEmpty()) "Geen ondersteunde USB-serial adapter gevonden" else "${usbDevices.size} USB-adapter(s) gevonden"
    }

    private fun requestUsb(device: UsbDevice) {
        if (usb.hasPermission(device)) openUsb(device) else {
            val intent = PendingIntent.getBroadcast(this, 0, Intent(permissionAction).setPackage(packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            usb.requestPermission(device, intent)
        }
    }

    private fun openUsb(device: UsbDevice) {
        try {
            val driver = UsbSerialProber.getDefaultProber().findAllDrivers(usb).first { it.device.deviceId == device.deviceId }
            val connection = usb.openDevice(device) ?: error("USB-apparaat openen mislukt")
            val selected = driver.ports.first()
            selected.open(connection)
            selected.setParameters(250000, 8, UsbSerialPort.STOPBITS_2, UsbSerialPort.PARITY_NONE)
            port?.close()
            port = selected
            vm?.setOutput(UsbSerialDmxOutput(selected, "${device.manufacturerName ?: "USB"} • ${device.productName ?: "DMX-interface"}"))
            usbStatus = "USB verbonden"
        } catch (e: Exception) {
            usbStatus = "Verbindingsfout: ${e.message}"
        }
    }

    private fun disconnectUsb() {
        vm?.setOutput(null)
        runCatching { port?.close() }
        port = null
        usbStatus = "Losgekoppeld"
    }

    override fun onDestroy() {
        disconnectUsb()
        unregisterReceiver(receiver)
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DmxStudioApp(
    vm: DmxViewModel,
    devices: List<UsbDevice>,
    usbStatus: String,
    scanUsb: () -> Unit,
    requestUsb: (UsbDevice) -> Unit,
    disconnectUsb: () -> Unit
) {
    val state by vm.state.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var selectedFixture by remember { mutableStateOf("") }
    var searchChannel by remember { mutableStateOf("1") }
    var lookName by remember { mutableStateOf("") }
    var red by remember { mutableFloatStateOf(235f) }
    var green by remember { mutableFloatStateOf(245f) }
    var blue by remember { mutableFloatStateOf(255f) }
    var redChannel by remember { mutableStateOf("1") }
    var greenChannel by remember { mutableStateOf("2") }
    var blueChannel by remember { mutableStateOf("3") }
    var opalIntensity by remember { mutableFloatStateOf(.72f) }
    var opalSoftness by remember { mutableFloatStateOf(.68f) }
    var opalShimmer by remember { mutableFloatStateOf(.12f) }
    var fixtureName by remember { mutableStateOf("Mijn lamp") }
    var fixtureStart by remember { mutableStateOf("1") }
    var fixtureMode by remember { mutableStateOf(FixtureMode.RGB) }
    var sceneName by remember { mutableStateOf("") }

    val fixture = state.fixtures.firstOrNull { it.id == selectedFixture } ?: state.fixtures.firstOrNull()
    val preview = Color(red / 255f, green / 255f, blue / 255f)

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Accent, secondary = Color(0xFFFFB45C), background = Bg,
        surface = Panel, onBackground = Color.White, onSurface = Color.White
    )) {
        Scaffold(
            containerColor = Bg,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("DMX STUDIO", fontWeight = FontWeight.Black, letterSpacing = 1.4.sp)
                            Text(if (state.demo) "DEMO LOOPBACK" else state.outputName, fontSize = 11.sp, color = Subtle)
                        }
                    },
                    actions = {
                        Surface(color = if (state.connected) Color(0xFF123D37) else Color(0xFF392B20), shape = RoundedCornerShape(20.dp)) {
                            Text(if (state.connected) "● LIVE" else "● OFFLINE", Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                color = if (state.connected) Accent else Color(0xFFFFC078), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(12.dp))
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg)
                )
            },
            bottomBar = {
                NavigationBar(containerColor = Panel) {
                    listOf("Kanalen", "Kleuren", "Fixtures", "Scènes", "USB").forEachIndexed { index, label ->
                        val icon = when(index) { 0 -> Icons.Default.Tune; 1 -> Icons.Default.Palette; 2 -> Icons.Default.Lightbulb; 3 -> Icons.Default.AutoAwesome; else -> Icons.Default.Usb }
                        NavigationBarItem(selected = tab == index, onClick = { tab = index }, icon = { Icon(icon, null) }, label = { Text(label, fontSize = 10.sp) })
                    }
                }
            },
            floatingActionButton = {
                if (tab != 4) FloatingActionButton(onClick = { vm.blackout() }, containerColor = Color(0xFFB63D4A), contentColor = Color.White) {
                    Icon(Icons.Default.PowerSettingsNew, contentDescription = "Blackout")
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                when (tab) {
                    0 -> ChannelsScreen(state, vm, searchChannel, { searchChannel = it })
                    1 -> ColorsScreen(state, vm, fixture, selectedFixture, { selectedFixture = it },
                        red, { red = it }, green, { green = it }, blue, { blue = it }, redChannel, { redChannel = it }, greenChannel, { greenChannel = it }, blueChannel, { blueChannel = it },
                        lookName, { lookName = it }, opalIntensity, { opalIntensity = it },
                        opalSoftness, { opalSoftness = it }, opalShimmer, { opalShimmer = it })
                    2 -> FixturesScreen(state, vm, fixtureName, { fixtureName = it }, fixtureStart, { fixtureStart = it },
                        fixtureMode, { fixtureMode = it })
                    3 -> ScenesScreen(state, vm, sceneName, { sceneName = it })
                    else -> UsbScreen(state, vm, devices, usbStatus, scanUsb, requestUsb, disconnectUsb)
                }
            }
        }
    }
}

@Composable
private fun PanelCard(title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
            if (subtitle != null) Text(subtitle, color = Subtle, fontSize = 11.sp)
            content()
        }
    }
}

@Composable
private fun ChannelsScreen(state: DmxUiState, vm: DmxViewModel, search: String, setSearch: (String) -> Unit) {
    val first = state.selectedBank * 16 + 1
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            PanelCard("DMX-KANALEN", "Tik op een kanaalknop om het kanaal te selecteren. Geen faders meer.") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(search, setSearch, Modifier.weight(1f), label = { Text("Kanaal 1–512") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { search.toIntOrNull()?.let { vm.setBank((it.coerceIn(1,512)-1)/16) } }) { Text("ZOEK") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { vm.setBank((state.selectedBank - 1).coerceAtLeast(0)) }) { Text("←") }
                    Text("Bank ${state.selectedBank+1} • CH $first–${(first+15).coerceAtMost(512)}", Modifier.weight(1f).align(Alignment.CenterVertically), color = Subtle)
                    OutlinedButton(onClick = { vm.setBank((state.selectedBank + 1).coerceAtMost(31)) }) { Text("→") }
                }
            }
        }
        items((first..(first+15).coerceAtMost(512)).toList()) { channel ->
            val value = state.universe[channel]
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("KANAAL $channel", fontWeight = FontWeight.Bold)
                        Text("Waarde $value / 255  •  ${value*100/255}%", color = Subtle, fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { vm.setChannel(channel, 0) }) { Text("0") }
                    Spacer(Modifier.width(5.dp))
                    Button(onClick = { vm.setChannel(channel, 255) }) { Text("255") }
                }
            }
        }
    }
}

@Composable
private fun ColorsScreen(
    state: DmxUiState, vm: DmxViewModel, fixture: FixturePatch?, selectedFixture: String, setFixture: (String) -> Unit,
    red: Float, setRed: (Float) -> Unit, green: Float, setGreen: (Float) -> Unit, blue: Float, setBlue: (Float) -> Unit,\n    redChannel: String, setRedChannel: (String) -> Unit, greenChannel: String, setGreenChannel: (String) -> Unit, blueChannel: String, setBlueChannel: (String) -> Unit,
    name: String, setName: (String) -> Unit, intensity: Float, setIntensity: (Float) -> Unit,
    softness: Float, setSoftness: (Float) -> Unit, shimmer: Float, setShimmer: (Float) -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PanelCard("KLEURSTUDIO", "Kies een fixture. Je kleur wordt direct naar de gekoppelde DMX-kanalen geschreven.") {
                if (state.fixtures.isEmpty()) Text("Maak eerst een fixture aan op het tabblad Fixtures.", color = Subtle)
                else state.fixtures.forEach { f ->
                    FilterChip(selected = fixture?.id == f.id, onClick = { setFixture(f.id) }, label = { Text("${f.name} • CH ${f.startChannel} • ${f.mode}") })
                }
                Text("KANAALKEUZE • kies zelf waar elke kleur naartoe gaat", color = Subtle)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(redChannel, setRedChannel, Modifier.weight(1f), label = { Text("Rood CH") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(greenChannel, setGreenChannel, Modifier.weight(1f), label = { Text("Groen CH") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(blueChannel, setBlueChannel, Modifier.weight(1f), label = { Text("Blauw CH") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                Box(Modifier.fillMaxWidth().height(64.dp).background(Color(red/255f, green/255f, blue/255f), RoundedCornerShape(14.dp)))
                Text("ROOD  ${red.toInt()}", color = Color(0xFFFF7777))
                Slider(red, { v -> setRed(v); vm.setRgbChannels(redChannel.toIntOrNull() ?: 1, greenChannel.toIntOrNull() ?: 2, blueChannel.toIntOrNull() ?: 3, v.toInt(), green.toInt(), blue.toInt()) }, valueRange = 0f..255f)
                Text("GROEN  ${green.toInt()}", color = Color(0xFF70E49A))
                Slider(green, { v -> setGreen(v); vm.setRgbChannels(redChannel.toIntOrNull() ?: 1, greenChannel.toIntOrNull() ?: 2, blueChannel.toIntOrNull() ?: 3, red.toInt(), v.toInt(), blue.toInt()) }, valueRange = 0f..255f)
                Text("BLAUW  ${blue.toInt()}", color = Color(0xFF78AFFF))
                Slider(blue, { v -> setBlue(v); vm.setRgbChannels(redChannel.toIntOrNull() ?: 1, greenChannel.toIntOrNull() ?: 2, blueChannel.toIntOrNull() ?: 3, red.toInt(), green.toInt(), v.toInt()) }, valueRange = 0f..255f)
                Button(onClick = { fixture?.let { vm.applyLook(SavedLook("custom","Eigen kleur",red.toInt(),green.toInt(),blue.toInt()),it) } },
                    modifier = Modifier.fillMaxWidth(), enabled = fixture != null) { Text("KLEUR WORDT DIRECT TOEGEPAST") }
                OutlinedTextField(name, setName, Modifier.fillMaxWidth(), label = { Text("Naam van kleur") }, singleLine = true)
                OutlinedButton(onClick = { vm.makeLook(name.ifBlank { "Mijn kleur" }, red.toInt(), green.toInt(), blue.toInt()) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.BookmarkAdd, null); Spacer(Modifier.width(8.dp)); Text("Bewaar kleur")
                }
            }
        }
        item {
            PanelCard("OPALAAN • PARELMOER", "Zacht melkachtig wit met subtiele cyaan-, blauwe en roze nuances.") {
                Text("Intensiteit ${(intensity*100).toInt()}%", color = Subtle)
                Slider(intensity, setIntensity, valueRange = 0f..1f)
                Text("Zachtheid ${(softness*100).toInt()}%", color = Subtle)
                Slider(softness, setSoftness, valueRange = 0f..1f)
                Text("Langzame glans ${(shimmer*100).toInt()}%", color = Subtle)
                Slider(shimmer, setShimmer, valueRange = 0f..0.4f)
                Button(onClick = { vm.applyOpal(fixture, intensity, softness, shimmer) }, modifier = Modifier.fillMaxWidth(), enabled = fixture != null) {
                    Icon(Icons.Default.AutoAwesome, null); Spacer(Modifier.width(8.dp)); Text("PAS OPALAAN TOE")
                }
                OutlinedButton(onClick = { vm.saveLook(opalLook(intensity, softness, shimmer).copy(id = java.util.UUID.randomUUID().toString(), name = "Opalaan")) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Bewaar opalaan-instellingen")
                }
            }
        }
        item { Text("OPGESLAGEN KLEUREN", fontWeight = FontWeight.Bold, color = Color.White) }
        items(state.looks) { look ->
            PanelCard(look.name, if (look.opal) "Opalaan-preset" else "RGB-preset") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).background(Color(look.red/255f, look.green/255f, look.blue/255f), RoundedCornerShape(10.dp)))
                    Spacer(Modifier.width(10.dp))
                    Button(onClick = { vm.applyLook(look, fixture) }, enabled = fixture != null, modifier = Modifier.weight(1f)) { Text("TOEPASSEN") }
                    IconButton(onClick = { vm.deleteLook(look.id) }) { Icon(Icons.Default.Delete, "Verwijderen", tint = Color(0xFFFF8080)) }
                }
            }
        }
    }
}

@Composable
private fun FixturesScreen(
    state: DmxUiState, vm: DmxViewModel, name: String, setName: (String) -> Unit,
    start: String, setStart: (String) -> Unit, mode: FixtureMode, setMode: (FixtureMode) -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PanelCard("FIXTURE PATCH", "Koppel een lamp aan een startkanaal en een kanaalindeling.") {
                OutlinedTextField(name, setName, Modifier.fillMaxWidth(), label = { Text("Naam lamp / fixture") }, singleLine = true)
                OutlinedTextField(start, setStart, Modifier.fillMaxWidth(), label = { Text("Startkanaal (1–512)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Text("Kanaalindeling", color = Subtle)
                FixtureMode.values().forEach { option ->
                    FilterChip(selected = mode == option, onClick = { setMode(option) },
                        label = { Text("${option.name}: ${option.labels.joinToString(" – ")}") })
                }
                Button(onClick = { vm.addFixture(name.ifBlank { "Fixture ${state.fixtures.size+1}" }, start.toIntOrNull() ?: 1, mode) },
                    modifier = Modifier.fillMaxWidth()) { Text("FIXTURE TOEVOEGEN") }
            }
        }
        items(state.fixtures) { f ->
            PanelCard(f.name, "Start CH ${f.startChannel} • ${f.mode.labels.joinToString(" / ")}") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${f.channelCount} kanalen", color = Subtle, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.deleteFixture(f.id) }) { Icon(Icons.Default.Delete, "Verwijderen", tint = Color(0xFFFF8080)) }
                }
            }
        }
    }
}

@Composable
private fun ScenesScreen(state: DmxUiState, vm: DmxViewModel, name: String, setName: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PanelCard("SCÈNES", "Bewaar de volledige DMX-universe (512 kanalen) en roep hem later terug.") {
                OutlinedTextField(name, setName, Modifier.fillMaxWidth(), label = { Text("Naam van scène") }, singleLine = true)
                Button(onClick = { vm.saveScene(name.ifBlank { "Scène ${state.scenes.size+1}" }); setName("") }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Save, null); Spacer(Modifier.width(8.dp)); Text("HUIDIGE LICHTSTAND OPSLAAN")
                }
            }
        }
        items(state.scenes) { scene ->
            PanelCard(scene.name, "${scene.values.count { it > 0 }} actieve kanaalwaarden") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { vm.recallScene(scene) }, modifier = Modifier.weight(1f)) { Text("OPROEPEN") }
                    IconButton(onClick = { vm.deleteScene(scene.id) }) { Icon(Icons.Default.Delete, "Verwijderen", tint = Color(0xFFFF8080)) }
                }
            }
        }
    }
}

@Composable
private fun UsbScreen(
    state: DmxUiState, vm: DmxViewModel, devices: List<UsbDevice>, usbStatus: String,
    scan: () -> Unit, connect: (UsbDevice) -> Unit, disconnect: () -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PanelCard("USB / DMX512", "USB-OTG • 250.000 baud • 8 data bits • 2 stopbits • geen parity") {
                Text(usbStatus, color = Subtle)
                Button(onClick = scan, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Search, null); Spacer(Modifier.width(8.dp)); Text("SCAN USB-APPARATEN") }
                devices.forEach { device ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(device.productName ?: "USB DMX-interface", fontWeight = FontWeight.Bold)
                            Text(device.manufacturerName ?: "USB-serial", color = Subtle, fontSize = 11.sp)
                        }
                        Button(onClick = { connect(device) }) { Text("VERBIND") }
                    }
                    HorizontalDivider(color = Color(0xFF344151))
                }
                OutlinedButton(onClick = disconnect, modifier = Modifier.fillMaxWidth()) { Text("USB LOSKOPPELEN") }
                Text("Status: ${state.status}", color = if (state.connected) Accent else Color(0xFFFFC078))
                Text("Uitvoer: ${state.outputName}", color = Subtle, fontSize = 11.sp)
            }
        }
        item {
            PanelCard("VERVERSING", "Instelbare DMX-uitvoerfrequentie (30–44 Hz).") {
                Text("${state.refreshRate} Hz", color = Accent, fontWeight = FontWeight.Bold)
                Slider(state.refreshRate.toFloat(), { vm.setRefreshRate(it.toInt()) }, valueRange = 30f..44f, steps = 13)
            }
        }
        item {
            PanelCard("DEMO / LOOPBACK", "Test kleuren, faders, fixtures en scènes zonder USB-dongle.") {
                Button(onClick = { vm.setOutput(DemoDmxOutput()) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text("START DEMO-MODUS")
                }
                OutlinedButton(onClick = { vm.setOutput(null) }, modifier = Modifier.fillMaxWidth()) { Text("STOP DEMO / OUTPUT") }
                if (state.demo) Text("Demo actief • wijzigingen worden lokaal gesimuleerd.", color = Accent)
            }
        }
        item {
            Text("Let op: generieke USB-serial werkt alleen met interfaces die raw DMX via 250k 8N2 en break ondersteunen. Sommige USB-DMX-dongles vereisen een specifiek protocol of een aparte driver.", color = Subtle, fontSize = 11.sp)
        }
    }
}
