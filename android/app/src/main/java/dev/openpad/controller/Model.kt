package dev.openpad.controller

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** One control on the pad. x,y = centre as a fraction of screen width/height; size as a fraction of screen height. */
data class El(val id: String, val x: Float, val y: Float, val size: Float, val visible: Boolean = true, val label: String? = null) {
    val kind get() = when {
        id == "LS" || id == "RS" -> Kind.STICK
        id == "DPAD" -> Kind.DPAD
        id == "LB" || id == "RB" -> Kind.SHOULDER
        id == "LT" || id == "RT" -> Kind.TRIGGER
        id == "TP_L" || id == "TP_R" -> Kind.TOUCHPAD
        id.startsWith("MACRO:") -> Kind.MACRO
        else -> Kind.BUTTON
    }
    /** Width and height in units of `size`. */
    val w get() = if (kind == Kind.SHOULDER || kind == Kind.TRIGGER) 1f else 1f
    val h get() = if (kind == Kind.SHOULDER || kind == Kind.TRIGGER) 0.4f else 1f
}

enum class Kind { STICK, DPAD, BUTTON, SHOULDER, TRIGGER, TOUCHPAD, MACRO }

data class Layout(val name: String, val els: List<El>, val builtin: Boolean = false, val style: String = "xbox") {
    fun toJson() = JSONObject().put("name", name).put("style", style).put("els", JSONArray(els.map {
        JSONObject().put("id", it.id).put("x", it.x.toDouble()).put("y", it.y.toDouble()).put("s", it.size.toDouble()).put("v", it.visible)
    }))

    companion object {
        fun fromJson(j: JSONObject): Layout {
            val a = j.getJSONArray("els")
            return Layout(j.getString("name"), style = j.optString("style", "xbox"), els = (0 until a.length()).map {
                val o = a.getJSONObject(it)
                El(o.getString("id"), o.getDouble("x").toFloat(), o.getDouble("y").toFloat(), o.getDouble("s").toFloat(), o.optBoolean("v", true))
            })
        }

        // Proportions assume a ~2.2:1 phone screen.
        val XBOX = Layout("Xbox", listOf(
            El("LT", .10f, .10f, .30f), El("LB", .10f, .26f, .30f), El("RT", .90f, .10f, .30f), El("RB", .90f, .26f, .30f),
            El("LS", .15f, .56f, .40f), El("DPAD", .34f, .76f, .28f), El("RS", .66f, .74f, .40f),
            El("A", .88f, .72f, .17f), El("B", .935f, .56f, .17f), El("X", .825f, .56f, .17f), El("Y", .88f, .40f, .17f),
            El("BACK", .42f, .40f, .10f), El("START", .58f, .40f, .10f), El("GUIDE", .50f, .24f, .11f),
            El("L3", .30f, .42f, .09f), El("R3", .74f, .50f, .09f),
        ), builtin = true)

        val PS5 = Layout("PS5", listOf(
            El("LT", .10f, .10f, .30f), El("LB", .10f, .26f, .30f), El("RT", .90f, .10f, .30f), El("RB", .90f, .26f, .30f),
            El("DPAD", .16f, .52f, .34f), El("LS", .36f, .74f, .40f), El("RS", .64f, .74f, .40f),
            El("A", .88f, .72f, .17f), El("B", .935f, .56f, .17f), El("X", .825f, .56f, .17f), El("Y", .88f, .40f, .17f),
            El("BACK", .26f, .22f, .10f), El("TP_L", .41f, .22f, .26f), El("TP_R", .59f, .22f, .26f), El("START", .74f, .22f, .10f),
            El("GUIDE", .50f, .46f, .11f),
            El("L3", .27f, .56f, .09f), El("R3", .73f, .56f, .09f),
        ), builtin = true, style = "ps")

        val PS5_PAD = Layout("PS5-實體手柄", listOf(
            El("LT", .10f, .10f, .26f), El("LB", .10f, .22f, .26f), El("RT", .90f, .10f, .26f), El("RB", .90f, .22f, .26f),
            El("BACK", .38f, .20f, .09f), El("GUIDE", .50f, .24f, .11f), El("START", .62f, .20f, .09f),
            El("DPAD", .14f, .38f, .22f), El("LS", .36f, .42f, .24f), El("RS", .64f, .42f, .24f),
            El("A", .87f, .44f, .12f), El("B", .92f, .35f, .12f), El("X", .82f, .35f, .12f), El("Y", .87f, .26f, .12f),
            El("TP_L", .11f, .77f, .42f), El("TP_R", .89f, .77f, .42f),
            El("L3", .43f, .60f, .08f), El("R3", .57f, .60f, .08f),
        ), builtin = true, style = "ps")

        val SWITCH = Layout("Switch", listOf(
            El("LT", .10f, .10f, .30f), El("LB", .10f, .26f, .30f), El("RT", .90f, .10f, .30f), El("RB", .90f, .26f, .30f),
            El("LS", .15f, .56f, .40f), El("DPAD", .34f, .76f, .28f), El("RS", .66f, .74f, .40f),
            El("B", .88f, .72f, .17f), El("A", .935f, .56f, .17f), El("Y", .825f, .56f, .17f), El("X", .88f, .40f, .17f),
            El("BACK", .42f, .40f, .10f), El("START", .58f, .40f, .10f), El("GUIDE", .50f, .24f, .11f),
            El("L3", .30f, .42f, .09f), El("R3", .74f, .50f, .09f),
        ), builtin = true)

        val BUILTIN = listOf(XBOX, PS5, PS5_PAD, SWITCH)
    }
}

