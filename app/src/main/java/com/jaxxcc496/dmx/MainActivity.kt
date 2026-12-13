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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import java.util.concurrent.Executors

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
            port?.close()
            port = selected
            onConnected?.invoke(true)
            onStatus?.invoke("Verbonden: DMX-uitvoer actief")
        } catch (e: Exception) {
            onStatus?.invoke("Verbindingsfout: ${e.message}")
        }
    }

    private fun sendChannels(values: IntArray) {
        val active = port ?: return
        val packet = ByteArray(513)
        for (i in 0 until 512) packet[i + 1] = values[i].coerceIn(0, 255).toByte()
        worker.execute {
            try {
                // DMX requires a BREAK and mark-after-break before each frame.
                active.setBreak(true)
                Thread.sleep(1)
                active.setBreak(false)
                Thread.sleep(1)
                active.write(packet, 100)
            } catch (e: Exception) { runOnUiThread { onStatus?.invoke("DMX verzenden mislukt: ${e.message}") } }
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
        var startAddress by remember { mutableIntStateOf(1) }
        var master by remember { mutableFloatStateOf(1f) }
        var red by remember { mutableFloatStateOf(255f) }
        var green by remember { mutableFloatStateOf(0f) }
        var blue by remember { mutableFloatStateOf(0f) }
        var fixtureMode by remember { mutableStateOf(true) }
        activity.onStatus = { status = it }
        activity.onDevices = { devices = it; if (selected == null) selected = it.firstOrNull() }
        activity.onConnected = { connected = it }

        MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF35D0BA), secondary = Color(0xFFFFB74D), background = Color(0xFF101318), surface = Color(0xFF1A2028))) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("DMX CONTROLLER", style = MaterialTheme.typography.headlineSmall, color = Color(0xFF35D0BA))
                    Text("USB • DMX512 • 512 kanalen", color = Color.LightGray)
                    Card {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("USB-VERBINDING", style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { scan(); devices = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager).map { it.device } }) { Text("Scan USB") }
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
                            Text("RGB-LAMP", style = MaterialTheme.typography.titleMedium)
                            Box(Modifier.fillMaxWidth().height(62.dp).background(Color(red.toInt(), green.toInt(), blue.toInt())))
                            Text("Startadres: $startAddress")
                            Slider(startAddress.toFloat(), { startAddress = it.toInt().coerceIn(1, 510) }, valueRange = 1f..510f, steps = 508)
                            ColorSlider("Rood", red, { red = it }, Color.Red)
                            ColorSlider("Groen", green, { green = it }, Color.Green)
                            ColorSlider("Blauw", blue, { blue = it }, Color.Blue)
                            Text("Master dimmer: ${(master * 100).toInt()}%")
                            Slider(master, { master = it }, valueRange = 0f..1f)
                            Button(onClick = {
                                val next = channels.copyOf()
                                next[startAddress - 1] = (red * master).toInt()
                                next[startAddress] = (green * master).toInt()
                                next[startAddress + 1] = (blue * master).toInt()
                                channels = next
                                send(next)
                            }, enabled = connected, modifier = Modifier.fillMaxWidth()) { Text("Verstuur kleur") }
                        }
                    }
                    Card {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("DMX-KANALEN", style = MaterialTheme.typography.titleMedium)
                            Text("Kanaalwaarden 0–255 • wijzig een fader en verstuur daarna")
                            (0 until 16).forEach { index ->
                                var value by remember { mutableFloatStateOf(channels[index].toFloat()) }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("CH ${index + 1}", Modifier.width(55.dp))
                                    Slider(value, { value = it; val copy = channels.copyOf(); copy[index] = it.toInt(); channels = copy }, Modifier.weight(1f), valueRange = 0f..255f)
                                    Text(value.toInt().toString(), Modifier.width(32.dp))
                                }
                            }
                            Button(onClick = { send(channels) }, enabled = connected, modifier = Modifier.fillMaxWidth()) { Text("Verstuur kanalen") }
                        }
                    }
                    Button(onClick = { channels = IntArray(512); master = 0f; send(channels) }, enabled = connected, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3261E)), modifier = Modifier.fillMaxWidth()) { Text("BLACKOUT — ALLES UIT") }
                    Text("Let op: ondersteuning hangt af van de USB-DMX-interface. Niet elke adapter gebruikt standaard USB-serial.", style = MaterialTheme.typography.bodySmall, color = Color.LightGray)
                }
            }
        }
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
