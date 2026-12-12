package ro.festmesh.onboarding

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * Pasii de pornire, in ordinea in care sunt ceruti.
 * required = fara el aplicatia nu merge; cei optionali se cer o singura data si pot fi sariti.
 * title / why sunt texte implicite; ecranele finale le pot folosi sau inlocui.
 */
enum class Step(val required: Boolean, val title: String, val why: String) {
    NO_BLE(
        true, "Telefon fără Bluetooth LE",
        "FestMesh are nevoie de Bluetooth Low Energy, pe care acest telefon nu îl are."
    ),
    PERMS(
        true, "Dispozitive din apropiere și locație",
        "Ca să găsim gateway-urile din jur și să-ți calculăm poziția. Locația ta nu trece prin " +
            "internet: ajunge doar la prietenii din grupul tău, prin gateway-urile din sală."
    ),
    NOTIF(
        false, "Notificări",
        "Ca să vezi că FestMesh rulează și să afli când te caută un prieten."
    ),
    BT_ON(
        true, "Pornește Bluetooth",
        "Gateway-urile din sală vorbesc cu telefonul prin Bluetooth."
    ),
    LOC_ON(
        true, "Pornește locația",
        "Android cere locația pornită ca să poată căuta dispozitive Bluetooth, iar afară folosim GPS-ul."
    ),
    BATTERY(
        false, "Lasă FestMesh să ruleze în fundal",
        "Altfel telefonul oprește aplicația când stingi ecranul, iar prietenii nu te mai văd."
    ),
    HUAWEI(
        false, "Încă un pas, doar pe Huawei",
        "Setări → Baterie → Lansare aplicații → FestMesh: oprește „Gestionare automată” și " +
            "bifează toate cele trei opțiuni (lansare automată, lansare secundară, rulare în fundal)."
    ),
    DONE(false, "Gata", "")
}

/**
 * A2: logica de pornire, fara UI.
 *
 * Cum o foloseste un ecran (oricare: View-uri sau Compose):
 *   1. in onResume() si in callback-ul din watch():  val step = Onboarding.nextStep(activity)
 *   2. arata ecranul pentru `step` (step.title, step.why); daca opensSettings(activity, step)
 *      e true, butonul poate spune „Deschide Setări”
 *   3. la apasarea butonului:  Onboarding.perform(activity, step)
 *   4. pasii optionali (step.required == false) pot avea „Mai târziu”:  Onboarding.skip(activity, step)
 *      pentru HUAWEI, butonul „Am făcut” cheama tot skip(): setarea nu se poate verifica din cod
 *   5. cand step == DONE: ecranul principal. Serviciul (R4) verifica Onboarding.isReady(ctx).
 *
 * Nu e nevoie de callback dupa dialoguri: la intoarcere se cheama onResume(), iar nextStep()
 * recalculeaza totul din starea reala a telefonului.
 */
object Onboarding {

    const val REQ_PERMISSIONS = 7001
    const val REQ_SYSTEM_SCREEN = 7002

    private const val PREFS = "onboarding"
    private const val K_PERMS_REQUESTS = "perms_requests"
    private fun kHandled(step: Step) = "handled_${step.name}"

    // ---------------------------------------------------------------- stare

    /** Primul pas care mai trebuie facut, sau DONE. */
    fun nextStep(ctx: Context): Step {
        for (step in Step.entries) {
            if (step == Step.DONE) break
            if (isSatisfied(ctx, step)) continue
            if (!step.required && wasHandled(ctx, step)) continue
            return step
        }
        return Step.DONE
    }

    /** Tot ce e obligatoriu e indeplinit: serviciul BLE poate porni. */
    fun isReady(ctx: Context): Boolean =
        Step.entries.filter { it.required }.all { isSatisfied(ctx, it) }