class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("openpad", Context.MODE_PRIVATE)
    private val dir = File(ctx.filesDir, "layouts").apply { mkdirs() }

    var haptics get() = p.getBoolean("haptics", true); set(v) = p.edit().putBoolean("haptics", v).apply()
    var clicks get() = p.getBoolean("clicks", true); set(v) = p.edit().putBoolean("clicks", v).apply()
    var rumble get() = p.getBoolean("rumble", true); set(v) = p.edit().putBoolean("rumble", v).apply()
    var analogTriggers get() = p.getBoolean("analog", false); set(v) = p.edit().putBoolean("analog", v).apply()
    var gyro get() = p.getBoolean("gyro", false); set(v) = p.edit().putBoolean("gyro", v).apply()
    var gyroRange get() = p.getFloat("gyroRange", 40f); set(v) = p.edit().putFloat("gyroRange", v).apply()
    var gyroInvert get() = p.getBoolean("gyroInv", false); set(v) = p.edit().putBoolean("gyroInv", v).apply()
    var padType get() = p.getInt("padType", 0); set(v) = p.edit().putInt("padType", v).apply()
    /** Global size of every control on the pad (1 = as designed in the layout). */
    var scale get() = p.getFloat("scale", 1f); set(v) = p.edit().putFloat("scale", v).apply()
    var floating get() = p.getBoolean("floating", false); set(v) = p.edit().putBoolean("floating", v).apply()
    var deadzone get() = p.getFloat("dz", .12f); set(v) = p.edit().putFloat("dz", v).apply()
    /** 1 = linear; >1 = softer near centre (finer aim). */
    var curve get() = p.getFloat("curve", 1.3f); set(v) = p.edit().putFloat("curve", v).apply()
    var opacity get() = p.getFloat("opacity", .92f); set(v) = p.edit().putFloat("opacity", v).apply()
    var playerName: String get() = p.getString("name", null) ?: Build.MODEL; set(v) = p.edit().putString("name", v.take(24)).apply()
    var host: String get() = p.getString("host", "") ?: ""; set(v) = p.edit().putString("host", v).apply()
    var activeLayout: String get() = p.getString("layout", "Xbox") ?: "Xbox"; set(v) = p.edit().putString("layout", v).apply()
    val clientId: Int get() = p.getInt("cid", 0).takeIf { it != 0 } ?: (java.util.Random().nextInt() or 1).also { p.edit().putInt("cid", it).apply() }

    // Physical handheld & OLED battery saver
    var physicalGamepad get() = p.getBoolean("physPad", true); set(v) = p.edit().putBoolean("physPad", v).apply()
    var physicalDeadzone get() = p.getFloat("physDz", 0.06f); set(v) = p.edit().putFloat("physDz", v).apply()
    var nintendoSwap get() = p.getBoolean("nintendoSwap", false); set(v) = p.edit().putBoolean("nintendoSwap", v).apply()
    var oledBlackMode get() = p.getBoolean("oledBlack", false); set(v) = p.edit().putBoolean("oledBlack", v).apply()
    var activeProfile: String get() = p.getString("activeProfile", "Default") ?: "Default"; set(v) = p.edit().putString("activeProfile", v).apply()

    // Button-triggered Gyro-to-Right-Stick aiming
    var gyroAimEnabled get() = p.getBoolean("gyroAim", false); set(v) = p.edit().putBoolean("gyroAim", v).apply()
    var gyroAimTrigger: String get() = p.getString("gyroAimTrig", "LT") ?: "LT"; set(v) = p.edit().putString("gyroAimTrig", v).apply()
    var gyroAimToggleMode get() = p.getBoolean("gyroAimToggle", false); set(v) = p.edit().putBoolean("gyroAimToggle", v).apply()
    var gyroAimSensX get() = p.getFloat("gyroAimSensX", 1.8f); set(v) = p.edit().putFloat("gyroAimSensX", v).apply()
    var gyroAimSensY get() = p.getFloat("gyroAimSensY", 1.5f); set(v) = p.edit().putFloat("gyroAimSensY", v).apply()
    var gyroAimDeadzone get() = p.getFloat("gyroAimDz", 0.04f); set(v) = p.edit().putFloat("gyroAimDz", v).apply()
    var gyroAimSmoothing get() = p.getFloat("gyroAimSmooth", 0.35f); set(v) = p.edit().putFloat("gyroAimSmooth", v).apply()
    var gyroAimCurve get() = p.getFloat("gyroAimCurve", 1.0f); set(v) = p.edit().putFloat("gyroAimCurve", v).apply()
    var gyroAimInvertX get() = p.getBoolean("gyroAimInvX", false); set(v) = p.edit().putBoolean("gyroAimInvX", v).apply()
    var gyroAimInvertY get() = p.getBoolean("gyroAimInvY", false); set(v) = p.edit().putBoolean("gyroAimInvY", v).apply()
    var gyroAimCombineStick get() = p.getBoolean("gyroAimCombine", true); set(v) = p.edit().putBoolean("gyroAimCombine", v).apply()
    var gyroAimAntiDeadzone get() = p.getFloat("gyroAimAntiDz", 0.14f); set(v) = p.edit().putFloat("gyroAimAntiDz", v).apply()
    var gyroAimYawMode get() = p.getInt("gyroAimYawMode", 0); set(v) = p.edit().putInt("gyroAimYawMode", v).apply() // 0=Auto(Yaw+Roll), 1=Yaw only, 2=Roll only

    // Turbo (rapid-fire)
    var turboButtons: Set<String>
        get() = p.getStringSet("turboBtns", emptySet()) ?: emptySet()
        set(v) = p.edit().putStringSet("turboBtns", v.toSet()).apply()
    var turboRateHz get() = p.getInt("turboHz", 12); set(v) = p.edit().putInt("turboHz", v.coerceIn(2, 30)).apply()
    var turboToggleMode get() = p.getBoolean("turboToggle", false); set(v) = p.edit().putBoolean("turboToggle", v).apply()
    var lang: String get() = p.getString("lang", "zh") ?: "zh"; set(v) = p.edit().putString("lang", v).apply()
    var rumbleBoost get() = p.getFloat("rumbleBoost", 1.35f); set(v) = p.edit().putFloat("rumbleBoost", v.coerceIn(0.4f, 2.5f)).apply()

    fun layouts(): List<Layout> = Layout.BUILTIN + (dir.listFiles { f -> f.extension == "json" } ?: emptyArray()).mapNotNull {
        runCatching { Layout.fromJson(JSONObject(it.readText())) }.getOrNull()
    }.sortedBy { it.name.lowercase() }

    fun layout(name: String) = layouts().firstOrNull { it.name == name } ?: Layout.XBOX
    fun save(l: Layout) { File(dir, safe(l.name) + ".json").writeText(l.toJson().toString()) }
    fun delete(name: String) { File(dir, safe(name) + ".json").delete() }
    private fun safe(n: String) = n.replace(Regex("[^A-Za-z0-9 _-]"), "_")

    // Per-game quick profiles
    private val profilesFile = File(ctx.filesDir, "profiles.json")

    fun profiles(): List<PadProfile> {
        val list = if (profilesFile.exists()) {
            runCatching {
                val arr = JSONArray(profilesFile.readText())
                (0 until arr.length()).map { PadProfile.fromJson(arr.getJSONObject(it)) }
            }.getOrDefault(emptyList())
        } else emptyList()
        return if (list.isNotEmpty()) list else listOf(captureProfile("Default")).also { saveProfiles(it) }
    }

    private fun saveProfiles(list: List<PadProfile>) {
        profilesFile.writeText(JSONArray(list.map { it.toJson() }).toString())
    }

    fun captureProfile(name: String): PadProfile = PadProfile(
        name = name,
        layoutName = activeLayout,
        padType = padType,
        nintendoSwap = nintendoSwap,
        oledBlackMode = oledBlackMode,
        gyroAimEnabled = gyroAimEnabled,
        gyroAimTrigger = gyroAimTrigger,
        gyroAimToggleMode = gyroAimToggleMode,
        gyroAimSensX = gyroAimSensX,
        gyroAimSensY = gyroAimSensY,
        gyroAimAntiDeadzone = gyroAimAntiDeadzone,
        gyroAimSmoothing = gyroAimSmoothing,
        gyroAimInvertX = gyroAimInvertX,
        gyroAimInvertY = gyroAimInvertY,
        turboButtons = turboButtons.toList(),
        turboRateHz = turboRateHz,
        turboToggleMode = turboToggleMode,
    )

    fun saveProfile(prof: PadProfile) {
        val list = profiles().toMutableList()
        val idx = list.indexOfFirst { it.name == prof.name }
        if (idx >= 0) list[idx] = prof else list.add(prof)
        saveProfiles(list)
    }

    fun switchProfile(targetName: String) {
        saveProfile(captureProfile(activeProfile))
        val target = profiles().firstOrNull { it.name == targetName } ?: return
        activeProfile = target.name
        activeLayout = target.layoutName
        padType = target.padType
        nintendoSwap = target.nintendoSwap
        oledBlackMode = target.oledBlackMode
        gyroAimEnabled = target.gyroAimEnabled
        gyroAimTrigger = target.gyroAimTrigger
        gyroAimToggleMode = target.gyroAimToggleMode
        gyroAimSensX = target.gyroAimSensX
        gyroAimSensY = target.gyroAimSensY
        gyroAimAntiDeadzone = target.gyroAimAntiDeadzone
        gyroAimSmoothing = target.gyroAimSmoothing
        gyroAimInvertX = target.gyroAimInvertX
        gyroAimInvertY = target.gyroAimInvertY
        turboButtons = target.turboButtons.toSet()
        turboRateHz = target.turboRateHz
        turboToggleMode = target.turboToggleMode
    }

    fun deleteProfile(name: String) {
        val list = profiles().filterNot { it.name == name }
        if (list.isEmpty()) return
        saveProfiles(list)
        if (activeProfile == name) switchProfile(list.first().name)
    }
}

