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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

private data class ColorPreset(val name: String, val red: Int, val green: Int, val blue: Int)

class MainActivity : ComponentActivity() {
    private lateinit var usbManager: UsbManager
    private var port: UsbSerialPort? = null
    private val worker = Executors.newSingleThreadExecutor()
    private val permissionAction = "com.jaxxcc496.dmx.USB_PERMISSION"
    private var onStatus: ((String) -> Unit)? = null
    private var onDevices: ((List<UsbDevice>) -> Unit)? = null
    private var onConnected: ((Boolean) -> Unit)? = null

    private val permissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == permissionAction) {
                val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
                if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) && device != null) {
                    openDevice(device)
                } else onStatus?.invoke("USB-toestemming geweigerd")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usbManager = getSystemService(Context.USB_SERVICE) as UsbManager
        registerReceiver(permissionReceiver, IntentFilter(permissionAction), RECEIVER_NOT_EXPORTED)
        setContent { DmxScreen(::scanDevices, ::connectDevice, ::sendChannels, ::disconnect, this) }
    }

    private fun scanDevices() {
        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        val devices = drivers.map { it.device }
        onDevices?.invoke(devices)
        onStatus?.invoke(if (devices.isEmpty()) "Geen ondersteunde USB-serial adapter gevonden" else "${devices.size} adapter(s) gevonden")
    }

    private fun connectDevice(device: UsbDevice) {
        if (usbManager.hasPermission(device)) openDevice(device) else {
            val pi = PendingIntent.getBroadcast(this, 0, Intent(permissionAction).setPackage(packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            usbManager.requestPermission(device, pi)
        }
    }

    private fun openDevice(device: UsbDevice) {
        try {
            val driver = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager).firstOrNull { it.device.deviceId == device.deviceId }
                ?: throw IllegalStateException("Geen passende USB-serial driver")
            val connection = usbManager.openDevice(device) ?: throw IllegalStateException("Kan USB-apparaat niet openen")
            val selected = driver.ports.first()
            selected.open(connection)
            selected.setParameters(250000, 8, UsbSerialPort.STOPBITS_2, UsbSerialPort.PARITY_NONE)
            try { port?.close() } catch (_: Exception) {}
            port = selected
            onConnected?.invoke(true)
            onStatus?.invoke("Verbonden. Live DMX wordt verzonden.")
        } catch (e: Exception) {
            onStatus?.invoke("Verbindingsfout: ${e.message}")
        }
    }

    // One DMX frame: start code (0) followed by 512 channel values.
    private fun sendChannels(values: IntArray) {
        val active = port ?: return
        val packet = ByteArray(513)
        for (i in 0 until 512) packet[i + 1] = values[i].coerceIn(0, 255).toByte()
        worker.execute {
            try {
                active.setBreak(true)
                Thread.sleep(1)
                active.setBreak(false)
                Thread.sleep(1)
                active.write(packet, 250)
            } catch (e: Exception) {
                runOnUiThread { onStatus?.invoke("DMX verzenden mislukt: ${e.message}") }
            }
        }
    }

    private fun disconnect() {
        try { port?.close() } catch (_: Exception) {}
        port = null
        onConnected?.invoke(false)
        onStatus?.invoke("Niet verbonden")
    }

    override fun onDestroy() {
        disconnect()
        unregisterReceiver(permissionReceiver)
        worker.shutdownNow()
        super.onDestroy()
    }

    @Composable
    private fun DmxScreen(
        scan: () -> Unit,
        connect: (UsbDevice) -> Unit,
        send: (IntArray) -> Unit,
        disconnect: () -> Unit,
        activity: MainActivity
    ) {
        var devices by remember { mutableStateOf(emptyList<UsbDevice>()) }
        var selected by remember { mutableStateOf<UsbDevice?>(null) }
        var status by remember { mutableStateOf("Niet verbonden") }
        var connected by remember { mutableStateOf(false) }
        var channels by remember { mutableStateOf(IntArray(512)) }
        var redChannel by remember { mutableIntStateOf(1) }
        var greenChannel by remember { mutableIntStateOf(2) }
        var blueChannel by remember { mutableIntStateOf(3) }
        var manualChannel by remember { mutableIntStateOf(1) }
        var manualValue by remember { mutableFloatStateOf(0f) }
        var master by remember { mutableFloatStateOf(1f) }
        var red by remember { mutableFloatStateOf(255f) }
        var green by remember { mutableFloatStateOf(0f) }
        var blue by remember { mutableFloatStateOf(0f) }
        var presetName by remember { mutableStateOf("") }
        val preferences = remember { activity.getSharedPreferences("dmx_presets", Context.MODE_PRIVATE) }
        val presets: SnapshotStateList<ColorPreset> = remember {
            val loaded = preferences.getStringSet("colors", emptySet()).orEmpty().mapNotNull { item ->
                val p = item.split("|")
                if (p.size == 4) p[0].let { name ->
                    ColorPreset(name, p[1].toIntOrNull() ?: return@mapNotNull null,
                        p[2].toIntOrNull() ?: return@mapNotNull null,
                        p[3].toIntOrNull() ?: return@mapNotNull null)
                } else null
            }
            mutableStateListOf<ColorPreset>().also { it.addAll(loaded) }
        }

        activity.onStatus = { status = it }
        activity.onDevices = { devices = it; if (selected == null) selected = it.firstOrNull() }
        activity.onConnected = { connected = it }

        fun applyRgb(r: Float, g: Float, b: Float, dimmer: Float = master) {
            red = r.coerceIn(0f, 255f)
            green = g.coerceIn(0f, 255f)
            blue = b.coerceIn(0f, 255f)
            val next = channels.copyOf()
            next[redChannel - 1] = (red * dimmer).toInt()
            next[greenChannel - 1] = (green * dimmer).toInt()
            next[blueChannel - 1] = (blue * dimmer).toInt()
            channels = next
        }

        // Keep sending the latest channel values while connected; sliders and presets update live.
        val latestChannels by rememberUpdatedState(channels)
        LaunchedEffect(connected) {
            while (connected) {
                send(latestChannels.copyOf())
                delay(40)
            }
        }

        MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF35D0BA), secondary = Color(0xFFFFB74D), background = Color(0xFF101318), surface = Color(0xFF1A2028))) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("DMX CONTROLLER", style = MaterialTheme.typography.headlineSmall, color = Color(0xFF35D0BA))
                    Text("USB • DMX512 • 512 kanalen", color = Color.LightGray)
                    Card {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("USB-VERBINDING", style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { scan() }) { Text("Scan USB") }
                                OutlinedButton(onClick = { disconnect() }, enabled = connected) { Text("Loskoppelen") }
                            }
                            devices.forEach { device ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = selected?.deviceId == device.deviceId, onClick = { selected = device })
                                    Text("${device.manufacturerName ?: "USB"} • ${device.productName ?: "DMX adapter"}", Modifier.weight(1f))
                                    Button(onClick = { connect(device) }, enabled = !connected) { Text("Connect") }
                                }
                            }
                            Text(status, color = if (connected) Color(0xFF35D0BA) else Color.LightGray)
                        }
                    }
                    Card {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("RGB-LAMP — LIVE KLEUR", style = MaterialTheme.typography.titleMedium)
                            Box(Modifier.fillMaxWidth().height(70.dp).background(Color(red / 255f, green / 255f, blue / 255f)))
                            Text("Kies zelf welk DMX-kanaal elke kleur gebruikt (1–512).", color = Color.LightGray)
                            ChannelNumberInput("DMX-kanaal ROOD", redChannel, { redChannel = it; applyRgb(red, green, blue) })
                            ColorSlider("ROOD", red, { applyRgb(it, green, blue) }, Color(0xFFFF5C62))
                            ChannelNumberInput("DMX-kanaal GROEN", greenChannel, { greenChannel = it; applyRgb(red, green, blue) })
                            ColorSlider("GROEN", green, { applyRgb(red, it, blue) }, Color(0xFF54D68B))
                            ChannelNumberInput("DMX-kanaal BLAUW", blueChannel, { blueChannel = it; applyRgb(red, green, blue) })
                            ColorSlider("BLAUW", blue, { applyRgb(red, green, it) }, Color(0xFF579BFF))
                            if (setOf(redChannel, greenChannel, blueChannel).size != 3) {
                                Text("Kies drie verschillende kanalen voor RGB.", color = Color(0xFFFFB74D))
                            }
                            Text("Master dimmer: ${(master * 100).toInt()}%")
                            Slider(master, { master = it; applyRgb(red, green, blue, it) }, valueRange = 0f..1f)
                            Text("Kleurenknoppen", style = MaterialTheme.typography.titleSmall)
                            Text("Tik op een kleur om hem direct toe te passen:")
                            if (presets.isEmpty()) Text("Nog geen opgeslagen kleuren.")
                            presets.forEachIndexed { index, preset ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { applyRgb(preset.red.toFloat(), preset.green.toFloat(), preset.blue.toFloat()) },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(preset.red / 255f, preset.green / 255f, preset.blue / 255f)),
                                        modifier = Modifier.weight(1f)
                                    ) { Text(preset.name, color = if (preset.red + preset.green + preset.blue > 380) Color.Black else Color.White) }
                                    TextButton(onClick = {
                                        presets.removeAt(index)
                                        preferences.edit().putStringSet("colors", presets.map { "${it.name}|${it.red}|${it.green}|${it.blue}" }.toSet()).apply()
                                    }) { Text("Verwijder") }
                                }
                            }
                            OutlinedTextField(
                                value = presetName,
                                onValueChange = { presetName = it },
                                label = { Text("Naam nieuwe kleurenknop") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = {
                                    val name = presetName.trim().ifBlank { "Kleur ${presets.size + 1}" }.replace("|", " ")
                                    presets.add(ColorPreset(name, red.toInt(), green.toInt(), blue.toInt()))
                                    preferences.edit().putStringSet("colors", presets.map { "${it.name}|${it.red}|${it.green}|${it.blue}" }.toSet()).apply()
                                    presetName = ""
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("+ Bewaar als kleurenknop") }
                        }
                    }
                    Card {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("HANDMATIG DMX-KANAAL", style = MaterialTheme.typography.titleMedium)
                            Text("Selecteer één kanaal uit 1 t/m 512 en verander alleen dat kanaal.", color = Color.LightGray)
                            ChannelNumberInput("Geselecteerd kanaal", manualChannel, {
                                manualChannel = it
                                manualValue = channels[it - 1].toFloat()
                            })
                            Text("Waarde: ${manualValue.toInt()} / 255")
                            Slider(manualValue, {
                                manualValue = it
                                val copy = channels.copyOf()
                                copy[manualChannel - 1] = it.toInt()
                                channels = copy
                            }, valueRange = 0f..255f)
                        }
                    }
                    Button(onClick = {
                        channels = IntArray(512)
                        red = 0f; green = 0f; blue = 0f; master = 0f
                    }, enabled = connected, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3261E)), modifier = Modifier.fillMaxWidth()) { Text("BLACKOUT — ALLES UIT") }
                    Text("Als de lamp nog niet reageert, kan jouw USB-DMX-interface een eigen protocol nodig hebben. Stuur dan een foto of het merk/model van de adapter.", style = MaterialTheme.typography.bodySmall, color = Color.LightGray)
                }
            }
        }
    }


    @Composable
    private fun ChannelNumberInput(label: String, value: Int, onValue: (Int) -> Unit) {
        var text by remember(value) { mutableStateOf(value.toString()) }
        OutlinedTextField(
            value = text,
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(3)
                text = digits
                digits.toIntOrNull()?.let { if (it in 1..512) onValue(it) }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
    }

    @Composable
    private fun ColorSlider(label: String, value: Float, change: (Float) -> Unit, tint: Color) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.width(65.dp))
            Slider(value, change, Modifier.weight(1f), valueRange = 0f..255f)
            Text(value.toInt().toString(), Modifier.width(32.dp))
        }
    }
}