    /** Pasii optionali sariti sau refuzati; ecranul principal poate arata un avertisment. */
    fun missingOptional(ctx: Context): List<Step> =
        Step.entries.filter { !it.required && it != Step.DONE && !isSatisfied(ctx, it) }

    /** Daca pasul e indeplinit acum, citit din starea reala a telefonului. */
    fun isSatisfied(ctx: Context, step: Step): Boolean = when (step) {
        Step.NO_BLE -> hasBle(ctx)
        Step.PERMS -> missingPermissions(ctx).isEmpty()
        Step.NOTIF -> Build.VERSION.SDK_INT < 33 || granted(ctx, Manifest.permission.POST_NOTIFICATIONS)
        Step.BT_ON -> bluetoothOn(ctx)
        Step.LOC_ON -> locationOn(ctx)
        Step.BATTERY -> batteryExempt(ctx)
        // Nu se poate verifica din cod; conteaza doar confirmarea utilizatorului
        Step.HUAWEI -> !isHuawei() || wasHandled(ctx, Step.HUAWEI)
        Step.DONE -> true
    }

    /** Permisiunile runtime obligatorii pentru versiunea de Android a telefonului. */
    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) else arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )

    fun missingPermissions(ctx: Context): List<String> =
        requiredPermissions().filter { !granted(ctx, it) }

    /**
     * True cand dialogul nu mai poate aparea (refuz definitiv, „Nu mai întreba”):
     * perform() deschide atunci pagina aplicatiei din Setari.
     */
    fun opensSettings(activity: Activity, step: Step): Boolean =
        step == Step.PERMS && permissionsBlocked(activity)

    // ---------------------------------------------------------------- actiuni

    /** Ce face butonul ecranului pentru pasul dat. */
    fun perform(activity: Activity, step: Step) {
        when (step) {
            Step.PERMS ->
                if (permissionsBlocked(activity)) {
                    openFirst(activity, appDetailsIntent(activity))
                } else {
                    val p = prefs(activity)
                    p.edit().putInt(K_PERMS_REQUESTS, p.getInt(K_PERMS_REQUESTS, 0) + 1).apply()
                    // Cerem toata lista: cele deja acordate trec fara dialog, iar pe Android 12+
                    // FINE trebuie cerut impreuna cu COARSE, altfel cererea e ignorata.
                    activity.requestPermissions(requiredPermissions(), REQ_PERMISSIONS)
                }

            Step.NOTIF -> {
                markHandled(activity, Step.NOTIF) // se cere o singura data
                if (Build.VERSION.SDK_INT >= 33) {
                    activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_PERMISSIONS)
                }
            }

            Step.BT_ON -> openFirst(
                activity,
                Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), // dialogul „Pornești Bluetooth?”
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
            )

            Step.LOC_ON -> openFirst(activity, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))

            Step.BATTERY -> {
                markHandled(activity, Step.BATTERY) // se cere o singura data
                openFirst(
                    activity,
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${activity.packageName}"),
                    ),
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                )
            }

            // Deschide ecranul Huawei daca il gasim; confirmarea vine din skip() („Am făcut”)
            Step.HUAWEI -> openFirst(activity, *huaweiIntents().toTypedArray(), appDetailsIntent(activity))

            Step.NO_BLE, Step.DONE -> Unit
        }
    }

    /** „Mai târziu” pentru un pas optional, sau „Am făcut” pentru HUAWEI. */
    fun skip(ctx: Context, step: Step) {
        if (!step.required) markHandled(ctx, step)
    }

    /** Uita ce s-a cerut deja (doar pentru teste). Permisiunile se reseteaza doar prin dezinstalare. */
    fun reset(ctx: Context) {
        prefs(ctx).edit().clear().apply()
    }

    /**
     * Anunta cand se schimba Bluetooth-ul sau locatia (si cand utilizatorul le opreste din bara
     * de sus). Ecranul recalculeaza nextStep(); serviciul (R4) se poate opri. Inchide cu close().
     */
    fun watch(ctx: Context, onChange: () -> Unit): AutoCloseable {
        val app = ctx.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = onChange()
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
            addAction(LocationManager.MODE_CHANGED_ACTION)
        }
        // Sunt broadcast-uri protejate (le poate trimite doar sistemul), deci EXPORTED e sigur
        // si garanteaza ca ajung, indiferent de procesul sistemului care le trimite.
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        else app.registerReceiver(receiver, filter)
        return AutoCloseable { runCatching { app.unregisterReceiver(receiver) } }
    }

    fun isHuawei(): Boolean =
        Build.MANUFACTURER.equals("HUAWEI", ignoreCase = true) ||
            Build.MANUFACTURER.equals("HONOR", ignoreCase = true)

    // ---------------------------------------------------------------- verificari

    private fun granted(ctx: Context, permission: String) =
        ctx.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun adapter(ctx: Context): BluetoothAdapter? =
        ctx.getSystemService(BluetoothManager::class.java)?.adapter

    private fun hasBle(ctx: Context) =
        ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) && adapter(ctx) != null

    private fun bluetoothOn(ctx: Context) = try {
        adapter(ctx)?.isEnabled == true // true doar in starea ON, nu si in TURNING_ON
    } catch (e: SecurityException) {
        false
    }

    private fun locationOn(ctx: Context): Boolean {
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return lm.isLocationEnabled
        @Suppress("DEPRECATION")
        return Settings.Secure.getInt(
            ctx.contentResolver, Settings.Secure.LOCATION_MODE, Settings.Secure.LOCATION_MODE_OFF
        ) != Settings.Secure.LOCATION_MODE_OFF
    }

    private fun batteryExempt(ctx: Context) =
        ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true

    /**
     * Refuz definitiv: am cerut de cel putin 2 ori si Android nu mai vrea sa explice (rationale)
     * pentru nicio permisiune lipsa. Pe Android 11+ al doilea refuz e definitiv automat; pe
     * Android <= 10 e bifa „Nu mai întreba”. Pragul de 2 evita falsul pozitiv de la prima cerere.
     */
    private fun permissionsBlocked(activity: Activity): Boolean {
        val missing = missingPermissions(activity)
        if (missing.isEmpty()) return false
        if (prefs(activity).getInt(K_PERMS_REQUESTS, 0) < 2) return false
        return missing.none { activity.shouldShowRequestPermissionRationale(it) }
    }

    // ---------------------------------------------------------------- utilitare

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun wasHandled(ctx: Context, step: Step) = prefs(ctx).getBoolean(kHandled(step), false)

    private fun markHandled(ctx: Context, step: Step) {
        prefs(ctx).edit().putBoolean(kHandled(step), true).apply()
    }

    /** Porneste primul ecran care exista pe telefon (variantele difera intre producatori). */
    private fun openFirst(activity: Activity, vararg intents: Intent): Boolean {
        for (intent in intents) {
            try {
                activity.startActivityForResult(intent, REQ_SYSTEM_SCREEN)
                return true
            } catch (e: ActivityNotFoundException) {
                // nu exista pe telefonul asta; incercam urmatorul
            } catch (e: SecurityException) {
                // exista, dar nu e deschis aplicatiilor (frecvent la ecranele Huawei)
            }
        }
        return false
    }

    private fun appDetailsIntent(ctx: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))

    /**
     * Ecranul „Lansare aplicații” are alt nume in fiecare versiune EMUI/MagicOS. Numele de mai jos
     * sunt cele folosite de librariile comunitare, deci nu sunt garantate; daca niciunul nu se
     * deschide, cadem pe pagina aplicatiei din Setari, iar textul pasului spune ce sa bifeze.
     */
    private fun huaweiIntents(): List<Intent> = listOf(
        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
        "com.hihonor.systemmanager" to "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
    ).map { (pkg, cls) -> Intent().setComponent(ComponentName(pkg, cls)) }
}