data class PadProfile(
    val name: String,
    val layoutName: String = "Xbox",
    val padType: Int = 0,
    val nintendoSwap: Boolean = false,
    val oledBlackMode: Boolean = false,
    val gyroAimEnabled: Boolean = false,
    val gyroAimTrigger: String = "LT",
    val gyroAimToggleMode: Boolean = false,
    val gyroAimSensX: Float = 1.8f,
    val gyroAimSensY: Float = 1.5f,
    val gyroAimAntiDeadzone: Float = 0.14f,
    val gyroAimSmoothing: Float = 0.35f,
    val gyroAimInvertX: Boolean = false,
    val gyroAimInvertY: Boolean = false,
    val turboButtons: List<String> = emptyList(),
    val turboRateHz: Int = 12,
    val turboToggleMode: Boolean = false,
) {
    fun toJson() = JSONObject()
        .put("name", name)
        .put("layout", layoutName)
        .put("padType", padType)
        .put("nintendoSwap", nintendoSwap)
        .put("oled", oledBlackMode)
        .put("gyroAim", gyroAimEnabled)
        .put("gyroTrig", gyroAimTrigger)
        .put("gyroToggle", gyroAimToggleMode)
        .put("gyroSX", gyroAimSensX.toDouble())
        .put("gyroSY", gyroAimSensY.toDouble())
        .put("gyroADz", gyroAimAntiDeadzone.toDouble())
        .put("gyroSm", gyroAimSmoothing.toDouble())
        .put("gyroIX", gyroAimInvertX)
        .put("gyroIY", gyroAimInvertY)
        .put("turbo", JSONArray(turboButtons))
        .put("turboHz", turboRateHz)
        .put("turboToggle", turboToggleMode)

    companion object {
        fun fromJson(j: JSONObject): PadProfile {
            val tb = j.optJSONArray("turbo") ?: JSONArray()
            return PadProfile(
                name = j.optString("name", "Default"),
                layoutName = j.optString("layout", "Xbox"),
                padType = j.optInt("padType", 0),
                nintendoSwap = j.optBoolean("nintendoSwap", false),
                oledBlackMode = j.optBoolean("oled", false),
                gyroAimEnabled = j.optBoolean("gyroAim", false),
                gyroAimTrigger = j.optString("gyroTrig", "LT"),
                gyroAimToggleMode = j.optBoolean("gyroToggle", false),
                gyroAimSensX = j.optDouble("gyroSX", 1.8).toFloat(),
                gyroAimSensY = j.optDouble("gyroSY", 1.5).toFloat(),
                gyroAimAntiDeadzone = j.optDouble("gyroADz", 0.14).toFloat(),
                gyroAimSmoothing = j.optDouble("gyroSm", 0.35).toFloat(),
                gyroAimInvertX = j.optBoolean("gyroIX", false),
                gyroAimInvertY = j.optBoolean("gyroIY", false),
                turboButtons = (0 until tb.length()).map { tb.getString(it) },
                turboRateHz = j.optInt("turboHz", 12),
                turboToggleMode = j.optBoolean("turboToggle", false),
            )
        }
    }
}

