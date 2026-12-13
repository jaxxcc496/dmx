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
import androidx.compose.foundation.clickable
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

private var Bg by mutableStateOf(Color(0xFF0B1017))
private var Panel by mutableStateOf(Color(0xFF151E29))
private var Accent by mutableStateOf(Color(0xFF46D9C5))
private var Subtle by mutableStateOf(Color(0xFF9BAABD))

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
    val context = androidx.compose.ui.platform.LocalContext.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val prefs = remember { context.getSharedPreferences("dmx_ui_settings", Context.MODE_PRIVATE) }
    var interfaceMode by remember { mutableStateOf(prefs.getString("interface_mode", "AUTO") ?: "AUTO") }
    var themeMode by remember { mutableStateOf(prefs.getString("theme_mode", "MINT") ?: "MINT") }
    Bg = Color(android.graphics.Color.parseColor(prefs.getString("background_hex", "#0B1017")))
    Panel = Color(android.graphics.Color.parseColor(prefs.getString("panel_hex", "#151E29")))
    Accent = Color(android.graphics.Color.parseColor(prefs.getString("accent_hex", "#46D9C5")))
    Subtle = Color(android.graphics.Color.parseColor(prefs.getString("text_hex", "#9BAABD")))
    val smartHome = interfaceMode == "SMART_HOME" ||
        (interfaceMode == "AUTO" && configuration.screenWidthDp >= 600)
    val accent = when (themeMode) {
        "PURPLE" -> Color(0xFFB69CFF)
        "BLUE" -> Color(0xFF72B8FF)
        "AMBER" -> Color(0xFFFFB45C)
        else -> Color(0xFF46D9C5)
    }
    var tab by remember { mutableIntStateOf(0) }
    var selectedFixture by remember { mutableStateOf("") }
    var searchChannel by remember { mutableStateOf("1") }
    var lookName by remember { mutableStateOf("") }
    var red by remember { mutableFloatStateOf(0f) }
    var green by remember { mutableFloatStateOf(0f) }
    var blue by remember { mutableFloatStateOf(0f) }
    var opalIntensity by remember { mutableFloatStateOf(.72f) }
    var opalSoftness by remember { mutableFloatStateOf(.68f) }
    var opalShimmer by remember { mutableFloatStateOf(.12f) }
    var fixtureName by remember { mutableStateOf("Mijn lamp") }
    var fixtureStart by remember { mutableStateOf("1") }
    var fixtureMode by remember { mutableStateOf(FixtureMode.RGB) }
    var sceneName by remember { mutableStateOf("") }

    val fixture = state.fixtures.firstOrNull { it.id == selectedFixture } ?: state.fixtures.firstOrNull()

    MaterialTheme(colorScheme = darkColorScheme(
        primary = accent, secondary = Color(0xFFFFB45C), background = Bg,
        surface = Panel, onBackground = Color.White, onSurface = Color.White
    )) {
        // In tablet mode, the home dashboard already contains tiles for Colors,
        // Fixtures, Scenes, Channels and USB. Keep only destinations not on Home here.
        val navItems = if (smartHome) {
            listOf("Start", "Instellingen")
        } else {
            listOf("Kanalen", "Kleuren", "Fixtures", "Scènes", "USB", "Instellingen")
        }
        val navIcons = if (smartHome) {
            listOf(Icons.Default.Home, Icons.Default.Settings)
        } else {
            listOf(Icons.Default.Tune, Icons.Default.Palette, Icons.Default.Lightbulb,
                Icons.Default.AutoAwesome, Icons.Default.Usb, Icons.Default.Settings)
        }
        Scaffold(
            containerColor = Bg,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(if (smartHome) "DMX HOME" else "DMX STUDIO",
                                fontWeight = FontWeight.Black, letterSpacing = 1.4.sp)
                            Text(if (state.demo) "DEMO LOOPBACK" else state.outputName,
                                fontSize = 11.sp, color = Subtle)
                        }
                    },
                    actions = {
                        Surface(color = if (state.connected) Color(0xFF123D37) else Color(0xFF392B20),
                            shape = RoundedCornerShape(20.dp)) {
                            Text(if (state.connected) "● LIVE" else "● OFFLINE",
                                Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                color = if (state.connected) accent else Color(0xFFFFC078),
                                fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = { tab = if (smartHome) 7 else 5 }) {
                            Icon(Icons.Default.Settings, "Instellingen", tint = accent)
                        }
                        Spacer(Modifier.width(6.dp))
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg)
                )
            },
            bottomBar = {
                NavigationBar(containerColor = Panel) {
                    navItems.forEachIndexed { index, label ->
                        val destination = if (smartHome) {
                            if (index == 0) 0 else 7
                        } else index
                        NavigationBarItem(selected = tab == destination, onClick = { tab = destination },
                            icon = { Icon(navIcons[index], null) },
                            label = { Text(label, fontSize = if (smartHome) 11.sp else 10.sp, maxLines = 1) })
                    }
                }
            },
            floatingActionButton = {
                if ((smartHome && tab != 7) || (!smartHome && tab != 5)) {
                    FloatingActionButton(onClick = { vm.blackout() },
                        containerColor = Color(0xFFB63D4A), contentColor = Color.White) {
                        Icon(Icons.Default.PowerSettingsNew, contentDescription = "Blackout")
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (smartHome) {
                    when (tab) {
                        0 -> SmartHomeScreen(state, accent,
                            onColors = { tab = 1 }, onFixtures = { tab = 2 },
                            onScenes = { tab = 3 }, onChannels = { tab = 4 }, onUsb = { tab = 5 }, onLightShow = { tab = 6 })
                        1 -> ColorsScreen(state, vm, fixture, selectedFixture, { selectedFixture = it },
                            red, { red = it }, green, { green = it }, blue, { blue = it },
                            lookName, { lookName = it }, opalIntensity, { opalIntensity = it },
                            opalSoftness, { opalSoftness = it }, opalShimmer, { opalShimmer = it })
                        2 -> FixturesScreen(state, vm, fixtureName, { fixtureName = it }, fixtureStart, { fixtureStart = it }, fixtureMode, { fixtureMode = it })
                        3 -> ScenesScreen(state, vm, sceneName, { sceneName = it })
                        4 -> ChannelsScreen(state, vm, searchChannel, { searchChannel = it })
                        5 -> UsbScreen(state, vm, devices, usbStatus, scanUsb, requestUsb, disconnectUsb)
                        6 -> LightShowScreen(state, vm)
                        else -> SettingsScreen(interfaceMode, { interfaceMode = it; prefs.edit().putString("interface_mode", it).apply(); tab = 0 },
                            themeMode, { themeMode = it; prefs.edit().putString("theme_mode", it).apply() },
                            Bg, Panel, Accent, Subtle,
                            { Bg = it; prefs.edit().putString("background_hex", it.toArgbHex()).apply() },
                            { Panel = it; prefs.edit().putString("panel_hex", it.toArgbHex()).apply() },
                            { Accent = it; prefs.edit().putString("accent_hex", it.toArgbHex()).apply() },
                            { Subtle = it; prefs.edit().putString("text_hex", it.toArgbHex()).apply() })
                    }
                } else {
                    when (tab) {
                        0 -> ChannelsScreen(state, vm, searchChannel, { searchChannel = it })
                        1 -> ColorsScreen(state, vm, fixture, selectedFixture, { selectedFixture = it },
                            red, { red = it }, green, { green = it }, blue, { blue = it },
                            lookName, { lookName = it }, opalIntensity, { opalIntensity = it },
                            opalSoftness, { opalSoftness = it }, opalShimmer, { opalShimmer = it })
                        2 -> FixturesScreen(state, vm, fixtureName, { fixtureName = it }, fixtureStart, { fixtureStart = it }, fixtureMode, { fixtureMode = it })
                        3 -> ScenesScreen(state, vm, sceneName, { sceneName = it })
                        4 -> UsbScreen(state, vm, devices, usbStatus, scanUsb, requestUsb, disconnectUsb)
                        else -> SettingsScreen(interfaceMode, { interfaceMode = it; prefs.edit().putString("interface_mode", it).apply(); tab = 0 },
                            themeMode, { themeMode = it; prefs.edit().putString("theme_mode", it).apply() },
                            Bg, Panel, Accent, Subtle,
                            { Bg = it; prefs.edit().putString("background_hex", it.toArgbHex()).apply() },
                            { Panel = it; prefs.edit().putString("panel_hex", it.toArgbHex()).apply() },
                            { Accent = it; prefs.edit().putString("accent_hex", it.toArgbHex()).apply() },
                            { Subtle = it; prefs.edit().putString("text_hex", it.toArgbHex()).apply() })
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartHomeScreen(
    state: DmxUiState,
    accent: Color,
    onColors: () -> Unit,
    onFixtures: () -> Unit,
    onScenes: () -> Unit,
    onChannels: () -> Unit,
    onUsb: () -> Unit,
    onLightShow: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 900.dp
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(if (wide) 24.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("JOUW LICHTINSTALLATIE", color = Subtle, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
                        Text("Lichtdashboard", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Black)
                        Text("Bedien lampen, kleuren en scènes vanaf één plek.", color = Subtle, fontSize = 12.sp)
                    }
                    Surface(color = if (state.connected) Color(0xFF123D37) else Color(0xFF392B20), shape = RoundedCornerShape(18.dp)) {
                        Row(Modifier.padding(horizontal = 13.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(if (state.connected) accent else Color(0xFFFFC078), RoundedCornerShape(50)))
                            Spacer(Modifier.width(8.dp))
                            Text(if (state.connected) "LIVE" else "OFFLINE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            item {
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        HomeDashboardCard("Mijn installatie", state.fixtures.size.toString(), "ingestelde fixtures",
                            if (state.connected) "DMX-uitvoer actief" else "Verbind je USB-DMX-interface",
                            Icons.Default.Lightbulb, accent, Modifier.weight(1f), onFixtures)
                        HomeDashboardColorCard(accent, Modifier.weight(1.35f), onColors)
                        HomeDashboardCard("DMX-uitvoer", if (state.connected) "Verbonden" else "Offline",
                            state.outputName, state.refreshRate.toString() + " Hz • 512 kanalen",
                            Icons.Default.Usb, Color(0xFF72B8FF), Modifier.weight(1f), onUsb)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HomeDashboardCard("Mijn installatie", state.fixtures.size.toString(), "ingestelde fixtures",
                            if (state.connected) "DMX-uitvoer actief" else "Verbind je USB-DMX-interface",
                            Icons.Default.Lightbulb, accent, Modifier.fillMaxWidth(), onFixtures)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            HomeDashboardColorCard(accent, Modifier.weight(1.2f), onColors)
                            HomeDashboardCard("DMX-uitvoer", if (state.connected) "Verbonden" else "Offline",
                                state.outputName, state.refreshRate.toString() + " Hz",
                                Icons.Default.Usb, Color(0xFF72B8FF), Modifier.weight(1f), onUsb)
                        }
                    }
                }
            }
            item {
                Card(onClick = onLightShow, modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF30264A)),
                    shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AutoAwesome, null, tint = Color(0xFFD0B7FF), modifier = Modifier.size(34.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Lichtshow-modus", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text("5 automatische shows • start en stop wanneer jij wilt", color = Color(0xFFC8BCE0), fontSize = 12.sp)
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = Color.White)
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ruimtes & apparaten", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onFixtures) { Text("BEHEER  ›", color = accent) }
                }
            }
            item {
                if (state.fixtures.isEmpty()) {
                    Card(onClick = onFixtures, modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
                        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Add, null, tint = accent, modifier = Modifier.size(30.dp))
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text("Voeg je eerste lamp toe", color = Color.White, fontWeight = FontWeight.Bold)
                                Text("Maak een fixture en kies het DMX-startadres.", color = Subtle, fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.fixtures.chunked(if (wide) 3 else 2).forEach { group ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                group.forEach { fixture ->
                                    Card(onClick = onColors, modifier = Modifier.weight(1f),
                                        colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Default.Lightbulb, null, tint = accent, modifier = Modifier.size(25.dp))
                                            Text(fixture.name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
                                            Text("DMX " + fixture.startChannel + " • " + fixture.mode.name, color = Subtle, fontSize = 10.sp)
                                        }
                                    }
                                }
                                repeat((if (wide) 3 else 2) - group.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Favoriete scènes", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onScenes) { Text("BEKIJK ALLES  ›", color = accent) }
                }
            }
            item {
                if (state.scenes.isEmpty()) {
                    Card(onClick = onScenes, modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AutoAwesome, null, tint = accent)
                            Spacer(Modifier.width(10.dp))
                            Text("Je opgeslagen scènes verschijnen hier.", color = Subtle, fontSize = 12.sp)
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.scenes.take(if (wide) 4 else 3).forEach { scene ->
                            Card(onClick = onScenes, modifier = Modifier.weight(1f),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF202C3A)), shape = RoundedCornerShape(16.dp)) {
                                Column(Modifier.padding(13.dp)) {
                                    Icon(Icons.Default.AutoAwesome, null, tint = accent)
                                    Spacer(Modifier.height(8.dp))
                                    Text(scene.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text("Lichtscène", color = Subtle, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeQuickAction("Kanalen", Icons.Default.Tune, onChannels, Modifier.weight(1f))
                    HomeQuickAction("USB / DMX", Icons.Default.Usb, onUsb, Modifier.weight(1f))
                    HomeQuickAction("Kleuren", Icons.Default.Palette, onColors, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun HomeDashboardCard(
    title: String, value: String, detail: String, footer: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color,
    modifier: Modifier = Modifier, onClick: () -> Unit
) {
    Card(onClick = onClick, modifier = modifier.heightIn(min = 175.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF182A35)), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxSize().padding(17.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Icon(icon, null, tint = tint)
            }
            Text(value, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Black, maxLines = 1)
            Text(detail, color = Subtle, fontSize = 11.sp, maxLines = 2)
            Spacer(Modifier.weight(1f))
            HorizontalDivider(color = Color.White.copy(alpha = .08f))
            Text(footer, color = tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        }
    }
}

@Composable
private fun HomeDashboardColorCard(accent: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = modifier.heightIn(min = 175.dp),
        colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxSize().padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Kleurbediening", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Icon(Icons.Default.Palette, null, tint = accent)
            }
            Row(Modifier.fillMaxWidth().height(62.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                listOf(Color(0xFFFF5555), Color(0xFFFFC857), Color(0xFF55D98A), Color(0xFF54BFFF), Color(0xFFB36BFF)).forEach { color ->
                    Box(Modifier.weight(1f).fillMaxHeight().background(color, RoundedCornerShape(8.dp)))
                }
            }
            Text("RGB-mixer, kleurpresets en helderheidsbediening.", color = Subtle, fontSize = 11.sp)
            Text("OPEN KLEUREN  →", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun HomeQuickAction(
    title: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit, modifier: Modifier = Modifier
) {
    Card(onClick = onClick, modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun HomeTile(
    title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color, onClick: () -> Unit, modifier: Modifier = Modifier
) {
    Card(onClick = onClick, modifier = modifier.heightIn(min = 116.dp),
        colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Surface(color = tint.copy(alpha = .16f), shape = RoundedCornerShape(13.dp)) {
                Icon(icon, null, tint = tint, modifier = Modifier.padding(10.dp).size(25.dp))
            }
            Text(title, fontWeight = FontWeight.Bold, color = Color.White)
            Text(subtitle, fontSize = 11.sp, color = Subtle, maxLines = 2)
        }
    }
}

@Composable
private fun SettingsScreen(
    interfaceMode: String, setInterfaceMode: (String) -> Unit,
    themeMode: String, setThemeMode: (String) -> Unit,
    backgroundColor: Color, panelColor: Color, accentColor: Color, textColor: Color,
    setBackgroundColor: (Color) -> Unit, setPanelColor: (Color) -> Unit,
    setAccentColor: (Color) -> Unit, setTextColor: (Color) -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            PanelCard("WEERGAVE", "Kies welke bediening je wilt gebruiken.") {
                listOf("AUTO" to "Automatisch", "MOBILE" to "Mobiele controller", "SMART_HOME" to "Tablet • Smart home").forEach { (value, label) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = interfaceMode == value, onClick = { setInterfaceMode(value) })
                        Column(Modifier.weight(1f)) {
                            Text(label, fontWeight = FontWeight.SemiBold)
                            Text(when(value) {
                                "AUTO" -> "Tablet-layout vanaf 600 dp schermbreedte"
                                "MOBILE" -> "Compacte bediening voor telefoon"
                                else -> "Dashboard met grote tegels voor tablet"
                            }, color = Subtle, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        item {
            PanelCard("KLEURTHEMA", "Pas de accentkleur van de app aan.") {
                listOf("MINT" to "Mint", "PURPLE" to "Paars", "BLUE" to "Blauw", "AMBER" to "Amber").forEach { (value, label) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = themeMode == value, onClick = { setThemeMode(value) })
                        Text(label, modifier = Modifier.weight(1f))
                        Box(Modifier.size(24.dp).background(when(value) {
                            "PURPLE" -> Color(0xFFB69CFF)
                            "BLUE" -> Color(0xFF72B8FF)
                            "AMBER" -> Color(0xFFFFB45C)
                            else -> Color(0xFF46D9C5)
                        }, RoundedCornerShape(50)))
                    }
                }
            }
        }
        item {
            PanelCard("ACHTERGROND", "Kies zelf de kleur van de volledige app-achtergrond.") {
                ColorEditor("Achtergrond", backgroundColor, setBackgroundColor)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Color(0xFF0B1017), Color(0xFF182333), Color(0xFF25202F), Color(0xFFF0F2F5)).forEach { c ->
                        Box(Modifier.weight(1f).height(42.dp).background(c, RoundedCornerShape(10.dp))
                            .then(Modifier.pointerInput(c) { detectTapGestures(onTap = { setBackgroundColor(c) }) }))
                    }
                }
            }
        }
        item {
            PanelCard("KAARTEN & PANELEN", "Pas de tegels, knoppenpanelen en kaarten aan.") {
                ColorEditor("Kaartkleur", panelColor, setPanelColor)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Color(0xFF151E29), Color(0xFF202B3A), Color(0xFF30283A), Color(0xFFF8FAFC)).forEach { c ->
                        Box(Modifier.weight(1f).height(42.dp).background(c, RoundedCornerShape(10.dp))
                            .then(Modifier.pointerInput(c) { detectTapGestures(onTap = { setPanelColor(c) }) }))
                    }
                }
            }
        }
        item {
            PanelCard("KLEUREN", "Stel accent- en tekstkleur onafhankelijk in.") {
                ColorEditor("Accentkleur", accentColor, setAccentColor)
                ColorEditor("Tekstkleur", textColor, setTextColor)
            }
        }
        item {
            PanelCard("THEMA-VOORINSTELLINGEN", "Snelle combinaties die je daarna zelf verder kunt aanpassen.") {
                listOf(
                    Triple("Middernacht", Color(0xFF0B1017), Color(0xFF151E29)),
                    Triple("Ocean", Color(0xFF071B2B), Color(0xFF12334A)),
                    Triple("Paars", Color(0xFF171020), Color(0xFF2B1D3D)),
                    Triple("Licht", Color(0xFFF0F2F5), Color(0xFFFFFFFF))
                ).forEach { (name, bg, card) ->
                    OutlinedButton(onClick = { setBackgroundColor(bg); setPanelColor(card) }, modifier = Modifier.fillMaxWidth()) {
                        Text(name, color = textColor)
                    }
                }
            }
        }
        item {
            PanelCard("OVER DMX STUDIO", "Je instellingen worden automatisch op dit apparaat bewaard.") {
                Text("DMX Studio • RGB • DMX512", color = Subtle, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ColorEditor(label: String, color: Color, onColor: (Color) -> Unit) {
    var hex by remember(label) { mutableStateOf(color.toArgbHex()) }
    var red by remember(label) { mutableFloatStateOf(color.red) }
    var green by remember(label) { mutableFloatStateOf(color.green) }
    var blue by remember(label) { mutableFloatStateOf(color.blue) }
    LaunchedEffect(color) {
        hex = color.toArgbHex()
        red = color.red
        green = color.green
        blue = color.blue
    }
    val presets = listOf(
        Color(0xFF101820), Color(0xFF263746), Color(0xFF164E63), Color(0xFF146B61),
        Color(0xFF5B2C83), Color(0xFF8A3158), Color(0xFF8A4B18), Color(0xFFB7C7D8),
        Color(0xFFF2F4F7), Color(0xFFFFFFFF), Color(0xFF000000), Color(0xFF303030)
    )
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(42.dp).background(color, RoundedCornerShape(12.dp)))
            Column(Modifier.weight(1f)) {
                Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(hex, color = Subtle, fontSize = 11.sp)
            }
            TextButton(onClick = { onColor(Color(0xFF0B1017)) }) { Text("Reset") }
        }
        Text("Kies snel een kleur", color = Subtle, fontSize = 12.sp)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.chunked(6).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    line.forEach { swatch ->
                        val selected = swatch.toArgbHex().equals(color.toArgbHex(), true)
                        Box(
                            Modifier.weight(1f).height(42.dp)
                                .background(swatch, RoundedCornerShape(11.dp))
                                .then(if (selected) Modifier.padding(3.dp).background(swatch, RoundedCornerShape(8.dp)) else Modifier)
                                .clickable { onColor(swatch) }
                        )
                    }
                }
            }
        }
        Text("Of stel RGB zelf in", color = Subtle, fontSize = 12.sp)
        ColorValueSlider("Rood", red, Color(0xFFFF5B61)) { red = it; onColor(Color(red, green, blue)) }
        ColorValueSlider("Groen", green, Color(0xFF43D17D)) { green = it; onColor(Color(red, green, blue)) }
        ColorValueSlider("Blauw", blue, Color(0xFF579BFF)) { blue = it; onColor(Color(red, green, blue)) }
        OutlinedTextField(
            value = hex,
            onValueChange = { input ->
                hex = input.uppercase().let { if (it.startsWith("#")) it else "#$it" }
                runCatching { Color(android.graphics.Color.parseColor(hex)) }.onSuccess {
                    red = it.red; green = it.green; blue = it.blue; onColor(it)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("HEX (optioneel)") }
        )
    }
}

@Composable
private fun ColorValueSlider(label: String, value: Float, tint: Color, onValue: (Float) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).background(tint, RoundedCornerShape(50)))
            Spacer(Modifier.width(7.dp))
            Text(label, color = Color.White, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text((value * 255).toInt().toString(), color = Subtle, fontSize = 11.sp)
        }
        Slider(value = value, onValueChange = onValue, valueRange = 0f..1f)
    }
}

private fun Color.toArgbHex(): String =
    "#%06X".format(android.graphics.Color.rgb((red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt()))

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
    red: Float, setRed: (Float) -> Unit, green: Float, setGreen: (Float) -> Unit, blue: Float, setBlue: (Float) -> Unit,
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
                if (fixture != null) {
                    Text("Geselecteerde lamp: ${fixture.name} • startkanaal CH ${fixture.startChannel}", color = Accent, fontWeight = FontWeight.Bold)
                    Text("De app verdeelt rood, groen en blauw automatisch over de kanalen van deze fixture-modus.", color = Subtle)
                } else {
                    Text("Maak eerst een lamp aan bij Fixtures en kies daar het startkanaal.", color = Subtle)
                }
                Box(Modifier.fillMaxWidth().height(64.dp).background(Color(red/255f, green/255f, blue/255f), RoundedCornerShape(14.dp)))
                Text("ROOD  ${red.toInt()}", color = Color(0xFFFF7777))
                Slider(red, { v -> setRed(v); fixture?.let { vm.applyLook(SavedLook("live","Live kleur",v.toInt(),green.toInt(),blue.toInt()),it) } }, valueRange = 0f..255f)
                Text("GROEN  ${green.toInt()}", color = Color(0xFF70E49A))
                Slider(green, { v -> setGreen(v); fixture?.let { vm.applyLook(SavedLook("live","Live kleur",red.toInt(),v.toInt(),blue.toInt()),it) } }, valueRange = 0f..255f)
                Text("BLAUW  ${blue.toInt()}", color = Color(0xFF78AFFF))
                Slider(blue, { v -> setBlue(v); fixture?.let { vm.applyLook(SavedLook("live","Live kleur",red.toInt(),green.toInt(),v.toInt()),it) } }, valueRange = 0f..255f)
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
            PanelCard("DEMO / LOOPBACK", "Test kleuren, kanaalknoppen, fixtures en scènes zonder USB-dongle.") {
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
