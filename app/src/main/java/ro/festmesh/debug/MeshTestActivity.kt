package ro.festmesh.debug

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.location.Location
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ro.festmesh.ble.GatewaySelector
import ro.festmesh.data.Friend
import ro.festmesh.protocol.toHex
import ro.festmesh.protocol.toMidHex
import ro.festmesh.service.MeshClient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/**
 * Ecranul de test al ciclurilor BLE, doar pentru noi; acelasi ca in android-test, dar acum
 * doar afiseaza starea din MeshClient si ii trimite comenzile. UI-ul final il fac colegele.
 */
@SuppressLint("SetTextI18n")
class MeshTestActivity : Activity(), MeshClient.Listener {

    private val ui = Handler(Looper.getMainLooper())
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private lateinit var client: MeshClient
    private var shownFriendsVersion = -1

    private lateinit var groupEt: EditText
    private lateinit var intervalEt: EditText
    private lateinit var startBtn: Button
    private lateinit var idTv: TextView
    private lateinit var statusTv: TextView
    private lateinit var statTv: TextView
    private lateinit var gwTv: TextView
    private lateinit var friendsBox: LinearLayout
    private lateinit var logTv: TextView
    private lateinit var logSv: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        client = MeshClient(this)
        buildUi()
        client.listener = this
        client.setIntervalSec(intervalEt.text.toString().toIntOrNull())
        if (client.settings.autostart) startFromFields()
        render()
        ui.post(tick)
    }

    override fun onStart() {
        super.onStart()
        client.onForeground()
    }

    override fun onDestroy() {
        ui.removeCallbacks(tick)
        client.shutdown()
        super.onDestroy()
    }

    private fun startFromFields() =
        client.start(groupEt.text.toString(), intervalEt.text.toString().toIntOrNull())

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(36), dp(12), dp(12))
        }

        fun row(vararg v: View, w: FloatArray? = null) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            v.forEachIndexed { i, x -> addView(x, LinearLayout.LayoutParams(0, WRAP_CONTENT, w?.get(i) ?: 1f)) }
        }

        groupEt = EditText(this).apply {
            hint = "cheie grup (din QR)"
            isSingleLine = true
            setText(client.settings.group)
        }
        startBtn = Button(this).apply {
            text = "START"
            setOnClickListener { if (client.running) client.stop(save = true) else startFromFields() }
        }
        intervalEt = EditText(this).apply {
            hint = "interval s"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(client.settings.intervalSec.toString())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = client.setIntervalSec(s?.toString()?.toIntOrNull())
            })
        }
        val nowBtn = Button(this).apply {
            text = "ACUM"
            setOnClickListener { if (client.running) client.cycleNow() else startFromFields() }
        }
        val clearBtn = Button(this).apply {
            text = "STERGE"
            setOnClickListener { logTv.text = ""; client.resetStats() }
        }
        idTv = TextView(this).apply { textSize = 12f; typeface = Typeface.MONOSPACE }
        statusTv = TextView(this).apply { textSize = 15f; setTypeface(null, Typeface.BOLD) }
        statTv = TextView(this).apply { textSize = 12f; setTextColor(Color.DKGRAY) }
        gwTv = TextView(this).apply { textSize = 11f; typeface = Typeface.MONOSPACE; setTextColor(Color.DKGRAY) }
        friendsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        logTv = TextView(this).apply { textSize = 11f; typeface = Typeface.MONOSPACE }
        logSv = ScrollView(this).apply { addView(logTv) }

        root.addView(row(groupEt, startBtn, w = floatArrayOf(2.2f, 1f)))
        root.addView(row(intervalEt, nowBtn, clearBtn))
        root.addView(idTv)
        root.addView(statusTv)
        root.addView(statTv)
        root.addView(gwTv)
        root.addView(TextView(this).apply { text = "Prieteni:"; setTypeface(null, Typeface.BOLD) })
        root.addView(friendsBox)
        root.addView(logSv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    // ---- MeshClient.Listener

    override fun onLog(line: String) {
        logTv.append("$line\n")
        if (logTv.length() > 30000) logTv.text = logTv.text.subSequence(15000, logTv.length())
        logSv.post { logSv.fullScroll(View.FOCUS_DOWN) }
    }

    override fun onChanged() = render()

    // ---- afisare

    private fun render() {
        startBtn.text = if (client.running) "STOP" else "START"
        idTv.text = "eu (mid): ${client.mid.toMidHex()}   gid: ${client.gid.toHex()}"
        statusTv.text = statusText()
        statTv.text = statsText()
        gwTv.text = gatewaysText()
        if (client.friendsVersion != shownFriendsVersion) {
            shownFriendsVersion = client.friendsVersion
            renderFriends()
        }
    }

    private fun statusText(): String {
        if (!client.running) return "oprit"
        val left = max(0L, (client.nextCycleAt - System.currentTimeMillis()) / 1000)
        val cur = client.currentGateway?.label() ?: "-"
        val fast = if (client.focusActive()) "  FOCUS (4 s)" else ""
        return "${client.phase}   gw curent: $cur" +
            (if (client.phase == "astept") "   urmator in ${left}s" else "") + fast
    }

    private fun statsText(): String {
        val s = client.stats
        // precizia afisata e cea trimisa in blob (rotunjita in sus), nu cea bruta din GPS
        val gps = client.location.current?.let {
            "%.6f, %.6f (±%s m)".format(it.latitude, it.longitude, client.location.accuracyM() ?: "?")
        } ?: "lipsa -> trimit pozitie simulata (±?)"
        return "cicluri ${s.cycles}  ok ${s.ok}  conexiuni esuate ${s.connFail}  timeout ${s.timeout}  " +
            "err1 ${s.err[1]} err2 ${s.err[2]} err3 ${s.err[3]} err4 ${s.err[4]}  " +
            "schimbari gw ${s.switches}  medie ${s.avgMs} ms" +
            "\nGPS: $gps"
    }

    private fun gatewaysText(): String {
        val t = System.currentTimeMillis()
        return client.gateways
            .filter { it.samples.isNotEmpty() && t - it.samples.last().first < 60_000 }
            .sortedByDescending { if (it.score.isNaN()) -999.0 else it.score }
            .joinToString("\n") { g ->
                val med = if (g.win.isEmpty()) "  -" else "%4d".format(GatewaySelector.median(g.win))
                val sc = if (g.score.isNaN()) "    -" else "%5.1f".format(g.score)
                val rate = if (g.rate.isNaN()) 0.0 else g.rate
                "${if (g.addr == client.currentAddr) "*" else " "}${g.label().padEnd(12)} rssi$med n=${g.win.size}" +
                    " rata %.1f/s pwr ${g.txPower} inc ${g.load} scor $sc".format(rate) +
                    (if (g.fails >= 0.5) " esec %.1f".format(g.fails) else "")
            }.ifEmpty { "(niciun gateway vazut)" }
    }

    private fun renderFriends() {
        friendsBox.removeAllViews()
        if (client.friends.isEmpty()) {
            friendsBox.addView(TextView(this).apply { text = "(niciun prieten activ in grup)"; textSize = 12f })
            return
        }
        for (f in client.friends.values) {
            val tv = TextView(this).apply { textSize = 12f; typeface = Typeface.MONOSPACE; text = describe(f) }
            val btn = Button(this).apply {
                text = "FOCUS"
                textSize = 11f
                setOnClickListener { client.focus(f.mid) }
            }
            friendsBox.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(tv, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(btn, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            })
        }
    }

    private fun describe(f: Friend): String {
        val age = f.ageNow()
        val loc = f.location ?: return "${f.mid.toMidHex()}  ${f.blob.size} B: ${f.blob.toHex()}  (acum ${age}s)"
        val acc = loc.accuracyM
        val accTxt = if (acc == null) "±?" else "±$acc m"
        // C2: incertitudinea distantei = precizia mea + a lui
        val dist = client.location.current?.let { me ->
            val r = FloatArray(1)
            Location.distanceBetween(me.latitude, me.longitude, loc.lat, loc.lon, r)
            val myAcc = client.location.accuracyM()
            when {
                acc == null || myAcc == null -> "  %.0f m (±?)".format(r[0])
                r[0] <= myAcc + acc -> "  aproape (sub ~${myAcc + acc} m)"
                else -> "  %.0f m (±%d)".format(r[0], myAcc + acc)
            }
        } ?: ""
        val bad = if (loc.mid != f.mid) "  (mid din date ${loc.mid.toMidHex()}!)" else ""
        return "${f.mid.toMidHex()}  %.6f, %.6f $accTxt  acum ${age}s$dist  ts ${fmt.format(Date(loc.ts * 1000))}$bad"
            .format(loc.lat, loc.lon)
    }

    /** O data pe secunda: numaratoarea pana la urmatorul ciclu si varsta prietenilor. */
    private val tick = object : Runnable {
        override fun run() {
            render()
            val list = client.friends.values.toList()
            for (i in 0 until friendsBox.childCount) {
                val row = friendsBox.getChildAt(i) as? LinearLayout ?: continue
                val tv = row.getChildAt(0) as? TextView ?: continue
                list.getOrNull(i)?.let { tv.text = describe(it) }
            }
            ui.postDelayed(this, 1000)
        }
    }
}