/** Haptic ticks, click sounds, and game-rumble playback on the phone. */
class Feedback(ctx: Context, private val prefs: Prefs) {
    private val vib: Vibrator = if (Build.VERSION.SDK_INT >= 31)
        (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
    else @Suppress("DEPRECATION") ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    private val pool = SoundPool.Builder().setMaxStreams(4)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val down: Int
    private val up: Int
    private val lockSnd: Int
    @Volatile private var rumbling = false

    init {
        fun load(name: String, hz: Double, ms: Int, vol: Double): Int {
            val f = File(ctx.cacheDir, "$name.wav")
            f.writeBytes(wav(hz, ms, vol))
            return pool.load(f.path, 1)
        }
        down = load("down", 1900.0, 28, .5); up = load("up", 1300.0, 20, .3); lockSnd = load("lock", 880.0, 90, .6)
    }

    private fun wav(hz: Double, ms: Int, vol: Double): ByteArray {
        val rate = 22050; val n = rate * ms / 1000
        val b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        b.putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2)
        for (i in 0 until n) b.putShort((sin(2 * PI * hz * i / rate) * exp(-6.0 * i / n) * vol * 32767).toInt().toShort())
        return b.array()
    }

    private fun tick(ms: Long, amp: Int) {
        if (!prefs.haptics || rumbling) return
        vib.vibrate(VibrationEffect.createOneShot(ms, amp))
    }

    fun press() { tick(12, 110); if (prefs.clicks) pool.play(down, 1f, 1f, 1, 0, 1f) }
    fun release() { if (prefs.clicks) pool.play(up, .6f, .6f, 1, 0, 1f) }
    fun lock() { tick(35, 255); if (prefs.clicks) pool.play(lockSnd, 1f, 1f, 1, 0, 1f) }

    /** Game rumble from the PC (vibrates phone/handheld so even vibration-less controllers get haptics). */
    fun rumble(large: Int, small: Int) {
        if (!prefs.rumble) return
        if (large == 0 && small == 0) { rumbling = false; vib.cancel(); return }
        rumbling = true
        val amp = ((large * 0.75 + small * 0.5) * prefs.rumbleBoost).toInt().coerceIn(1, 255)
        vib.vibrate(VibrationEffect.createOneShot(700, amp)) // server repeats every 250 ms; 700 ms covers a lost packet
    }

    fun stop() { rumbling = false; vib.cancel() }
    fun release2() { pool.release() }
}
