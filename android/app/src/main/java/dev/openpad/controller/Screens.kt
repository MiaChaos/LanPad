package dev.openpad.controller

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.hypot
import kotlin.math.roundToInt

private val Mono = androidx.compose.ui.text.font.FontFamily.Monospace

@Composable
fun OpenPadTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = C.accent, onPrimary = C.bg, background = C.bg, onBackground = C.text,
        surface = C.surface, onSurface = C.text, surfaceVariant = C.raised, onSurfaceVariant = C.muted,
        outline = C.rim, error = C.danger,
    ),
    content = { Surface(Modifier.fillMaxSize(), color = C.bg) { content() } },
)

@Composable
private fun Header(text: String, lang: String, back: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) TextButton(onClick = back) { Text(t(lang, "← 返回", "← Back"), color = C.muted) }
        Text(text, fontSize = 22.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
        trailing()
    }

@Composable
fun ConnectScreen(
    found: List<Found>, conn: Conn, prefs: Prefs,
    onConnect: (String, Int, Int) -> Unit, onScan: () -> Unit,
    onLayouts: () -> Unit, onMacros: () -> Unit, onGyroAim: () -> Unit, onProfiles: () -> Unit, onSettings: () -> Unit,
) {
    var host by remember { mutableStateOf(prefs.host) }
    var pin by remember { mutableStateOf("") }
    var lang by remember { mutableStateOf(prefs.lang) }

    Row(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("LANPAD", fontSize = 40.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp, modifier = Modifier.weight(1f))
                    OutlinedButton(
                        onClick = { lang = if (lang == "zh") "en" else "zh"; prefs.lang = lang },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) { Text(if (lang == "zh") "EN / 中文" else "中文 / EN", fontSize = 12.sp, color = C.accent) }
                }
                Text(t(lang, "區網純手柄連線（支援掌機與手機觸控）", "Handheld & phone controller over LAN."), color = C.muted, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(host, { host = it }, Modifier.weight(1f), singleLine = true, label = { Text(t(lang, "電腦 IP 位址", "PC address")) },
                        placeholder = { Text("192.168.1.5") }, shape = RoundedCornerShape(12.dp))
                    OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, Modifier.width(78.dp), singleLine = true, label = { Text("PIN") },
                        shape = RoundedCornerShape(12.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { val (h, p) = parseHost(host); prefs.host = host; onConnect(h, p, pin.toIntOrNull() ?: 0) },
                        Modifier.weight(1f).height(48.dp), enabled = host.isNotBlank() && conn !is Conn.Connecting, shape = RoundedCornerShape(12.dp),
                    ) { Text(if (conn is Conn.Connecting) t(lang, "連線中…", "Connecting…") else t(lang, "手動連線", "Connect IP"), fontWeight = FontWeight.Bold) }
                    OutlinedButton(onClick = onScan, Modifier.height(48.dp), shape = RoundedCornerShape(12.dp)) {
                        Text(t(lang, "掃碼", "QR"), color = C.muted)
                    }
                }
                if (conn is Conn.Failed) Text(conn.reason, color = C.danger, fontSize = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(onClick = onProfiles) { Text(t(lang, "設定檔", "Profiles"), color = C.accent) }
                TextButton(onClick = onGyroAim) { Text(t(lang, "體感", "Gyro"), color = C.accent) }
                TextButton(onClick = onMacros) { Text(t(lang, "宏", "Macros"), color = C.accent) }
                TextButton(onClick = onLayouts) { Text(t(lang, "佈局", "Layouts"), color = C.muted) }
                TextButton(onClick = onSettings) { Text(t(lang, "設定", "Settings"), color = C.muted) }
            }
        }
        Column(Modifier.weight(1.15f).fillMaxHeight()) {
            Text(t(lang, "區網自動發現 (同 Wi-Fi 免掃碼)", "ON THIS NETWORK (AUTO-DISCOVERY)"), fontSize = 12.sp, letterSpacing = 1.5.sp, color = C.accent, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            if (found.isEmpty()) Text(
                t(
                    lang,
                    "正在搜尋區網內的 LanPad 電腦端…\n請在同一個 Wi-Fi 下的電腦執行 LanPad.exe，找到後直接點擊電腦卡片即可連線。",
                    "Looking for LanPad PC servers…\nRun LanPad.exe on your PC on the same Wi-Fi. Tap any discovered PC here to connect with zero QR scanning.",
                ),
                color = C.muted, fontSize = 14.sp, lineHeight = 20.sp
            )
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(found, key = { it.host }) { f ->
                    Surface(
                        Modifier.fillMaxWidth().clickable {
                            prefs.host = f.host
                            host = f.host
                            onConnect(f.host, f.port, pin.toIntOrNull() ?: 0)
                        },
                        color = C.surface, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, C.rim),
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(f.name, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                Text(f.host, color = C.muted, fontSize = 13.sp, fontFamily = Mono)
                            }
                            Text("${f.players}/${f.max}" + if (f.pin) "  PIN" else "", color = C.accent, fontFamily = Mono, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

fun parseHost(s: String): Pair<String, Int> {
    val t = s.trim().removePrefix("openpad://").substringBefore('?').trimEnd('/')
    val i = t.lastIndexOf(':')
    return if (i > 0) t.substring(0, i) to (t.substring(i + 1).toIntOrNull() ?: Proto.PORT) else t to Proto.PORT
}

@Composable
fun PlayScreen(
    layout: Layout, conn: Conn, engine: PadEngine, prefs: Prefs, layouts: List<Layout>,
    onPick: (String) -> Unit, onSwitchProfile: (String) -> Unit, onProfiles: () -> Unit,
    onEdit: () -> Unit, onMacros: () -> Unit, onGyroAim: () -> Unit, onSettings: () -> Unit, onDisconnect: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var oledBlack by remember(prefs.oledBlackMode) { mutableStateOf(prefs.oledBlackMode) }
    val lang = prefs.lang
    val profiles = remember(menu) { prefs.profiles() }
    val activeProf = prefs.activeProfile
    val scaled = layout.copy(
        els = layout.els.map { it.copy(size = it.size * prefs.scale) } +
            (engine.macro?.toEls()?.map { it.copy(size = it.size * prefs.scale) } ?: emptyList())
    )
    val up = conn as? Conn.Up
    val playingMacro = engine.macro?.playingMacroName

    Box(Modifier.fillMaxSize().background(if (oledBlack) Color.Black else C.bg)) {
        if (!oledBlack) {
            PadCanvas(scaled, prefs, engine)
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    t(
                        lang,
                        "OLED 純黑省電模式\n實體按鍵、體感瞄準與宏皆持續運作中。\n點擊上方太陽/月亮按鈕可切換顯示。",
                        "OLED Black Mode Active\nPhysical buttons, gyro & macros stay live.\nTap the top sun/moon button to toggle.",
                    ),
                    color = Color(0xFF282B33), fontSize = 13.sp,
                )
            }
        }
        Row(
            Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                Surface(
                    Modifier.clickable { menu = true },
                    color = if (oledBlack) Color(0xFF0A0A0A) else C.surface.copy(.9f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, if (up?.stale == true) C.danger else if (oledBlack) Color(0xFF1F222A) else C.rim),
                ) {
                    val label = buildString {
                        append(when {
                            up == null -> t(lang, "連線中…", "Connecting…")
                            up.stale -> t(lang, "重連中…", "Reconnecting…")
                            else -> "P${up.slot + 1} · ${up.rttMs} ms"
                        })
                        if (playingMacro != null) append(" · ▶ $playingMacro")
                        append(" · ⋯")
                    }
                    Text(
                        label, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        fontFamily = Mono, fontSize = 13.sp,
                        color = if (up?.stale == true) C.danger else if (oledBlack) Color(0xFF556070) else C.accent,
                    )
                }
                DropdownMenu(menu, { menu = false }) {
                    profiles.forEach { pr ->
                        DropdownMenuItem(
                            text = { Text((if (pr.name == activeProf) "★ " else "    ") + pr.name, color = if (pr.name == activeProf) C.accent else C.text) },
                            onClick = { menu = false; onSwitchProfile(pr.name) },
                        )
                    }
                    DropdownMenuItem(text = { Text(t(lang, "管理設定檔…", "Manage Profiles…"), color = C.muted) }, onClick = { menu = false; onProfiles() })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text(t(lang, "體感瞄準設定 (右搖桿)", "Gyro Aim Settings")) }, onClick = { menu = false; onGyroAim() })
                    DropdownMenuItem(text = { Text(t(lang, "連發與宏設定", "Turbo & Macros")) }, onClick = { menu = false; onMacros() })
                    HorizontalDivider()
                    layouts.forEach { l ->
                        DropdownMenuItem(
                            text = { Text((if (l.name == layout.name) "● " else "    ") + l.name) },
                            onClick = { menu = false; onPick(l.name) },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text(t(lang, "編輯目前佈局", "Edit this layout")) }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text(t(lang, "一般設定", "Settings")) }, onClick = { menu = false; onSettings() })
                    DropdownMenuItem(text = { Text(t(lang, "中斷連線", "Disconnect"), color = C.danger) }, onClick = { menu = false; onDisconnect() })
                }
            }
            // Quick Sun / Moon button for OLED Black Mode
            Surface(
                Modifier.clickable { oledBlack = !oledBlack; prefs.oledBlackMode = oledBlack },
                color = if (oledBlack) Color(0xFF0A0A0A) else C.surface.copy(.9f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, if (oledBlack) Color(0xFF28303D) else C.rim),
            ) {
                Text(
                    if (oledBlack) "☀" else "🌙",
                    Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    fontSize = 14.sp,
                    color = if (oledBlack) Color(0xFFF5B83D) else C.text,
                )
            }
        }
    }
}

