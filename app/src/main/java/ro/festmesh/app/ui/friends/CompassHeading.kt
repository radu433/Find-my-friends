package ro.festmesh.app.ui.friends

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Direcția în care e orientat telefonul (partea de sus a ecranului), în grade față de nordul geografic,
 * în sensul acelor de ceas. [wide] = busola e necalibrată, conul se desenează mai larg.
 */
internal data class CompassHeading(val degrees: Float, val wide: Boolean)

private const val SMOOTHING = 0.15f
private const val MIN_CHANGE_DEG = 1.5f

/**
 * Citește senzorul de rotație cât timp composable-ul e pe ecran (doar cu harta deschisă).
 * Null dacă telefonul nu are senzor sau încă nu a venit nicio citire.
 * [lat]/[lon] (dacă sunt știute) corectează declinația magnetică (~6° E în România).
 */
@Composable
internal fun rememberCompassHeading(lat: Double?, lon: Double?): CompassHeading? {
    val context = LocalContext.current
    var heading by remember { mutableStateOf<CompassHeading?>(null) }
    val declination by rememberUpdatedState(
        if (lat != null && lon != null) {
            GeomagneticField(lat.toFloat(), lon.toFloat(), 0f, System.currentTimeMillis()).declination
        } else {
            0f
        },
    )

    DisposableEffect(context) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: manager?.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
        if (manager == null || sensor == null) return@DisposableEffect onDispose {}

        val rotation = FloatArray(9)
        val remapped = FloatArray(9)
        var sinAvg = 0f
        var cosAvg = 0f
        var started = false
        var unreliable = false
        var lastLogMs = 0L

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rotation, event.values)
                val (axisX, axisY) = when (displayRotation(context)) {
                    Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                    Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                    Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                    else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
                }
                SensorManager.remapCoordinateSystem(rotation, axisX, axisY, remapped)
                // remapped duce axele telefonului în (est, nord, sus). Direcția „înainte” = marginea de sus a
                // ecranului (axa Y) când telefonul stă culcat + spatele telefonului (−Z) când e ridicat;
                // suma lor rămâne orizontală la orice înclinare. getOrientation folosea doar Y, iar cu telefonul
                // ridicat Y arată spre cer și azimutul ieșea aleator.
                val east = remapped[1] - remapped[2]
                val north = remapped[4] - remapped[5]
                if (east * east + north * north < 1e-4f) return
                val azimuth = atan2(east, north) // radiani, nord magnetic, sensul acelor de ceas

                // Medie exponențială pe sin/cos, ca trecerea 359° → 0° să nu facă salt.
                if (!started) {
                    sinAvg = sin(azimuth); cosAvg = cos(azimuth); started = true
                } else {
                    sinAvg += SMOOTHING * (sin(azimuth) - sinAvg)
                    cosAvg += SMOOTHING * (cos(azimuth) - cosAvg)
                }
                val degrees = normalize(Math.toDegrees(atan2(sinAvg, cosAvg).toDouble()).toFloat() + declination)
                val now = SystemClock.elapsedRealtime()
                if (now - lastLogMs >= 1000) {
                    lastLogMs = now
                    Log.d("FestMesh", "busola: %.0f° (declinatie %.1f°)%s".format(degrees, declination, if (unreliable) ", necalibrata" else ""))
                }
                val old = heading
                if (old == null || old.wide != unreliable || angleDiff(old.degrees, degrees) >= MIN_CHANGE_DEG) {
                    heading = CompassHeading(degrees, unreliable)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
                unreliable = accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW
            }
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { manager.unregisterListener(listener) }
    }
    return heading
}

@Suppress("DEPRECATION")
private fun displayRotation(context: Context): Int =
    (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.rotation
        ?: Surface.ROTATION_0

private fun normalize(degrees: Float): Float = ((degrees % 360f) + 360f) % 360f

private fun angleDiff(a: Float, b: Float): Float {
    val d = abs(a - b) % 360f
    return if (d > 180f) 360f - d else d
}
