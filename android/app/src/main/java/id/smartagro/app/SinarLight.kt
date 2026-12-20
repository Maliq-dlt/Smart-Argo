package id.smartagro.app

import android.hardware.Sensor as DeviceSensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.*
import kotlinx.coroutines.flow.collectLatest

// Normalised x, y and distance from the centre.
internal fun sinarSeeds(): FloatArray {
    val seeds = FloatArray(150 * 3)
    for (n in 0 until 150) {
        val angle = Math.toRadians(n * 137.508)
        val radius = sqrt(n / 149.0)
        seeds[3 * n] = (cos(angle) * radius).toFloat()
        seeds[3 * n + 1] = (sin(angle) * radius).toFloat()
        seeds[3 * n + 2] = radius.toFloat()
    }
    return seeds
}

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

// Draw from the header into the panel's clipped padding. Leave both text blocks clear.
@Composable internal fun Modifier.sinarLight(titleWidth: IntState, balance: State<IntSize>, light: FloatState, wave: () -> Float): Modifier {
    val still = LocalReducedMotion.current
    val coin = if (largeText()) 56.dp else 72.dp
    val seeds = remember { sinarSeeds() }
    val ink = palette.sun
    return drawBehind {
        val radius = 170.dp.toPx()
        val cx = size.width - 48.dp.toPx()
        val cy = 46.dp.toPx()
        val center = light.floatValue
        val travel = if (still) 1f else wave()
        val titleEnd = coin.toPx() + titleWidth.intValue
        val balanceTop = size.height + 14.dp.toPx()
        val balanceEnd = balance.value.width
        val limit = balanceTop + balance.value.height
        val feather = 18.dp.toPx()
        val margin = 4.dp.toPx()
        for (i in seeds.indices step 3) {
            val dx = seeds[i]
            val r = seeds[i + 2]
            val x = cx + dx * radius
            val y = cy + seeds[i + 1] * radius
            val titleGap = max(x - titleEnd, y - size.height)
            val balanceGap = max(x - balanceEnd, balanceTop - y)
            val gap = min(min(titleGap, balanceGap), limit - y) - margin
            if (gap <= 0f) continue
            val d = dx - center
            val band = exp(-d * d / .23f)
            val front = ((travel * 1.5f - .25f - r) * 4f).coerceIn(-1f, 1f)
            val glow = 1f - (1f - band) * front * front
            val alpha = (.07f + .35f * glow) * (gap / feather).coerceAtMost(1f)
            drawCircle(ink, (1.5f + 1.5f * r).dp.toPx(), Offset(x, y), alpha = alpha)
        }
    }
}
