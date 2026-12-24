package id.smartagro.app

import android.hardware.Sensor as DeviceSensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.*
import kotlinx.coroutines.flow.collectLatest

internal fun sinarLightResponse(tilt: Float, last: Float = 0f) =
    if (abs(tilt - last * 18f) < .5f) last else (tilt / 18f).coerceIn(-1f, 1f)

// A single registration survives overlapping screen transitions. Each surface has its own neutral pose.
private object TiltSensor : SensorEventListener {
    var users = 0
    var degrees by mutableFloatStateOf(Float.NaN)
    private val matrix = FloatArray(9)
    override fun onSensorChanged(event: SensorEvent) {
        val x = if (event.sensor.type == DeviceSensor.TYPE_GRAVITY) event.values[0] / SensorManager.GRAVITY_EARTH
        else {
            SensorManager.getRotationMatrixFromVector(matrix, event.values)
            matrix[6]
        }
        if (users > 0 && x.isFinite()) degrees = Math.toDegrees(asin(x.coerceIn(-1f, 1f)).toDouble()).toFloat()
    }
    override fun onAccuracyChanged(sensor: DeviceSensor?, accuracy: Int) = Unit
}

@Composable internal fun rememberTilt(visible: Boolean, rest: Float = 0f, damped: Boolean = false): FloatState {
    val context = LocalContext.current
    val still = LocalReducedMotion.current
    val tilt = remember(still) { mutableFloatStateOf(rest) }
    if (still || !visible) return tilt
    LifecycleResumeEffect(context) {
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = manager?.getDefaultSensor(DeviceSensor.TYPE_GRAVITY)
            ?: manager?.getDefaultSensor(DeviceSensor.TYPE_ROTATION_VECTOR)
        if (sensor != null && TiltSensor.users++ == 0)
            manager.registerListener(TiltSensor, sensor, SensorManager.SENSOR_DELAY_UI)
        onPauseOrDispose {
            if (sensor != null && --TiltSensor.users == 0) {
                manager.unregisterListener(TiltSensor)
                TiltSensor.degrees = Float.NaN
            }
        }
    }
    LaunchedEffect(tilt) {
        var filtered = tilt.floatValue
        var base = Float.NaN
        var target = 0f
        var previous = 0L
        snapshotFlow { TiltSensor.degrees }.collectLatest { angle ->
            if (angle.isNaN()) {
                base = Float.NaN
                target = 0f
                return@collectLatest
            }
            if (base.isNaN()) base = angle
            target = sinarLightResponse(angle - base, target)
            if (previous == 0L) previous = System.nanoTime()
            while (abs(tilt.floatValue - target) > .001f || abs(filtered - target) > .001f) {
                val now = withFrameNanos { it }
                val dt = (now - previous).coerceIn(0L, 32_000_000L)
                // Two equal low-pass stages give the floating leaf a critically damped response.
                val k = (1 - exp(-dt / 180_000_000.0)).toFloat()
                filtered += (target - filtered) * k
                tilt.floatValue = if (damped) tilt.floatValue + (filtered - tilt.floatValue) * k else filtered
                previous = now
            }
            filtered = target
            tilt.floatValue = target
        }
    }
    return tilt
}