@Composable
fun MacrosScreen(prefs: Prefs, macroEngine: MacroEngine, padEngine: PadEngine, onBack: () -> Unit) {
    val lang = prefs.lang
    var turboBtns by remember { mutableStateOf(prefs.turboButtons) }
    var turboHz by remember { mutableIntStateOf(prefs.turboRateHz) }
    var turboToggle by remember { mutableStateOf(prefs.turboToggleMode) }

    var macroName by remember { mutableStateOf("") }
    var macroLoop by remember { mutableStateOf(false) }
    var editingMacroId by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Header(t(lang, "連發與宏設定", "TURBO & MACROS"), lang, onBack)
        Row(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t(lang, "按鍵連發 (TURBO)", "TURBO (RAPID-FIRE)"), fontSize = 12.sp, letterSpacing = 1.5.sp, color = C.accent, fontWeight = FontWeight.Bold)
                Text(t(lang, "選擇要開啟連發的按鍵。", "Select buttons to rapid-fire when held (or toggled)."), color = C.muted, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t(lang, "連發頻率: $turboHz Hz", "Rate: $turboHz Hz"), Modifier.weight(1f), fontFamily = Mono, color = C.accent)
                    Slider(turboHz.toFloat(), { turboHz = it.toInt(); prefs.turboRateHz = turboHz }, valueRange = 2f..30f, modifier = Modifier.weight(2f))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t(lang, "切換模式", "Toggle Mode"), fontWeight = FontWeight.SemiBold)
                        Text(t(lang, "按一下持續連發，再按一下停止", "Press once to keep firing, press again to stop"), color = C.muted, fontSize = 12.sp)
                    }
                    Switch(turboToggle, { turboToggle = it; prefs.turboToggleMode = it })
                }
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MacroButtons.ALL.forEach { btn ->
                        val on = turboBtns.contains(btn)
                        FilterChip(
                            selected = on,
                            onClick = {
                                turboBtns = if (on) turboBtns - btn else turboBtns + btn
                                prefs.turboButtons = turboBtns
                            },
                            label = { Text(btn, fontFamily = Mono, fontSize = 12.sp) },
                        )
                    }
                }
            }

            Column(Modifier.weight(1.15f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val editingMacro = editingMacroId?.let { id -> macroEngine.macros.firstOrNull { it.id == id } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (editingMacro != null) t(lang, "編輯宏：${editingMacro.name}", "EDIT MACRO: ${editingMacro.name}")
                        else t(lang, "宏錄製與組合鍵觸發", "MACRO RECORDER & COMBOS"),
                        fontSize = 12.sp, letterSpacing = 1.5.sp, color = C.accent, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                    )
                    if (editingMacro != null) {
                        TextButton(onClick = {
                            editingMacroId = null; macroName = ""; macroLoop = false; macroEngine.clearTriggerCapture()
                        }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                            Text(t(lang, "取消編輯", "Cancel edit"), fontSize = 12.sp, color = C.muted)
                        }
                    }
                }
                Surface(color = C.surface, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, if (editingMacro != null) C.accent else C.rim)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(macroName, { macroName = it.take(24) }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text(t(lang, "宏名稱", "Macro name")) }, placeholder = { Text(t(lang, "例如：一鍵閃避連招", "e.g. Dodge Combo")) }, shape = RoundedCornerShape(10.dp))

                        // Step 1: Record Trigger Combo
                        val trigText = if (macroEngine.capturedTrigger.isEmpty()) t(lang, "無 (僅用螢幕按鈕觸發)", "None (on-screen button only)")
                        else macroEngine.capturedTrigger.joinToString(" + ")
                        Text(t(lang, "1. 觸發按鍵組合：$trigText", "1. Trigger combo: $trigText"), color = C.accent, fontSize = 12.sp, fontFamily = Mono)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!macroEngine.recordingTrigger) {
                                OutlinedButton(
                                    onClick = { macroEngine.startTriggerCapture() },
                                    Modifier.weight(1f), shape = RoundedCornerShape(10.dp),
                                    enabled = !macroEngine.recording,
                                ) { Text(t(lang, "● 錄製觸發組合鍵", "● Record Trigger Combo")) }
                                if (macroEngine.capturedTrigger.isNotEmpty()) {
                                    OutlinedButton(onClick = { macroEngine.clearTriggerCapture() }, shape = RoundedCornerShape(10.dp)) {
                                        Text(t(lang, "清除", "Clear"), color = C.muted)
                                    }
                                }
                            } else {
                                Button(
                                    onClick = { macroEngine.stopTriggerCapture() },
                                    Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = C.accent),
                                    shape = RoundedCornerShape(10.dp),
                                ) { Text(t(lang, "✓ 請按掌機按鍵…點此完成", "✓ Press buttons… Tap to finish")) }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(t(lang, "循環播放", "Loop playback"), Modifier.weight(1f), fontSize = 13.sp)
                            Switch(macroLoop, { macroLoop = it })
                        }

                        // Step 2: Record Macro Actions (or save metadata when editing)
                        Text(
                            if (editingMacro != null) t(lang, "2. 儲存設定或重新錄製宏動作：", "2. Save settings or re-record actions:")
                            else t(lang, "2. 錄製具體宏動作：", "2. Record macro actions:"),
                            color = C.muted, fontSize = 12.sp,
                        )
                        if (editingMacro != null && !macroEngine.recording) {
                            Button(
                                onClick = {
                                    macroEngine.saveMacro(
                                        editingMacro.copy(
                                            name = macroName.ifBlank { editingMacro.name },
                                            triggerButtons = macroEngine.capturedTrigger.toList(),
                                            loop = macroLoop,
                                        )
                                    )
                                    editingMacroId = null; macroName = ""; macroLoop = false; macroEngine.clearTriggerCapture()
                                },
                                Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp),
                                enabled = !macroEngine.recordingTrigger,
                            ) { Text(t(lang, "✓ 儲存宏設定 (不重錄動作)", "✓ Save Settings (keep actions)")) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!macroEngine.recording) {
                                OutlinedButton(
                                    onClick = { macroEngine.startRecording() },
                                    Modifier.weight(1f), shape = RoundedCornerShape(10.dp),
                                    enabled = !macroEngine.recordingTrigger,
                                ) { Text(if (editingMacro != null) t(lang, "● 重新錄製宏動作", "● Re-record Actions") else t(lang, "● 開始錄製宏動作", "● Record Macro Actions")) }
                            } else {
                                Button(
                                    onClick = {
                                        macroEngine.stopRecording(macroName, macroEngine.capturedTrigger.toList(), macroLoop, editId = editingMacroId)
                                        macroEngine.clearTriggerCapture()
                                        editingMacroId = null; macroName = ""; macroLoop = false
                                    },
                                    Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = C.danger),
                                    shape = RoundedCornerShape(10.dp),
                                ) { Text(t(lang, "■ 停止並儲存宏", "■ Stop & Save Macro")) }
                                OutlinedButton(onClick = { macroEngine.cancelRecording() }, shape = RoundedCornerShape(10.dp)) {
                                    Text(t(lang, "取消", "Cancel"))
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(t(lang, "已儲存的宏 (${macroEngine.macros.size})", "SAVED MACROS (${macroEngine.macros.size})"), fontSize = 12.sp, color = C.muted, fontWeight = FontWeight.Bold)
                macroEngine.macros.forEach { m ->
                    Surface(color = C.surface, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, if (editingMacroId == m.id) C.accent else C.rim)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(m.name, fontWeight = FontWeight.Bold)
                                val trigStr = if (m.triggerButtons.isEmpty()) t(lang, "僅手動／螢幕按鈕", "On-screen / manual") else m.triggerButtons.joinToString(" + ")
                                Text("$trigStr  ·  ${m.steps.size} steps" + if (m.loop) "  ·  LOOP" else "", color = C.muted, fontSize = 12.sp, fontFamily = Mono)
                            }
                            val playing = macroEngine.playingMacroName == m.name
                            TextButton({ if (playing) macroEngine.stopPlayback() else macroEngine.playMacro(m) }) {
                                Text(if (playing) t(lang, "停止", "Stop") else t(lang, "測試", "Test"), color = C.accent)
                            }
                            TextButton({
                                editingMacroId = m.id
                                macroName = m.name
                                macroLoop = m.loop
                                macroEngine.setCapturedTrigger(m.triggerButtons)
                            }) { Text(t(lang, "設定", "Edit"), color = C.text) }
                            TextButton({
                                if (editingMacroId == m.id) { editingMacroId = null; macroName = ""; macroLoop = false; macroEngine.clearTriggerCapture() }
                                macroEngine.deleteMacro(m.id)
                            }) { Text(t(lang, "刪除", "Delete"), color = C.danger) }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
fun EditorScreen(start: Layout, prefs: Prefs, macroEngine: MacroEngine? = null, onDone: (saved: Layout?) -> Unit) {
    val lang = prefs.lang
    var els by remember { mutableStateOf(start.els + (macroEngine?.toEls() ?: emptyList())) }
    var name by remember { mutableStateOf(if (start.builtin) "My layout" else start.name) }
    var sel by remember { mutableStateOf<String?>(null) }
    val cur = els.firstOrNull { it.id == sel }
    fun edit(f: (El) -> El) { els = els.map { if (it.id == sel) f(it) else it } }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            var drag: String? = null
            detectDragGestures(
                onDragStart = { p ->
                    val w = size.width; val h = size.height
                    drag = els.minByOrNull { hypot(p.x - it.x * w, p.y - it.y * h) / (it.size * h) }?.id.also { sel = it }
                },
                onDrag = { c, d ->
                    c.consume()
                    els = els.map { if (it.id == drag) it.copy(x = (it.x + d.x / size.width).coerceIn(0f, 1f), y = (it.y + d.y / size.height).coerceIn(0f, 1f)) else it }
                },
            )
        }.pointerInput(Unit) {
            detectTapGestures { p ->
                sel = els.minByOrNull { hypot(p.x - it.x * size.width, p.y - it.y * size.height) / (it.size * size.height) }?.id
            }
        }) { PadCanvas(Layout(name, els, style = start.style), prefs, null, selected = sel ?: "") }
        Surface(
            Modifier.align(Alignment.TopCenter).padding(top = 6.dp).widthIn(max = 420.dp).safeDrawingPadding(),
            color = C.surface.copy(.96f), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, C.rim),
        ) {
            Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(name, { name = it.take(24) }, Modifier.weight(1f), singleLine = true, placeholder = { Text(t(lang, "佈局名稱", "Layout name")) }, shape = RoundedCornerShape(12.dp))
                OutlinedButton({ els = (Layout.BUILTIN.firstOrNull { it.name == start.name } ?: Layout.XBOX).els + (macroEngine?.toEls() ?: emptyList()); sel = null }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text(t(lang, "重設", "Reset"), fontSize = 13.sp) }
                OutlinedButton({ onDone(null) }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text(t(lang, "取消", "Cancel"), fontSize = 13.sp) }
                Button({
                    els.filter { it.kind == Kind.MACRO }.forEach { me ->
                        macroEngine?.updateMacroEl(me.id.removePrefix("MACRO:"), me.x, me.y, me.size, me.visible)
                    }
                    val layoutEls = els.filter { it.kind != Kind.MACRO }
                    onDone(Layout(style = start.style, name = name.trim().ifBlank { "My layout" }.let { n -> if (Layout.BUILTIN.any { it.name == n }) "$n copy" else n }, els = layoutEls))
                }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text(t(lang, "儲存", "Save"), fontSize = 13.sp) }
            }
        }
        if (cur == null) {
            Text(t(lang, "拖曳按鍵移動位置，點擊按鍵調整大小。", "Drag a control to move it. Tap one to change its size."), Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), color = C.muted, fontSize = 13.sp)
        } else {
            Surface(
                Modifier.align(if (cur.x < .5f) Alignment.CenterEnd else Alignment.CenterStart).padding(16.dp).width(250.dp).safeDrawingPadding(),
                color = C.surface.copy(.96f), shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, C.rim),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(cur.label ?: cur.id, Modifier.weight(1f), color = C.accent, fontFamily = Mono, fontWeight = FontWeight.Bold)
                        Text("%.0f%%".format(cur.size * 100 / 0.3f), color = C.muted, fontSize = 12.sp, fontFamily = Mono)
                    }
                    Slider(cur.size, { v -> edit { it.copy(size = v) } }, valueRange = .06f..0.6f)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ edit { it.copy(size = (it.size * .88f).coerceAtLeast(.06f)) } }, Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text(t(lang, "縮小", "Smaller"), fontSize = 13.sp) }
                        OutlinedButton({ edit { it.copy(size = (it.size * 1.14f).coerceAtMost(.6f)) } }, Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text(t(lang, "放大", "Bigger"), fontSize = 13.sp) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t(lang, "顯示", "Show"), Modifier.weight(1f)); Switch(cur.visible, { v -> edit { it.copy(visible = v) } })
                    }
                    Button({ sel = null }, Modifier.fillMaxWidth(), contentPadding = PaddingValues(4.dp)) { Text(t(lang, "完成", "Done"), fontSize = 13.sp) }
                }
            }
        }
    }
}

