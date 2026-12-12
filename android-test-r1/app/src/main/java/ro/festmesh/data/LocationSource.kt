package ro.festmesh.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import ro.festmesh.protocol.LocationBlob

/**
 * Pozitia telefonului din GPS (sau din retea, cat timp GPS-ul nu are fix).
 * L3 (localizarea in sala din RSSI) se adauga aici ca a doua sursa.
 */
@SuppressLint("MissingPermission")
class LocationSource(context: Context) {

    private val ctx = context.applicationContext
    private val lm = ctx.getSystemService(LocationManager::class.java)

    /** Ultima pozitie buna, sau null daca nu avem inca niciuna. */
    var current: Location? = null
        private set

    // Implementat complet: pe Android < 11 metodele astea nu au implementare implicita.
    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            val old = current
            // GPS-ul castiga; reteaua inlocuieste doar o pozitie din retea sau un GPS mai vechi de 10 s
            if (old == null || l.provider == LocationManager.GPS_PROVIDER ||
                old.provider != LocationManager.GPS_PROVIDER ||
                System.currentTimeMillis() - old.time > 10_000
            ) current = l
        }

        @Deprecated("API < 29")
        override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }

    /** Porneste actualizarile (la 2 s). Se poate chema de mai multe ori. */
    fun start() {
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                if (!lm.isProviderEnabled(p)) continue
                lm.requestLocationUpdates(p, 2000L, 0f, listener, Looper.getMainLooper())
                if (current == null) lm.getLastKnownLocation(p)?.let { current = it }
            } catch (_: Exception) {
            }
        }
    }

    fun stop() {
        try {
            lm.removeUpdates(listener)
        } catch (_: Exception) {
        }
    }

    /**
     * Pozitia trimisa prietenilor: cea reala daca o avem, altfel una simulata, fixa pentru fiecare
     * mid, in raza de ~100 m de centrul Bucurestiului (ca sa mearga testele si fara GPS).
     */
    fun positionFor(mid: Int): Pair<Double, Double> {
        current?.let { return it.latitude to it.longitude }
        val r = java.util.Random(mid.toLong())
        return (FAKE_LAT + (r.nextDouble() - 0.5) * 0.0018) to (FAKE_LON + (r.nextDouble() - 0.5) * 0.0025)
    }

    /**
     * Precizia pozitiei trimise, in metri. null = necunoscuta: nu avem locatie reala (deci trimitem
     * una simulata) sau locatia nu are precizie.
     */
    fun accuracyM(): Int? = current?.takeIf { it.hasAccuracy() }?.let { LocationBlob.accuracyOf(it.accuracy) }

    companion object {
        const val FAKE_LAT = 44.4268
        const val FAKE_LON = 26.1025
    }
}
