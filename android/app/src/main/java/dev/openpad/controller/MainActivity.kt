package dev.openpad.controller

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private enum class Screen { CONNECT, PLAY, LAYOUTS, EDITOR, SETTINGS, MACROS, GYRO_AIM, PROFILES }

class MainActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    private lateinit var fb: Feedback
    private lateinit var client: PadClient
    private var wifiLock: WifiManager.WifiLock? = null
    private var tilt: Tilt? = null
    private var gyroAim: GyroAim? = null
    private var physical: PhysicalInput? = null
    private var macroEngine: MacroEngine? = null
    private var activeEngine: PadEngine? = null
    private var allowPhysicalInput = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = Prefs(this); fb = Feedback(this, prefs)
        client = PadClient(this, prefs.clientId, prefs.playerName).also { it.onRumble = fb::rumble }
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiLock = wm.createWifiLock(
            if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            else @Suppress("DEPRECATION") WifiManager.WIFI_MODE_FULL_HIGH_PERF,
            "lanpad"
        )

        setContent {
            OpenPadTheme {
                var screen by remember { mutableStateOf(Screen.CONNECT) }
                var found by remember { mutableStateOf(listOf<Found>()) }
                var editing by remember { mutableStateOf<Layout?>(null) }
                var layoutName by remember { mutableStateOf(prefs.activeLayout) }
                var settingsFrom by remember { mutableStateOf(Screen.CONNECT) }
                var macrosFrom by remember { mutableStateOf(Screen.CONNECT) }
                var gyroFrom by remember { mutableStateOf(Screen.CONNECT) }
                var profilesFrom by remember { mutableStateOf(Screen.CONNECT) }
                val conn by client.conn.collectAsState()

                val engine = remember {
                    PadEngine(prefs, fb) { client.update(it) }.also { eng ->
                        val mac = MacroEngine(this@MainActivity, prefs) { eng.refresh() }
                        val ph = PhysicalInput(prefs) { eng.refresh() }
                        val ga = GyroAim(this@MainActivity, prefs, eng)
                        eng.macro = mac
                        eng.physical = ph
                        eng.gyroAim = ga
                        macroEngine = mac
                        physical = ph
                        gyroAim = ga
                        activeEngine = eng
                    }
                }

                LaunchedEffect(screen) {
                    allowPhysicalInput = (screen == Screen.PLAY || screen == Screen.MACROS || screen == Screen.GYRO_AIM)
                }

                // Follow the connection: Up -> play, dropped -> back to connect.
                LaunchedEffect(conn) {
                    if (conn is Conn.Up && screen == Screen.CONNECT) screen = Screen.PLAY
                    if ((conn is Conn.Failed || conn is Conn.Idle) && screen == Screen.PLAY) {
                        engine.releaseAll(); fb.stop(); screen = Screen.CONNECT
                    }
                    if (conn is Conn.Up) {
                        if (wifiLock?.isHeld == false) wifiLock?.acquire()
                    } else if (wifiLock?.isHeld == true) wifiLock?.release()
                }
                LaunchedEffect(screen) {
                    val bars = WindowInsetsControllerCompat(window, window.decorView)
                    if (screen == Screen.PLAY || screen == Screen.EDITOR) {
                        bars.hide(WindowInsetsCompat.Type.systemBars())
                        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    } else bars.show(WindowInsetsCompat.Type.systemBars())
                }
                LaunchedEffect(screen) {
                    while (screen == Screen.CONNECT && isActive) {
                        found = withContext(Dispatchers.IO) { discover(this@MainActivity) }
                        delay(1500)
                    }
                }
                var lastHost by remember { mutableStateOf("") }
                var lastPort by remember { mutableIntStateOf(Proto.PORT) }
                var lastPin by remember { mutableIntStateOf(0) }
                fun go(h: String, p: Int, pin: Int) {
                    lastHost = h; lastPort = p; lastPin = pin
                    client.padType = prefs.padType
                    client.connect(h, p, pin)
                }
                fun syncPadType() {
                    if (conn is Conn.Up && lastHost.isNotBlank() && client.padType != prefs.padType) {
                        go(lastHost, lastPort, lastPin)
                    }
                }

                // Tilt steering & Gyro Aim follow connection + play/gyro-test screen + settings.
                val up = conn is Conn.Up
                var gyroEnabledLive by remember { mutableStateOf(prefs.gyroAimEnabled) }
                LaunchedEffect(up, screen, prefs.gyro, gyroEnabledLive) {
                    val t = tilt ?: Tilt(this@MainActivity, prefs, engine).also { tilt = it }
                    if (up && prefs.gyro && screen == Screen.PLAY) t.start() else t.stop()
                    val ga = gyroAim
                    if (gyroEnabledLive && ((up && screen == Screen.PLAY) || screen == Screen.GYRO_AIM)) ga?.start() else ga?.stop()
                }

                fun applyActiveProfile() {
                    layoutName = prefs.activeLayout
                    gyroEnabledLive = prefs.gyroAimEnabled
                    gyroAim?.updateTriggerState(0, 0, 0)
                    syncPadType()
                    engine.refresh()
                }

                BackHandler(screen != Screen.CONNECT && screen != Screen.PLAY) {
                    screen = when (screen) {
                        Screen.SETTINGS -> settingsFrom
                        Screen.MACROS -> macrosFrom
                        Screen.GYRO_AIM -> gyroFrom
                        Screen.PROFILES -> profilesFrom
                        Screen.EDITOR -> Screen.LAYOUTS
                        else -> Screen.CONNECT
                    }
                }
                BackHandler(screen == Screen.PLAY) { /* back must not drop you out of a match; use the menu */ }

                when (screen) {
                    Screen.CONNECT -> ConnectScreen(
                        found, conn, prefs, ::go,
                        onScan = {
                            runCatching {
                                GmsBarcodeScanning.getClient(this@MainActivity).startScan().addOnSuccessListener { b ->
                                    val raw = b.rawValue ?: return@addOnSuccessListener
                                    if (!raw.startsWith("openpad://")) return@addOnSuccessListener
                                    val (h, p) = parseHost(raw)
                                    go(h, p, raw.substringAfter("pin=", "").takeWhile { it.isDigit() }.toIntOrNull() ?: 0)
                                }
                            }
                        },
                        onLayouts = { screen = Screen.LAYOUTS },
                        onMacros = { macrosFrom = Screen.CONNECT; screen = Screen.MACROS },
                        onGyroAim = { gyroFrom = Screen.CONNECT; screen = Screen.GYRO_AIM },
                        onProfiles = { profilesFrom = Screen.CONNECT; screen = Screen.PROFILES },
                        onSettings = { settingsFrom = Screen.CONNECT; screen = Screen.SETTINGS },
                    )
                    Screen.PLAY -> PlayScreen(
                        prefs.layout(layoutName), conn, engine, prefs, prefs.layouts(),
                        onPick = { picked ->
                            prefs.activeLayout = picked; layoutName = picked
                            val l = prefs.layout(picked)
                            val targetPad = if (l.style == "ps") 1 else 0
                            if (prefs.padType != targetPad) {
                                prefs.padType = targetPad
                                syncPadType()
                            }
                        },
                        onSwitchProfile = { profName ->
                            prefs.switchProfile(profName)
                            applyActiveProfile()
                        },
                        onProfiles = { profilesFrom = Screen.PLAY; screen = Screen.PROFILES },
                        onEdit = { editing = prefs.layout(layoutName); screen = Screen.EDITOR },
                        onMacros = { macrosFrom = Screen.PLAY; screen = Screen.MACROS },
                        onGyroAim = { gyroFrom = Screen.PLAY; screen = Screen.GYRO_AIM },
                        onSettings = { settingsFrom = Screen.PLAY; screen = Screen.SETTINGS },
                        onDisconnect = { client.close() },
                    )
                    Screen.LAYOUTS -> LayoutsScreen(prefs, onBack = { layoutName = prefs.activeLayout; screen = Screen.CONNECT }) {
                        editing = it; screen = Screen.EDITOR
                    }
                    Screen.EDITOR -> EditorScreen(editing ?: Layout.XBOX, prefs, macroEngine) { saved ->
                        if (saved != null) { prefs.save(saved); prefs.activeLayout = saved.name; layoutName = saved.name }
                        screen = if (conn is Conn.Up) Screen.PLAY else Screen.LAYOUTS
                    }
                    Screen.SETTINGS -> SettingsScreen(prefs) { syncPadType(); screen = settingsFrom }
                    Screen.MACROS -> MacrosScreen(prefs, macroEngine!!, engine) { screen = macrosFrom }
                    Screen.GYRO_AIM -> GyroAimScreen(prefs, engine, gyroAim!!, onToggleEnabled = { gyroEnabledLive = it }) { screen = gyroFrom }
                    Screen.PROFILES -> ProfilesScreen(prefs, onApplied = { applyActiveProfile() }) { screen = profilesFrom }
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (allowPhysicalInput && physical?.onKeyDown(keyCode, event) == true) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (allowPhysicalInput && physical?.onKeyUp(keyCode, event) == true) return true
        return super.onKeyUp(keyCode, event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (allowPhysicalInput && physical?.onGenericMotionEvent(event) == true) return true
        return super.onGenericMotionEvent(event)
    }

    override fun onDestroy() {
        tilt?.stop()
        gyroAim?.stop()
        macroEngine?.shutdown()
        client.close(); fb.stop(); fb.release2()
        if (wifiLock?.isHeld == true) wifiLock?.release()
        super.onDestroy()
    }
}
