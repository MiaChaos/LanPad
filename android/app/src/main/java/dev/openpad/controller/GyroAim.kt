package dev.openpad.controller

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow

/**
 * Pro-grade Angular-Velocity Gyro-to-Right-Stick Aiming (JoyShockMapper / Player-Space style).
 * - Uses Sensor.TYPE_GYROSCOPE (rad/s): moving aims the camera, stopping holds steady.
 * - Uses Gravity vector dot-product (worldYaw = ω · ĝ) so horizontal aim turns naturally
 *   around the vertical/Z axis regardless of handheld tilt, without roll contamination.
 * - Live stationary bias calibration + Radial Anti-Deadzone + EMA smoothing + curve.
 */
class GyroAim(
    private val ctx: Context,
    private val prefs: Prefs,
    private val engine: PadEngine,
) : SensorEventListener {
    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private var running = false
    private var sx = 0f
    private var sy = 0f
    private var biasX = 0f
    private var biasY = 0f
    private var gravX = 0f
    private var gravY = -0.7f
    private var gravZ = 0.7f
    var triggerActive by mutableStateOf(false); private set
    private var prevTriggerHeld = false

    fun start() {
        if (running) return
        val gyro = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) ?: return
        running = true
        sx = 0f; sy = 0f
        triggerActive = prefs.gyroAimEnabled && prefs.gyroAimTrigger == "ALWAYS"
        sm.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME)
        val grav = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        grav?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        if (!running) return
        running = false
        sm.unregisterListener(this)
        sx = 0f; sy = 0f
        triggerActive = false; prevTriggerHeld = false
        engine.gyroRx = 0; engine.gyroRy = 0
        engine.refresh()
    }

    fun updateTriggerState(rawButtons: Int, rawLt: Int, rawRt: Int) {
        if (!prefs.gyroAimEnabled) {
            triggerActive = false
            if (engine.gyroRx != 0 || engine.gyroRy != 0) {
                engine.gyroRx = 0; engine.gyroRy = 0
            }
            return
        }
        val held = when (prefs.gyroAimTrigger) {
            "LT" -> rawLt > 32
            "RT" -> rawRt > 32
            "LB" -> (rawButtons and Btn.LB) != 0
            "RB" -> (rawButtons and Btn.RB) != 0
            "L3" -> (rawButtons and Btn.L3) != 0
            "R3" -> (rawButtons and Btn.R3) != 0
            "ALWAYS" -> true
            else -> rawLt > 32
        }
        if (prefs.gyroAimToggleMode && prefs.gyroAimTrigger != "ALWAYS") {
            if (held && !prevTriggerHeld) triggerActive = !triggerActive
            prevTriggerHeld = held
        } else {
            triggerActive = held
        }
        if (!triggerActive && (engine.gyroRx != 0 || engine.gyroRy != 0)) {
            sx = 0f; sy = 0f
            engine.gyroRx = 0; engine.gyroRy = 0
        }
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (e.sensor.type == Sensor.TYPE_GRAVITY || e.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            val ax = e.values[0]; val ay = e.values[1]; val az = e.values[2]
            val m = hypot(hypot(ax, ay), az)
            if (m > 0.1f) {
                gravX += 0.15f * (ax / m - gravX)
                gravY += 0.15f * (ay / m - gravY)
                gravZ += 0.15f * (az / m - gravZ)
            }
            return
        }
        if (e.sensor.type != Sensor.TYPE_GYROSCOPE || !prefs.gyroAimEnabled) return

        @Suppress("DEPRECATION")
        val rot = (ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
        val gx = e.values[0] // device X (portrait right; landscape up/down)
        val gy = e.values[1] // device Y (portrait up; landscape left/right)
        val gz = e.values[2] // device Z (out of screen toward user)

        // Pitch: tilting the top/far edge of the handheld up/down around the screen's horizontal axis.
        val rawPitch = when (rot) {
            Surface.ROTATION_90 -> -gy
            Surface.ROTATION_270 -> gy
            Surface.ROTATION_180 -> -gx
            else -> gx
        }

        // Horizontal turn: World Yaw (ω · ĝ) — pure horizontal turning around gravity, immune to hand roll.
        val rawYaw = -(gx * gravX + gy * gravY + gz * gravZ)

        // Live stationary bias calibration (eliminates MEMS drift when holding still)
        if (abs(rawYaw - biasX) < 0.045f && abs(rawPitch - biasY) < 0.045f) {
            biasX += 0.02f * (rawYaw - biasX)
            biasY += 0.02f * (rawPitch - biasY)
        }

        if (!triggerActive) return

        val calX = rawYaw - biasX
        val calY = rawPitch - biasY

        val alpha = (1f - prefs.gyroAimSmoothing).coerceIn(0.08f, 1f)
        sx += alpha * (calX - sx)
        sy += alpha * (calY - sy)

        val vx = sx * prefs.gyroAimSensX * (if (prefs.gyroAimInvertX) -1f else 1f)
        val vy = sy * prefs.gyroAimSensY * (if (prefs.gyroAimInvertY) -1f else 1f)

        val mag = hypot(vx, vy)
        val dz = prefs.gyroAimDeadzone
        val (rxOut, ryOut) = if (mag <= dz) {
            0 to 0
        } else {
            val norm = ((mag - dz) / 3.2f).coerceIn(0f, 1f)
            val curved = norm.pow(prefs.gyroAimCurve).coerceIn(0f, 1f)
            val antiDz = prefs.gyroAimAntiDeadzone.coerceIn(0f, 0.45f)
            val outMag = (antiDz + curved * (1f - antiDz)).coerceIn(0f, 1f)
            val scale = outMag / mag
            (vx * scale * 32767f).toInt().coerceIn(-32767, 32767) to
                (vy * scale * 32767f).toInt().coerceIn(-32767, 32767)
        }

        if (rxOut != engine.gyroRx || ryOut != engine.gyroRy) {
            engine.gyroRx = rxOut
            engine.gyroRy = ryOut
            engine.refresh()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
