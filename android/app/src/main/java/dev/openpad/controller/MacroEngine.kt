package dev.openpad.controller

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

data class MacroStep(
    val delayMs: Long,
    val buttons: Int,
    val lt: Int,
    val rt: Int,
    val lx: Int,
    val ly: Int,
    val rx: Int,
    val ry: Int,
) {
    fun toJson() = JSONObject()
        .put("d", delayMs).put("b", buttons)
        .put("lt", lt).put("rt", rt)
        .put("lx", lx).put("ly", ly)
        .put("rx", rx).put("ry", ry)

    companion object {
        fun fromJson(j: JSONObject) = MacroStep(
            delayMs = j.optLong("d", 16L).coerceIn(0L, 10000L),
            buttons = j.optInt("b", 0),
            lt = j.optInt("lt", 0), rt = j.optInt("rt", 0),
            lx = j.optInt("lx", 0), ly = j.optInt("ly", 0),
            rx = j.optInt("rx", 0), ry = j.optInt("ry", 0),
        )
    }
}

data class MacroDef(
    val id: String,
    val name: String,
    val triggerButtons: List<String>,
    val steps: List<MacroStep>,
    val loop: Boolean = false,
    val btnX: Float = 0.5f,
    val btnY: Float = 0.22f,
    val btnSize: Float = 0.14f,
    val btnVisible: Boolean = true,
) {
    fun toJson() = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("loop", loop)
        .put("bx", btnX.toDouble())
        .put("by", btnY.toDouble())
        .put("bs", btnSize.toDouble())
        .put("bv", btnVisible)
        .put("trigger", JSONArray(triggerButtons))
        .put("steps", JSONArray(steps.map { it.toJson() }))

    companion object {
        fun fromJson(j: JSONObject): MacroDef {
            val trig = j.optJSONArray("trigger") ?: JSONArray()
            val st = j.optJSONArray("steps") ?: JSONArray()
            return MacroDef(
                id = j.optString("id", System.currentTimeMillis().toString()),
                name = j.optString("name", "Macro"),
                triggerButtons = (0 until trig.length()).map { trig.getString(it) },
                steps = (0 until st.length()).map { MacroStep.fromJson(st.getJSONObject(it)) },
                loop = j.optBoolean("loop", false),
                btnX = j.optDouble("bx", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                btnY = j.optDouble("by", 0.22).toFloat().coerceIn(0.08f, 0.92f),
                btnSize = j.optDouble("bs", 0.14).toFloat().coerceIn(0.06f, 0.6f),
                btnVisible = j.optBoolean("bv", true),
            )
        }
    }
}

object MacroButtons {
    val ALL = listOf("A", "B", "X", "Y", "LB", "RB", "LT", "RT", "L3", "R3", "START", "BACK", "UP", "DOWN", "LEFT", "RIGHT")
    val BIT_MAP = mapOf(
        "A" to Btn.A, "B" to Btn.B, "X" to Btn.X, "Y" to Btn.Y,
        "LB" to Btn.LB, "RB" to Btn.RB, "L3" to Btn.L3, "R3" to Btn.R3,
        "START" to Btn.START, "BACK" to Btn.BACK,
        "UP" to Btn.UP, "DOWN" to Btn.DOWN, "LEFT" to Btn.LEFT, "RIGHT" to Btn.RIGHT,
    )

    fun maskFor(names: Collection<String>): Int {
        var m = 0
        for (n in names) m = m or (BIT_MAP[n] ?: 0)
        return m
    }
}

/**
 * Handles Turbo (rapid-fire) and Recorded Macro recording/playback.
 */
class MacroEngine(ctx: Context, private val prefs: Prefs, private val onTick: () -> Unit) {
    private val file = File(ctx.filesDir, "macros.json")
    val macros = mutableStateListOf<MacroDef>()

    var recording by mutableStateOf(false); private set
    var recordingTrigger by mutableStateOf(false); private set
    val capturedTrigger = mutableStateListOf<String>()
    var playingMacroName by mutableStateOf<String?>(null); private set
    @Volatile private var playingMacroId: String? = null
    private val playToken = AtomicLong(0)

    private val recordedSteps = ArrayList<MacroStep>()
    private var lastRecordAt = 0L
    private var prevRecordedState: PadState? = null

    @Volatile var macroOverride: PadState? = null; private set
    @Volatile private var running = true

    private val turboToggledOn = HashSet<String>()
    private var prevPhysicalTurboHeld = HashSet<String>()
    private var prevComboDown = HashSet<String>()

    init {
        load()
        // Dedicated lightweight ticker for Turbo pulses (runs at ~120Hz when active).
        thread(isDaemon = true, name = "lanpad-turbo") {
            while (running) {
                if (prefs.turboButtons.isNotEmpty() || turboToggledOn.isNotEmpty()) {
                    onTick()
                    Thread.sleep(8)
                } else {
                    Thread.sleep(40)
                }
            }
        }
    }

    fun load() {
        macros.clear()
        if (!file.exists()) return
        runCatching {
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) macros.add(MacroDef.fromJson(arr.getJSONObject(i)))
        }
    }

    private fun persist() {
        file.writeText(JSONArray(macros.map { it.toJson() }).toString())
    }

    fun saveMacro(m: MacroDef) {
        val idx = macros.indexOfFirst { it.id == m.id }
        if (idx >= 0) macros[idx] = m else macros.add(m)
        persist()
    }

    fun deleteMacro(id: String) {
        if (playingMacroId == id) stopPlayback()
        macros.removeAll { it.id == id }
        persist()
    }

    fun updateMacroEl(id: String, bx: Float, by: Float, bs: Float, bv: Boolean) {
        val idx = macros.indexOfFirst { it.id == id }
        if (idx >= 0) {
            macros[idx] = macros[idx].copy(
                btnX = bx.coerceIn(0.05f, 0.95f),
                btnY = by.coerceIn(0.08f, 0.92f),
                btnSize = bs.coerceIn(0.06f, 0.6f),
                btnVisible = bv,
            )
            persist()
        }
    }

    fun toEls(): List<El> = macros.map {
        El("MACRO:${it.id}", it.btnX, it.btnY, it.btnSize, it.btnVisible, label = it.name)
    }

    fun startTriggerCapture() {
        capturedTrigger.clear()
        recordingTrigger = true
    }

    fun stopTriggerCapture() {
        recordingTrigger = false
    }

    fun clearTriggerCapture() {
        capturedTrigger.clear()
    }

    fun setCapturedTrigger(list: List<String>) {
        capturedTrigger.clear()
        capturedTrigger.addAll(list)
    }

    fun captureTriggerSample(rawButtons: Int, rawLt: Int, rawRt: Int) {
        if (!recordingTrigger) return
        if (rawLt > 32 && !capturedTrigger.contains("LT")) capturedTrigger.add("LT")
        if (rawRt > 32 && !capturedTrigger.contains("RT")) capturedTrigger.add("RT")
        for ((name, bit) in MacroButtons.BIT_MAP) {
            if ((rawButtons and bit) != 0 && !capturedTrigger.contains(name)) {
                capturedTrigger.add(name)
            }
        }
    }

    fun startRecording() {
        recordingTrigger = false
        recordedSteps.clear()
        prevRecordedState = null
        lastRecordAt = System.currentTimeMillis()
        recording = true
    }

    fun stopRecording(name: String, triggerButtons: List<String>, loop: Boolean, editId: String? = null): MacroDef? {
        recording = false
        if (recordedSteps.isEmpty()) return null
        // Append release-all frame so playback never leaves buttons stuck.
        recordedSteps.add(MacroStep(30L, 0, 0, 0, 0, 0, 0, 0))
        val existing = editId?.let { id -> macros.firstOrNull { it.id == id } }
        val slotOffset = (macros.size % 5) * 0.11f
        val def = MacroDef(
            id = existing?.id ?: "m_${System.currentTimeMillis()}",
            name = name.ifBlank { existing?.name ?: "Macro ${macros.size + 1}" },
            triggerButtons = triggerButtons,
            steps = recordedSteps.toList(),
            loop = loop,
            btnX = existing?.btnX ?: (0.25f + slotOffset).coerceIn(0.1f, 0.85f),
            btnY = existing?.btnY ?: 0.18f,
        )
        saveMacro(def)
        return def
    }

    fun cancelRecording() {
        recording = false
        recordedSteps.clear()
    }

    fun recordSample(s: PadState) {
        if (!recording) return
        if (s == prevRecordedState) return
        val now = System.currentTimeMillis()
        val dt = (now - lastRecordAt).coerceIn(0L, 5000L)
        lastRecordAt = now
        prevRecordedState = s
        recordedSteps.add(MacroStep(dt, s.buttons, s.lt, s.rt, s.lx, s.ly, s.rx, s.ry))
    }

    /** Checks if any saved macro's trigger combo was just pressed, and handles Turbo toggles. */
    fun processTriggers(rawButtons: Int, rawLt: Int, rawRt: Int) {
        if (recording || recordingTrigger) return
        // 1. Turbo toggle-mode edge detection
        if (prefs.turboToggleMode) {
            val nowHeld = HashSet<String>()
            for (name in prefs.turboButtons) {
                val active = when (name) {
                    "LT" -> rawLt > 32
                    "RT" -> rawRt > 32
                    else -> (rawButtons and (MacroButtons.BIT_MAP[name] ?: 0)) != 0
                }
                if (active) {
                    nowHeld.add(name)
                    if (!prevPhysicalTurboHeld.contains(name)) {
                        if (!turboToggledOn.add(name)) turboToggledOn.remove(name)
                    }
                }
            }
            prevPhysicalTurboHeld = nowHeld
        } else if (turboToggledOn.isNotEmpty()) {
            turboToggledOn.clear()
        }

        // 2. Macro combo triggers
        for (m in macros) {
            if (m.triggerButtons.isEmpty() || m.steps.isEmpty()) continue
            val allHeld = m.triggerButtons.all { name ->
                when (name) {
                    "LT" -> rawLt > 32
                    "RT" -> rawRt > 32
                    else -> (rawButtons and (MacroButtons.BIT_MAP[name] ?: 0)) != 0
                }
            }
            if (allHeld) {
                if (!prevComboDown.contains(m.id)) {
                    prevComboDown.add(m.id)
                    if (playingMacroName == m.name) stopPlayback() else playMacro(m)
                }
            } else {
                prevComboDown.remove(m.id)
            }
        }
    }

    fun playMacro(m: MacroDef) {
        if (m.steps.isEmpty()) return
        val myToken = playToken.incrementAndGet()
        playingMacroId = m.id
        playingMacroName = m.name
        macroOverride = null
        thread(isDaemon = true, name = "lanpad-macro-$myToken") {
            do {
                for (step in m.steps) {
                    if (playToken.get() != myToken) break
                    if (step.delayMs > 0) Thread.sleep(step.delayMs)
                    if (playToken.get() != myToken) break
                    macroOverride = PadState(step.buttons, step.lt, step.rt, step.lx, step.ly, step.rx, step.ry)
                    onTick()
                }
            } while (m.loop && playToken.get() == myToken)
            if (playToken.get() == myToken) {
                macroOverride = null
                playingMacroId = null
                playingMacroName = null
                onTick()
            }
        }
    }

    fun stopPlayback() {
        playToken.incrementAndGet()
        playingMacroId = null
        playingMacroName = null
        macroOverride = null
        onTick()
    }

    /** Applies Turbo pulsing to raw buttons/triggers. */
    fun applyTurbo(rawButtons: Int, rawLt: Int, rawRt: Int): Triple<Int, Int, Int> {
        val turboSet = prefs.turboButtons
        if (turboSet.isEmpty()) return Triple(rawButtons, rawLt, rawRt)

        val periodMs = (1000L / prefs.turboRateHz.coerceIn(2, 30)).coerceAtLeast(33L)
        val pulseHigh = (System.currentTimeMillis() % periodMs) < (periodMs / 2L)

        var b = rawButtons
        var lt = rawLt
        var rt = rawRt

        for (name in turboSet) {
            val shouldTurbo = if (prefs.turboToggleMode) {
                turboToggledOn.contains(name)
            } else {
                when (name) {
                    "LT" -> lt > 32
                    "RT" -> rt > 32
                    else -> (b and (MacroButtons.BIT_MAP[name] ?: 0)) != 0
                }
            }
            if (!shouldTurbo) continue

            when (name) {
                "LT" -> lt = if (pulseHigh) 255 else 0
                "RT" -> rt = if (pulseHigh) 255 else 0
                else -> {
                    val bit = MacroButtons.BIT_MAP[name] ?: 0
                    b = if (pulseHigh) (b or bit) else (b and bit.inv())
                }
            }
        }
        return Triple(b, lt, rt)
    }

    fun shutdown() {
        running = false
        stopPlayback()
    }
}