@Composable
fun LayoutsScreen(prefs: Prefs, onBack: () -> Unit, onEdit: (Layout) -> Unit) {
    val lang = prefs.lang
    var tick by remember { mutableIntStateOf(0) }
    val list = remember(tick) { prefs.layouts() }
    val active = remember(tick) { prefs.activeLayout }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Header(t(lang, "觸控佈局", "LAYOUTS"), lang, onBack) { Button({ onEdit(prefs.layout(active).let { Layout("My layout", it.els, style = it.style) }) }) { Text(t(lang, "從目前複製新增", "New from current")) } }
        LazyColumn(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.name }) { l ->
                Surface(Modifier.fillMaxWidth().clickable { prefs.activeLayout = l.name; prefs.padType = if (l.style == "ps") 1 else 0; tick++ }, color = C.surface, shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, if (l.name == active) C.accent else C.rim)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(l.name, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text(if (l.builtin) t(lang, "內建", "Built-in") else t(lang, "自訂", "Custom"), color = C.muted, fontSize = 12.sp)
                        }
                        if (l.name == active) Text(t(lang, "使用中", "ACTIVE"), color = C.accent, fontFamily = Mono, fontSize = 12.sp, modifier = Modifier.padding(end = 8.dp))
                        TextButton({ onEdit(l) }) { Text(if (l.builtin) t(lang, "複製編輯", "Copy & edit") else t(lang, "編輯", "Edit")) }
                        if (!l.builtin) TextButton({ prefs.delete(l.name); if (active == l.name) prefs.activeLayout = "Xbox"; tick++ }) { Text(t(lang, "刪除", "Delete"), color = C.danger) }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(prefs: Prefs, onBack: () -> Unit) {
    var lang by remember { mutableStateOf(prefs.lang) }
    var name by remember { mutableStateOf(prefs.playerName) }
    var haptics by remember { mutableStateOf(prefs.haptics) }; var clicks by remember { mutableStateOf(prefs.clicks) }
    var rumble by remember { mutableStateOf(prefs.rumble) }; var floating by remember { mutableStateOf(prefs.floating) }
    var analog by remember { mutableStateOf(prefs.analogTriggers) }; var gyro by remember { mutableStateOf(prefs.gyro) }
    var gyroInv by remember { mutableStateOf(prefs.gyroInvert) }
    var padType by remember { mutableIntStateOf(prefs.padType) }; var gr by remember { mutableFloatStateOf(prefs.gyroRange) }
    var scale by remember { mutableFloatStateOf(prefs.scale) }
    var dz by remember { mutableFloatStateOf(prefs.deadzone) }; var curve by remember { mutableFloatStateOf(prefs.curve) }; var op by remember { mutableFloatStateOf(prefs.opacity) }

    var physPad by remember { mutableStateOf(prefs.physicalGamepad) }
    var physDz by remember { mutableFloatStateOf(prefs.physicalDeadzone) }
    var nintendoSwap by remember { mutableStateOf(prefs.nintendoSwap) }
    var rumbleBoost by remember { mutableFloatStateOf(prefs.rumbleBoost) }

    @Composable fun sw(t: String, d: String, v: Boolean, f: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(t, fontWeight = FontWeight.SemiBold); Text(d, color = C.muted, fontSize = 12.sp) }; Switch(v, f)
    }
    @Composable fun sl(t: String, v: Float, r: ClosedFloatingPointRange<Float>, f: (Float) -> Unit) = Column(Modifier.padding(vertical = 4.dp)) {
        Row { Text(t, Modifier.weight(1f), fontWeight = FontWeight.SemiBold); Text("%.2f".format(v), color = C.accent, fontFamily = Mono) }; Slider(v, f, valueRange = r)
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Header(t(lang, "設定", "SETTINGS"), lang, onBack) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("zh" to "中文", "en" to "English").forEach { (code, lbl) ->
                    FilterChip(selected = lang == code, onClick = { lang = code; prefs.lang = code }, label = { Text(lbl, fontSize = 12.sp) })
                }
            }
        }
        Row(Modifier.padding(horizontal = 24.dp).verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Column(Modifier.weight(1f)) {
                OutlinedTextField(name, { name = it; prefs.playerName = it }, singleLine = true, label = { Text(t(lang, "玩家名稱", "Player name")) }, shape = RoundedCornerShape(12.dp))
                sw(t(lang, "觸控震動回饋", "Haptic ticks"), t(lang, "每次按下觸控按鍵時短震", "Short buzz on every touch press"), haptics) { haptics = it; prefs.haptics = it }
                sw(t(lang, "按鍵音效", "Click sounds"), t(lang, "按下與放開時的提示音", "Tiny sound on press and release"), clicks) { clicks = it; prefs.clicks = it }
                sw(t(lang, "遊戲震動回傳", "Game rumble"), t(lang, "遊戲震動時同步震動手機/掌機（讓無震動手把也有震感）", "Vibrate phone/handheld on game rumble (adds haptics to any gamepad)"), rumble) { rumble = it; prefs.rumble = it }
                if (rumble) {
                    sl(t(lang, "手機震動增強倍率", "Rumble boost"), rumbleBoost, 0.4f..2.5f) { rumbleBoost = it; prefs.rumbleBoost = it }
                }
                Text(t(lang, "虛擬手柄類型 (下次連線生效)", "Pad type (applies on next connect)"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Xbox 360", "DualShock 4").forEachIndexed { i, lbl ->
                        if (padType == i) Button({ }, shape = RoundedCornerShape(12.dp)) { Text(lbl) }
                        else OutlinedButton({ padType = i; prefs.padType = i }, shape = RoundedCornerShape(12.dp)) { Text(lbl) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(t(lang, "實體掌機輸入 (ODIN / 藍牙手把)", "PHYSICAL HANDHELD (ODIN / CONTROLLER)"), fontSize = 12.sp, letterSpacing = 1.2.sp, color = C.accent, fontWeight = FontWeight.Bold)
                sw(t(lang, "啟用實體手柄透傳", "Physical gamepad input"), t(lang, "直接轉發掌機實體搖桿、扳機與按鍵", "Forward built-in Odin / USB / BT buttons & sticks"), physPad) { physPad = it; prefs.physicalGamepad = it }
                sw(t(lang, "Switch 實體鍵位對調 (A↔B, X↔Y)", "Nintendo Switch button swap"), t(lang, "實體手把 A/B 與 X/Y 互換為 Xbox 位置", "Swap physical A/B and X/Y to match Xbox layout"), nintendoSwap) { nintendoSwap = it; prefs.nintendoSwap = it }
                if (physPad) {
                    sl(t(lang, "實體搖桿死區", "Physical stick deadzone"), physDz, 0f..0.3f) { physDz = it; prefs.physicalDeadzone = it }
                }
            }
            Column(Modifier.weight(1f)) {
                Text(t(lang, "觸控螢幕佈局", "TOUCH SCREEN LAYOUT"), fontSize = 12.sp, letterSpacing = 1.2.sp, color = C.accent, fontWeight = FontWeight.Bold)
                Text(t(lang, "按鍵大小", "Control size"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(t(lang, "小", "Small") to .8f, t(lang, "標準", "Normal") to 1f, t(lang, "大", "Big") to 1.2f).forEach { (lbl, v) ->
                        if (kotlin.math.abs(scale - v) < .01f) Button({ }, shape = RoundedCornerShape(12.dp)) { Text(lbl) }
                        else OutlinedButton({ scale = v; prefs.scale = v }, shape = RoundedCornerShape(12.dp)) { Text(lbl) }
                    }
                }
                sl(t(lang, "縮放倍率", "Size scale"), scale, 0.6f..1.5f) { scale = it; prefs.scale = it }
                sw(t(lang, "觸控類比扳機", "Analog triggers"), t(lang, "點 LT/RT 上方輕按，往下滑加重", "Touch the top of LT/RT lightly, slide down to pull harder"), analog) { analog = it; prefs.analogTriggers = it }
                sw(t(lang, "賽車體感方向盤 (左搖桿)", "Tilt steering"), t(lang, "像方向盤一樣左右傾斜控制左搖桿 X", "Turn the phone like a wheel (steers left stick X)"), gyro) { gyro = it; prefs.gyro = it }
                if (gyro) {
                    sl(t(lang, "滿舵傾斜角度", "Tilt range (degrees for full lock)"), gr, 15f..80f) { gr = it; prefs.gyroRange = it }
                    sw(t(lang, "反轉方向盤", "Invert tilt"), t(lang, "反轉左右轉向", "Flip steering direction"), gyroInv) { gyroInv = it; prefs.gyroInvert = it }
                }
                sw(t(lang, "浮動觸控搖桿", "Floating sticks"), t(lang, "觸碰處即為搖桿中心", "Stick appears where you touch"), floating) { floating = it; prefs.floating = it }
                sl(t(lang, "觸控搖桿死區", "Stick dead zone"), dz, 0f..0.4f) { dz = it; prefs.deadzone = it }
                sl(t(lang, "搖桿反應曲線", "Stick curve (higher = finer aim)"), curve, 0.8f..2.5f) { curve = it; prefs.curve = it }
                sl(t(lang, "觸控介面透明度", "Control opacity"), op, 0.4f..1f) { op = it; prefs.opacity = it }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun GyroAimScreen(
    prefs: Prefs,
    engine: PadEngine,
    gyroAim: GyroAim,
    onToggleEnabled: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val lang = prefs.lang
    var enabled by remember { mutableStateOf(prefs.gyroAimEnabled) }
    var trig by remember { mutableStateOf(prefs.gyroAimTrigger) }
    var toggleMode by remember { mutableStateOf(prefs.gyroAimToggleMode) }
    var sensX by remember { mutableFloatStateOf(prefs.gyroAimSensX) }
    var sensY by remember { mutableFloatStateOf(prefs.gyroAimSensY) }
    var antiDz by remember { mutableFloatStateOf(prefs.gyroAimAntiDeadzone) }
    var smooth by remember { mutableFloatStateOf(prefs.gyroAimSmoothing) }
    var invX by remember { mutableStateOf(prefs.gyroAimInvertX) }
    var invY by remember { mutableStateOf(prefs.gyroAimInvertY) }

    @Composable fun sw(title: String, desc: String, v: Boolean, f: (Boolean) -> Unit) =
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.SemiBold); Text(desc, color = C.muted, fontSize = 12.sp) }
            Switch(v, f)
        }

    @Composable fun sl(title: String, v: Float, r: ClosedFloatingPointRange<Float>, f: (Float) -> Unit) =
        Column(Modifier.padding(vertical = 3.dp)) {
            Row { Text(title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 14.sp); Text("%.2f".format(v), color = C.accent, fontFamily = Mono) }
            Slider(v, f, valueRange = r)
        }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Header(t(lang, "體感瞄準設定 (右搖桿)", "GYRO AIM → RIGHT STICK"), lang, onBack)
        Row(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            // Left: Live Right-Stick Tester + Trigger & Axis controls
            Column(Modifier.weight(0.95f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(color = C.surface, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, C.rim)) {
                    Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val rs = engine.visRs
                        val active = enabled && gyroAim.triggerActive
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(t(lang, "即時右搖桿測試區", "LIVE RIGHT STICK TEST"), color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(
                                if (!enabled) t(lang, "未啟用", "OFF")
                                else if (active) t(lang, "● 體感觸發中", "● ACTIVE")
                                else t(lang, "等待按住 $trig", "HOLD $trig"),
                                color = if (active) C.accent else C.muted,
                                fontFamily = Mono, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            )
                        }
                        Canvas(Modifier.size(168.dp)) {
                            val r = size.minDimension / 2f - 8f
                            val c = Offset(size.width / 2f, size.height / 2f)
                            drawCircle(C.bg, r, c)
                            drawCircle(C.rim, r, c, style = Stroke(3f))
                            if (antiDz > 0f) {
                                drawCircle(C.accent.copy(.22f), r * antiDz.coerceIn(0f, 0.9f), c, style = Stroke(2f))
                            }
                            drawLine(C.rim.copy(.5f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.5f)
                            drawLine(C.rim.copy(.5f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.5f)
                            val dot = c + Offset(rs.x * r, rs.y * r)
                            drawLine(C.accent.copy(.5f), c, dot, 2.5f)
                            drawCircle(if (active) C.accent else C.text, 10f, dot)
                        }
                        Text(
                            "RX: %+.2f   RY: %+.2f".format(rs.x, -rs.y),
                            fontFamily = Mono, fontSize = 12.sp, color = C.muted,
                        )
                    }
                }

                sw(
                    t(lang, "啟用體感轉右搖桿", "Enable Gyro-to-Right-Stick"),
                    t(lang, "所有修改即時生效，可直接在左側測試", "All changes apply live right here"),
                    enabled,
                ) { enabled = it; prefs.gyroAimEnabled = it; onToggleEnabled(it); gyroAim.updateTriggerState(0, 0, 0) }

                Text(t(lang, "觸發按鍵", "Trigger button"), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("LT", "RT", "LB", "RB", "L3", "R3", "ALWAYS").forEach { tr ->
                        FilterChip(selected = trig == tr, onClick = { trig = tr; prefs.gyroAimTrigger = tr; gyroAim.updateTriggerState(0, 0, 0) }, label = { Text(tr, fontFamily = Mono, fontSize = 12.sp) })
                    }
                }
                sw(t(lang, "切換式開關", "Toggle mode"), t(lang, "按一下開/關體感，不用一直按住", "Tap trigger to toggle instead of holding"), toggleMode) {
                    toggleMode = it; prefs.gyroAimToggleMode = it
                }
            }

            // Right: Essential tuning sliders
            Column(Modifier.weight(1.1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sl(t(lang, "水平靈敏度 X", "X Sensitivity"), sensX, 0.2f..5.0f) { sensX = it; prefs.gyroAimSensX = it }
                sl(t(lang, "垂直靈敏度 Y", "Y Sensitivity"), sensY, 0.2f..5.0f) { sensY = it; prefs.gyroAimSensY = it }
                sl(t(lang, "反死區補償 (穿透遊戲死區)", "Anti-deadzone (game stick floor)"), antiDz, 0f..0.4f) { antiDz = it; prefs.gyroAimAntiDeadzone = it }
                sl(t(lang, "平滑度 (0=跟手, 0.9=穩)", "Smoothing (0=raw, 0.9=smooth)"), smooth, 0f..0.9f) { smooth = it; prefs.gyroAimSmoothing = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    FilterChip(selected = invX, onClick = { invX = !invX; prefs.gyroAimInvertX = invX }, label = { Text(t(lang, "反轉水平 X", "Invert X")) })
                    FilterChip(selected = invY, onClick = { invY = !invY; prefs.gyroAimInvertY = invY }, label = { Text(t(lang, "反轉垂直 Y", "Invert Y")) })
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
fun ProfilesScreen(prefs: Prefs, onApplied: () -> Unit, onBack: () -> Unit) {
    val lang = prefs.lang
    var tick by remember { mutableIntStateOf(0) }
    var newName by remember { mutableStateOf("") }
    val list = remember(tick) { prefs.profiles() }
    val active = remember(tick) { prefs.activeProfile }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Header(t(lang, "多組設定檔 (PROFILES)", "PROFILES"), lang, onBack)
        Row(Modifier.padding(horizontal = 24.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                newName, { newName = it.take(24) }, Modifier.weight(1f), singleLine = true,
                label = { Text(t(lang, "新增設定檔名稱 (從目前設定建立)", "New profile name (from current settings)")) },
                placeholder = { Text(t(lang, "例如：FPS 射擊 / RPG 刷寶", "e.g. FPS / Action / RPG")) },
                shape = RoundedCornerShape(12.dp),
            )
            Button(
                onClick = {
                    val n = newName.trim().ifBlank { "Profile ${list.size + 1}" }
                    prefs.saveProfile(prefs.captureProfile(prefs.activeProfile))
                    prefs.saveProfile(prefs.captureProfile(n))
                    prefs.activeProfile = n
                    newName = ""
                    tick++
                },
                Modifier.height(54.dp), shape = RoundedCornerShape(12.dp),
            ) { Text(t(lang, "+ 建立設定檔", "+ Save New")) }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.name }) { pr ->
                val isCur = pr.name == active
                Surface(
                    Modifier.fillMaxWidth().clickable {
                        prefs.switchProfile(pr.name)
                        tick++
                        onApplied()
                    },
                    color = C.surface, shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, if (isCur) C.accent else C.rim),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(pr.name, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            val mode = if (pr.padType == 1) "DS4" else "Xbox"
                            val gyro = if (pr.gyroAimEnabled) " · Gyro(${pr.gyroAimTrigger})" else ""
                            val sw = if (pr.nintendoSwap) " · SwitchSwap" else ""
                            Text("${pr.layoutName} · $mode$gyro$sw", color = C.muted, fontSize = 12.sp, fontFamily = Mono)
                        }
                        if (isCur) Text(t(lang, "使用中", "ACTIVE"), color = C.accent, fontFamily = Mono, fontSize = 12.sp, modifier = Modifier.padding(end = 8.dp))
                        if (list.size > 1) {
                            TextButton({ prefs.deleteProfile(pr.name); tick++; onApplied() }) {
                                Text(t(lang, "刪除", "Delete"), color = C.danger)
                            }
                        }
                    }
                }
            }
        }
    }
}
