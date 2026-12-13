package com.jaxxcc496.dmx

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class DmxUiState(
    val universe: DmxUniverse = DmxUniverse(),
    val looks: List<SavedLook> = emptyList(),
    val fixtures: List<FixturePatch> = emptyList(),
    val scenes: List<DmxScene> = emptyList(),
    val connected: Boolean = false,
    val demo: Boolean = false,
    val status: String = "Niet verbonden",
    val outputName: String = "Geen USB-apparaat",
    val refreshRate: Int = 40,
    val selectedBank: Int = 0
)

class DmxViewModel(app: Application) : AndroidViewModel(app) {
    private val store = DmxPresetStore(app)
    private val _state = MutableStateFlow(DmxUiState(
        looks = store.loadLooks(), fixtures = store.loadFixtures(), scenes = store.loadScenes()
    ))
    val state: StateFlow<DmxUiState> = _state.asStateFlow()
    private var output: DmxOutput? = null
    private var loop: Job? = null
    private var phase = 0f

    fun setOutput(next: DmxOutput?) {
        viewModelScope.launch {
            loop?.cancel()
            output?.close()
            output = next
            _state.value = _state.value.copy(
                connected = next != null,
                demo = next is DemoDmxOutput,
                outputName = next?.description ?: "Geen USB-apparaat",
                status = if (next == null) "Niet verbonden" else "Verbonden • live DMX actief"
            )
            if (next != null) startOutputLoop()
        }
    }

    private fun startOutputLoop() {
        loop = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val snapshot = _state.value
                try {
                    output?.writeFrame(snapshot.universe)
                    withContext(Dispatchers.Main) {
                        _state.value = _state.value.copy(status = "Live • ${snapshot.refreshRate} Hz")
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        _state.value = _state.value.copy(status = "DMX-fout: ${e.message}")
                    }
                    delay(300)
                }
                delay(1000L / _state.value.refreshRate.coerceIn(1, 44))
            }
        }
    }

    fun setRefreshRate(rate: Int) { _state.value = _state.value.copy(refreshRate = rate.coerceIn(30, 44)) }
    fun setBank(bank: Int) { _state.value = _state.value.copy(selectedBank = bank.coerceIn(0, 31)) }
    fun setChannel(channel: Int, value: Int) {
        _state.value = _state.value.copy(universe = _state.value.universe.changed(channel, value))
    }
    fun blackout() { _state.value = _state.value.copy(universe = DmxUniverse()) }

    fun setRgbChannels(redChannel: Int, greenChannel: Int, blueChannel: Int, red: Int, green: Int, blue: Int) {
        var universe = _state.value.universe
        if (redChannel in 1..512) universe = universe.changed(redChannel, red)
        if (greenChannel in 1..512) universe = universe.changed(greenChannel, green)
        if (blueChannel in 1..512) universe = universe.changed(blueChannel, blue)
        _state.value = _state.value.copy(universe = universe)
    }

    fun flash(channel: Int, pressed: Boolean) = setChannel(channel, if (pressed) 255 else 0)

    fun saveLook(look: SavedLook) {
        val updated = _state.value.looks.filterNot { it.id == look.id } + look
        store.saveLooks(updated)
        _state.value = _state.value.copy(looks = updated)
    }
    fun deleteLook(id: String) {
        val updated = _state.value.looks.filterNot { it.id == id }
        store.saveLooks(updated)
        _state.value = _state.value.copy(looks = updated)
    }
    fun applyLook(look: SavedLook, fixture: FixturePatch?) {
        if (fixture == null) return
        _state.value = _state.value.copy(universe = fixture.apply(_state.value.universe, rgbToFixtureValues(look, fixture.mode)))
    }
    fun makeLook(name: String, r: Int, g: Int, b: Int, opal: Boolean = false,
                 intensity: Float = .72f, softness: Float = .68f, shimmer: Float = .12f) {
        saveLook(SavedLook(UUID.randomUUID().toString(), name, r, g, b,
            white = if (opal) 230 else 0, opal = opal, intensity = intensity,
            softness = softness, shimmer = shimmer))
    }
    fun addFixture(name: String, start: Int, mode: FixtureMode) {
        if (start !in 1..(513 - mode.labels.size)) return
        val updated = _state.value.fixtures + FixturePatch(UUID.randomUUID().toString(), name, start, mode)
        store.saveFixtures(updated)
        _state.value = _state.value.copy(fixtures = updated)
    }
    fun deleteFixture(id: String) {
        val updated = _state.value.fixtures.filterNot { it.id == id }
        store.saveFixtures(updated)
        _state.value = _state.value.copy(fixtures = updated)
    }
    fun saveScene(name: String) {
        val updated = _state.value.scenes + DmxScene(UUID.randomUUID().toString(), name, _state.value.universe.slots.toList())
        store.saveScenes(updated)
        _state.value = _state.value.copy(scenes = updated)
    }
    fun recallScene(scene: DmxScene) {
        val slots = IntArray(512) { i -> scene.values.getOrElse(i) { 0 }.coerceIn(0, 255) }
        _state.value = _state.value.copy(universe = DmxUniverse(slots))
    }
    fun deleteScene(id: String) {
        val updated = _state.value.scenes.filterNot { it.id == id }
        store.saveScenes(updated)
        _state.value = _state.value.copy(scenes = updated)
    }
    fun applyOpal(fixture: FixturePatch?, intensity: Float, softness: Float, shimmer: Float) {
        phase += .12f
        applyLook(opalLook(intensity, softness, shimmer, phase), fixture)
    }
    override fun onCleared() {
        loop?.cancel()
        viewModelScope.launch { output?.close() }
        super.onCleared()
    }
}
