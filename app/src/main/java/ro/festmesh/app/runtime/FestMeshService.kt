package ro.festmesh.app.runtime

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import ro.festmesh.app.service.ServiceNotification

/**
 * Etapa B: serviciul din prim-plan care tine ciclul (MeshEngine) pornit cu ecranul stins sau aplicatia inchisa.
 * Tipuri connectedDevice + location (Android 14+), notificare permanenta cu buton STOP.
 * Pornit doar cu aplicatia deschisa (din ecranul de prieteni): fara ACCESS_BACKGROUND_LOCATION.
 */
class FestMeshService : Service() {

    companion object {
        private const val TAG = MeshEngine.TAG
        private const val ACTION_START = "ro.festmesh.app.action.START"
        private const val ACTION_STOP = "ro.festmesh.app.action.STOP"
        private const val CHANNEL_ID = "festmesh_link"
        private const val NOTIFICATION_ID = 1001

        /** Serviciul ruleaza acum in prim-plan. */
        @Volatile
        var isForeground = false
            private set

        /**
         * Porneste ciclul ca serviciu din prim-plan. false = n-a mers (lipsesc permisiunile, sau Android nu lasa
         * pornirea din fundal); atunci ciclul merge doar cat e deschisa aplicatia, ca in etapa A.
         */
        fun start(context: Context): Boolean {
            val app = context.applicationContext
            val engine = MeshRuntime.engine(app)
            if (!canRunInForeground(app)) {
                Log.i(TAG, "serviciu: lipsesc permisiunile, ciclul merge doar cu aplicatia deschisa")
                engine.start()
                return false
            }
            val intent = Intent(app, FestMeshService::class.java).setAction(ACTION_START)
            return try {
                if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(intent) else app.startService(intent)
                true
            } catch (e: Exception) {
                // ex. ForegroundServiceStartNotAllowedException: pornire din fundal pe Android 12+
                Log.w(TAG, "serviciul nu a pornit: ${e.message}")
                engine.start()
                false
            }
        }

        /** Oprire curata: ciclul (scanare, conexiune, locatie), notificarea si serviciul. */
        fun stop(context: Context) {
            val app = context.applicationContext
            MeshRuntime.engine(app).stop()
            app.stopService(Intent(app, FestMeshService::class.java))
        }

        /**
         * Pe Android 14+ tipurile location + connectedDevice cer permisiunile deja acordate la pornire;
         * altfel startForeground arunca SecurityException.
         */
        fun canRunInForeground(context: Context): Boolean =
            MeshEngine.requiredPermissions()
                .filter { it != Manifest.permission.ACCESS_COARSE_LOCATION }
                .all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    private val engine by lazy { MeshRuntime.engine(this) }
    private var scope: CoroutineScope? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Log.i(TAG, "serviciu: STOP din notificare")
            engine.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!goForeground()) {
            // fara prim-plan nu ramanem serviciu; ciclul merge doar cu aplicatia deschisa
            stopSelf()
            engine.start()
            return START_NOT_STICKY
        }
        engine.start()
        observe()
        return START_NOT_STICKY   // fara repornire automata din fundal (ar cere locatie in fundal)
    }

    override fun onDestroy() {
        scope?.cancel()
        scope = null
        if (isForeground) {
            isForeground = false
            engine.stop()
            Log.i(TAG, "serviciu oprit")
        }
        super.onDestroy()
    }

    private fun goForeground(): Boolean {
        createChannel()
        val c = ServiceNotification.content(engine.status.value, engine.members.value.size)
        val n = build(c)
        val attempts = if (Build.VERSION.SDK_INT >= 29) listOf(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,   // daca sistemul refuza locatia
        ) else listOf(0)
        for (type in attempts) {
            try {
                if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, n, type)
                else startForeground(NOTIFICATION_ID, n)
                isForeground = true
                Log.i(TAG, "serviciu pornit in prim-plan (tip $type)")
                return true
            } catch (e: Exception) {
                Log.w(TAG, "startForeground (tip $type) a esuat: ${e.message}")
            }
        }
        return false
    }

    /** Notificarea se actualizeaza doar cand se schimba ceva vizibil (vezi ServiceNotification). */
    private fun observe() {
        if (scope != null) return
        scope = MainScope().also { s ->
            s.launch {
                combine(engine.status, engine.members) { st, m -> ServiceNotification.content(st, m.size) }
                    .distinctUntilChanged()
                    .collect { c ->
                        try {
                            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, build(c))
                        } catch (_: Exception) {
                            // fara POST_NOTIFICATIONS (Android 13+) notificarea nu se vede; serviciul merge oricum
                        }
                    }
            }
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val ch = NotificationChannel(CHANNEL_ID, "FestMesh – legatura cu gateway-urile", NotificationManager.IMPORTANCE_LOW)
        ch.description = "Arata ca FestMesh trimite locatia si primeste prietenii, si permite oprirea"
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun build(c: ServiceNotification.Content): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = packageManager.getLaunchIntentForPackage(packageName)
            ?.let { PendingIntent.getActivity(this, 0, it, flags) }
        val stop = PendingIntent.getService(
            this, 1, Intent(this, FestMeshService::class.java).setAction(ACTION_STOP), flags)
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
        else @Suppress("DEPRECATION") Notification.Builder(this)
        b.setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(c.title)
            .setContentText(c.text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), "STOP", stop,
                ).build()
            )
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        return b.build()
    }
}
