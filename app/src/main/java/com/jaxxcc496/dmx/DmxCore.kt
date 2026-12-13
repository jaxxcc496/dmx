package com.jaxxcc496.dmx

import android.hardware.usb.UsbDevice
import com.hoho.android.usbserial.driver.UsbSerialPort
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import kotlin.math.roundToInt

/** A DMX universe always contains 512 slots; values are unsigned 0..255. */
data class DmxUniverse(val slots: IntArray = IntArray(512)) {
    operator fun get(channel: Int): Int = slots[(channel - 1).coerceIn(0, 511)]
    fun changed(channel: Int, value: Int): DmxUniverse = copy(slots = slots.copyOf().also {
        it[(channel - 1).coerceIn(0, 511)] = value.coerceIn(0, 255)
    })
    fun blackout() = DmxUniverse()
}

enum class FixtureMode(val labels: List<String>) {
    RGB(listOf("Rood", "Groen", "Blauw")),
    DIMMER_RGB(listOf("Dimmer", "Rood", "Groen", "Blauw")),
    RGBAW(listOf("Rood", "Groen", "Blauw", "Amber", "Wit")),
    RGBWAUV(listOf("Rood", "Groen", "Blauw", "Wit", "Amber", "UV"))
}

data class FixturePatch(
    val id: String,
    val name: String,
    val startChannel: Int,
    val mode: FixtureMode
) {
    val channelCount: Int get() = mode.labels.size
    fun apply(universe: DmxUniverse, values: List<Int>): DmxUniverse {
        var result = universe
        values.take(channelCount).forEachIndexed { index, value ->
            val channel = startChannel + index
            if (channel in 1..512) result = result.changed(channel, value)
        }
        return result
    }
}

data class SavedLook(
    val id: String,
    val name: String,
    val red: Int,
    val green: Int,
    val blue: Int,
    val amber: Int = 0,
    val white: Int = 0,
    val uv: Int = 0,
    val opal: Boolean = false,
    val intensity: Float = 0.72f,
    val softness: Float = 0.68f,
    val shimmer: Float = 0.12f
)

data class DmxScene(val id: String, val name: String, val values: List<Int>)

interface DmxOutput {
    val description: String
    suspend fun writeFrame(universe: DmxUniverse)
    suspend fun close()
}

/**
 * Generic USB-serial DMX output. Adapter-specific protocols can implement DmxOutput
 * separately. Not every USB-DMX interface exposes a raw 250k 8N2 serial port.
 */
class UsbSerialDmxOutput(
    private val port: UsbSerialPort,
    override val description: String
) : DmxOutput {
    override suspend fun writeFrame(universe: DmxUniverse) {
        val frame = ByteArray(513)
        universe.slots.forEachIndexed { index, value -> frame[index + 1] = value.coerceIn(0, 255).toByte() }
        port.setBreak(true)
        delay(1)
        port.setBreak(false)
        delay(1)
        port.write(frame, 100)
    }
    override suspend fun close() { runCatching { port.close() } }
}

/** Loopback mode keeps the same UI/mapping path but does not touch USB hardware. */
class DemoDmxOutput : DmxOutput {
    override val description = "Demo / Loopback"
    var lastFrame: DmxUniverse = DmxUniverse()
        private set
    var framesSent: Long = 0
        private set
    override suspend fun writeFrame(universe: DmxUniverse) {
        lastFrame = DmxUniverse(universe.slots.copyOf())
        framesSent++
    }
    override suspend fun close() = Unit
}

fun rgbToFixtureValues(look: SavedLook, mode: FixtureMode): List<Int> {
    val scale = look.intensity.coerceIn(0f, 1f)
    val r = (look.red * scale).roundToInt()
    val g = (look.green * scale).roundToInt()
    val b = (look.blue * scale).roundToInt()
    return when (mode) {
        FixtureMode.RGB -> listOf(r, g, b)
        FixtureMode.DIMMER_RGB -> listOf((scale * 255).roundToInt(), look.red, look.green, look.blue)
        FixtureMode.RGBAW -> listOf(r, g, b, (look.amber * scale).roundToInt(), (look.white * scale).roundToInt())
        FixtureMode.RGBWAUV -> listOf(r, g, b, (look.white * scale).roundToInt(), (look.amber * scale).roundToInt(), (look.uv * scale).roundToInt())
    }
}

/** Opal is a soft pastel-white blend with restrained cyan/blue/pink undertones. */
fun opalLook(intensity: Float, softness: Float, shimmer: Float, phase: Float = 0f): SavedLook {
    val soft = softness.coerceIn(0f, 1f)
    val wave = (kotlin.math.sin(phase) * shimmer.coerceIn(0f, 0.4f) * 24f)
    fun channel(base: Float, tint: Float) = (base + tint * (1f - soft) + wave).roundToInt().coerceIn(0, 255)
    return SavedLook(
        id = "opal", name = "Opalaan",
        red = channel(225f, 18f), green = channel(235f, 14f), blue = channel(242f, 13f),
        white = 230, opal = true, intensity = intensity, softness = softness, shimmer = shimmer
    )
}
