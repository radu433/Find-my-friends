package ro.festmesh.debug

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ro.festmesh.data.Settings
import ro.festmesh.onboarding.Onboarding
import ro.festmesh.onboarding.Step
import ro.festmesh.service.MeshClient

/**
 * Ecran de test pentru A2, doar pentru noi; nu e UI-ul final (acela il fac colegele).
 * Arata starea fiecarui pas si butoanele pasului curent. Cand totul e gata, deschide
 * ecranul de test al ciclurilor BLE (MeshTestActivity).
 */
class OnboardingTestActivity : Activity() {

    private lateinit var checks: TextView
    private lateinit var title: TextView
    private lateinit var why: TextView
    private lateinit var doBtn: Button
    private lateinit var skipBtn: Button
    private var watcher: AutoCloseable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }
        col.addView(TextView(this).apply {
            text = "A2 · test pornire (doar pentru noi)"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
        })
        col.addView(TextView(this).apply {
            text = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
            setTextColor(Color.GRAY)
        })
        checks = TextView(this).apply {
            textSize = 15f
            typeface = Typeface.MONOSPACE
            setPadding(0, pad, 0, pad)
        }
        col.addView(checks)
        title = TextView(this).apply { textSize = 18f; setTypeface(typeface, Typeface.BOLD) }
        col.addView(title)
        why = TextView(this).apply { textSize = 15f; setPadding(0, pad / 2, 0, pad) }
        col.addView(why)
        doBtn = Button(this).apply {
            setOnClickListener {
                val step = currentStep()
                if (step == Step.DONE) startActivity(Intent(this@OnboardingTestActivity, MeshTestActivity::class.java))
                else Onboarding.perform(this@OnboardingTestActivity, step)
            }
        }
        col.addView(doBtn)
        skipBtn = Button(this).apply {
            setOnClickListener { Onboarding.skip(this@OnboardingTestActivity, currentStep()); refresh() }
        }
        col.addView(skipBtn)
        col.addView(Button(this).apply {
            text = "Reset (uită pașii opționali)"
            setOnClickListener { Onboarding.reset(this@OnboardingTestActivity); refresh() }
        })

        setContentView(ScrollView(this).apply { addView(col) })

        // Ca in android-test: daca totul e gata si data trecuta ciclurile mergeau (START fara STOP),
        // deschidem direct ecranul lor. Doar la pornirea aplicatiei, nu si la intoarcerea cu Back.
        if (savedInstanceState == null && currentStep() == Step.DONE && Settings(this).autostart) {
            startActivity(Intent(this, MeshTestActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        watcher = Onboarding.watch(this) { runOnUiThread { refresh() } }
        refresh()
    }

    override fun onPause() {
        watcher?.close()
        watcher = null
        super.onPause()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun currentStep() = Onboarding.nextStep(this)

    /** Pentru testele pe telefon: fiecare schimbare de pas apare si in logcat (tag FestMesh). */
    private var lastLogged = ""

    private fun logStep(step: Step) {
        val s = "onboarding: pas ${step.name}" +
            (if (step != Step.DONE && Onboarding.opensSettings(this, step)) " (buton Deschide Setări)" else "") +
            ", isReady=${Onboarding.isReady(this)}"
        if (s != lastLogged) {
            Log.i(MeshClient.TAG, s)
            lastLogged = s
        }
    }

    private fun refresh() {
        val step = currentStep()
        logStep(step)
        checks.text = Step.entries.filter { it != Step.DONE }.joinToString("\n") { s ->
            val mark = if (Onboarding.isSatisfied(this, s)) "✓" else "✗"
            val kind = if (s.required) "oblig." else "opț.  "
            val here = if (s == step) "  ← acum" else ""
            "$mark $kind ${s.name}$here"
        } + "\n\nisReady() = ${Onboarding.isReady(this)}" +
            "\nopționale lipsă: " + Onboarding.missingOptional(this).joinToString { it.name }.ifEmpty { "—" }

        if (step == Step.DONE) {
            title.text = "GATA → aici pornește ecranul principal"
            why.text = "Toți pașii sunt făcuți. În aplicația finală, de aici pornesc serviciul BLE (R4) și harta."
            doBtn.visibility = View.VISIBLE
            doBtn.text = "Deschide testul BLE (cicluri cu gateway-urile)"
            skipBtn.visibility = View.GONE
            return
        }
        title.text = step.title
        why.text = step.why
        doBtn.visibility = if (step == Step.NO_BLE) View.GONE else View.VISIBLE
        doBtn.text = when {
            Onboarding.opensSettings(this, step) -> "Deschide Setări"
            step == Step.HUAWEI -> "Deschide setările Huawei"
            else -> "Continuă"
        }
        skipBtn.visibility = if (step.required) View.GONE else View.VISIBLE
        skipBtn.text = if (step == Step.HUAWEI) "Am făcut" else "Mai târziu"
    }
}
