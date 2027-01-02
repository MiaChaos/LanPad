package dev.openpad.controller

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow

/**
 * Captures physical Android gamepad events (e.g., AYN Odin 3P built-in controls,
 * Bluetooth/USB controllers) and exposes a clean snapshot merged into [PadEngine].
 */
class PhysicalInput(private val prefs: Prefs, private val onChanged: () -> Unit) {
    @Volatile var buttons: Int = 0; private set
    @Volatile var lt: Int = 0; private set
    @Volatile var rt: Int = 0; private set
    @Volatile var lx: Int = 0; private set
    @Volatile var ly: Int = 0; private set
    @Volatile var rx: Int = 0; private set
    @Volatile var ry: Int = 0; private set

    private var hatX = 0f
    private var hatY = 0f
    private var dpadKeyMask = 0

    fun reset() {
        buttons = 0; lt = 0; rt = 0; lx = 0; ly = 0; rx = 0; ry = 0
        hatX = 0f; hatY = 0f; dpadKeyMask = 0
        onChanged()
    }

    private fun isGamepadSource(source: Int): Boolean {
        val gamepad = (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
        val joystick = (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        val dpad = (source and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD
        return gamepad || joystick || dpad
    }

    fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!prefs.physicalGamepad || event.repeatCount > 0) return false
        if (!isGamepadSource(event.source) && !KeyEvent.isGamepadButton(keyCode)) return false
        val bit = keyBit(keyCode)
        if (bit != 0) {
            if (isDpadKey(keyCode)) {
                dpadKeyMask = dpadKeyMask or bit
                rebuildDpad()
            } else {
                buttons = buttons or bit
            }
            onChanged()
            return true
        }
        return when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_L2 -> { lt = 255; onChanged(); true }
            KeyEvent.KEYCODE_BUTTON_R2 -> { rt = 255; onChanged(); true }
            else -> false
        }
    }

    fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (!prefs.physicalGamepad) return false
        if (!isGamepadSource(event.source) && !KeyEvent.isGamepadButton(keyCode)) return false
        val bit = keyBit(keyCode)
        if (bit != 0) {
            if (isDpadKey(keyCode)) {
                dpadKeyMask = dpadKeyMask and bit.inv()
                rebuildDpad()
            } else {
                buttons = buttons and bit.inv()
            }
            onChanged()
            return true
        }
        return when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_L2 -> { lt = 0; onChanged(); true }
            KeyEvent.KEYCODE_BUTTON_R2 -> { rt = 0; onChanged(); true }
            else -> false
        }
    }

    fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!prefs.physicalGamepad) return false
        if ((event.source and InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK &&
            (event.source and InputDevice.SOURCE_GAMEPAD) != InputDevice.SOURCE_GAMEPAD
        ) return false
        if (event.action != MotionEvent.ACTION_MOVE) return false

        val dev = event.device
        val rawLx = centeredAxis(event, dev, MotionEvent.AXIS_X)
        val rawLy = centeredAxis(event, dev, MotionEvent.AXIS_Y)
        val rawRx = centeredAxis(event, dev, MotionEvent.AXIS_Z)
            .let { if (it == 0f) centeredAxis(event, dev, MotionEvent.AXIS_RX) else it }
        val rawRy = centeredAxis(event, dev, MotionEvent.AXIS_RZ)
            .let { if (it == 0f) centeredAxis(event, dev, MotionEvent.AXIS_RY) else it }

        val (slx, sly) = shapeStick(rawLx, rawLy)
        val (srx, sry) = shapeStick(rawRx, rawRy)
        lx = slx; ly = sly; rx = srx; ry = sry

        val lTrig = maxOf(
            event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_BRAKE)
        ).coerceIn(0f, 1f)
        val rTrig = maxOf(
            event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_GAS)
        ).coerceIn(0f, 1f)
        lt = (lTrig * 255f).toInt().coerceIn(0, 255)
        rt = (rTrig * 255f).toInt().coerceIn(0, 255)

        hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        rebuildDpad()

        onChanged()
        return true
    }

    private fun rebuildDpad() {
        var mask = dpadKeyMask
        if (hatX < -0.5f) mask = mask or Btn.LEFT
        if (hatX > 0.5f) mask = mask or Btn.RIGHT
        if (hatY < -0.5f) mask = mask or Btn.UP
        if (hatY > 0.5f) mask = mask or Btn.DOWN
        val nonDpad = buttons and (Btn.UP or Btn.DOWN or Btn.LEFT or Btn.RIGHT).inv()
        buttons = nonDpad or mask
    }

    private fun centeredAxis(event: MotionEvent, dev: InputDevice?, axis: Int): Float {
        val v = event.getAxisValue(axis)
        val flat = dev?.getMotionRange(axis, event.source)?.flat ?: 0.04f
        return if (abs(v) <= flat) 0f else v.coerceIn(-1f, 1f)
    }

    private fun shapeStick(x: Float, y: Float): Pair<Int, Int> {
        val m = hypot(x, y)
        val dz = prefs.physicalDeadzone
        if (m < dz) return 0 to 0
        val k = ((m - dz) / (1f - dz)).coerceIn(0f, 1f).pow(prefs.curve) / m
        return (x * k * 32767f).toInt().coerceIn(-32767, 32767) to
            (-y * k * 32767f).toInt().coerceIn(-32767, 32767)
    }

    private fun isDpadKey(keyCode: Int) = keyCode in setOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT
    )

    private fun keyBit(keyCode: Int): Int {
        val swap = prefs.nintendoSwap
        return when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> if (swap) Btn.B else Btn.A
            KeyEvent.KEYCODE_BUTTON_B -> if (swap) Btn.A else Btn.B
            KeyEvent.KEYCODE_BUTTON_X -> if (swap) Btn.Y else Btn.X
            KeyEvent.KEYCODE_BUTTON_Y -> if (swap) Btn.X else Btn.Y
            KeyEvent.KEYCODE_BUTTON_L1 -> Btn.LB
            KeyEvent.KEYCODE_BUTTON_R1 -> Btn.RB
            KeyEvent.KEYCODE_BUTTON_THUMBL -> Btn.L3
            KeyEvent.KEYCODE_BUTTON_THUMBR -> Btn.R3
            KeyEvent.KEYCODE_BUTTON_START -> Btn.START
            KeyEvent.KEYCODE_BUTTON_SELECT -> Btn.BACK
            KeyEvent.KEYCODE_BUTTON_MODE -> Btn.GUIDE
            KeyEvent.KEYCODE_DPAD_UP -> Btn.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> Btn.DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> Btn.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> Btn.RIGHT
            else -> 0
        }
    }
}
