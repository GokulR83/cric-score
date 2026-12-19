package com.gokul.cricketwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CricketWidgetConfigureActivity : ComponentActivity() {
    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val dp = resources.displayMetrics.density
        val pad = (20 * dp).toInt()

        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        scroll.addView(root)

        val title = TextView(this).apply {
            text = "Widget Setup"
            textSize = 22f
        }
        root.addView(title)

        val workerInput = EditText(this).apply {
            hint = "Worker URL (https://...workers.dev)"
            setText(ScoreConfig.getWorkerUrl(this@CricketWidgetConfigureActivity))
        }
        root.addView(workerInput)

        val sampleToggle = CheckBox(this).apply {
            text = "Use sample data (offline demo)"
            isChecked = ScoreConfig.isSampleMode(this@CricketWidgetConfigureActivity)
        }
        root.addView(sampleToggle)

        val teamInput = EditText(this).apply {
            hint = "Favorite team code (e.g. IND, AUS, CSK, MI)"
            setText("IND")
        }

        val statusLabel = TextView(this).apply {
            text = "Loading live matches..."
            setPadding(0, (12 * dp).toInt(), 0, (6 * dp).toInt())
        }
        root.addView(statusLabel)

        val radioGroup = RadioGroup(this)
        val rbTeam = RadioButton(this).apply {
            id = View.generateViewId()
            text = "Follow favorite team"
            isChecked = true
        }
        radioGroup.addView(rbTeam)
        root.addView(radioGroup)
        root.addView(teamInput)

        val matchIdByRadioId = mutableMapOf<Int, String>()

        fun loadMatches() {
            val url = workerInput.text.toString().trim().trimEnd('/')
            if (url.isBlank() || sampleToggle.isChecked) {
                statusLabel.text = if (sampleToggle.isChecked) {
                    "Sample data mode enabled."
                } else {
                    "Enter your Cloudflare Worker URL to load live matches."
                }
                return
            }
            statusLabel.text = "Loading live matches..."
            lifecycleScope.launch {
                try {
                    val matches = withContext(Dispatchers.IO) {
                        ScoreApiClient.fetchMatches(url)
                    }
                    if (matches.isEmpty()) {
                        statusLabel.text = "No current matches found. You can still follow a team."
                    } else {
                        statusLabel.text = "Select a match or follow your favorite team:"
                        matches.take(15).forEach { m ->
                            val rb = RadioButton(this@CricketWidgetConfigureActivity).apply {
                                id = View.generateViewId()
                                val tag = if (m.live) "[LIVE] " else ""
                                text = "$tag${m.bat} vs ${m.bow} — ${m.name}"
                            }
                            matchIdByRadioId[rb.id] = m.id
                            radioGroup.addView(rb)
                        }
                    }
                } catch (e: Exception) {
                    statusLabel.text = "Could not load matches (${e.message})."
                }
            }
        }

        val reloadBtn = Button(this).apply {
            text = "Reload Matches"
            setOnClickListener { loadMatches() }
        }
        root.addView(reloadBtn)

        val saveBtn = Button(this).apply {
            text = "Save Widget"
            setOnClickListener {
                val url = workerInput.text.toString().trim().trimEnd('/')
                ScoreConfig.setWorkerUrl(this@CricketWidgetConfigureActivity, url)
                ScoreConfig.setSampleMode(this@CricketWidgetConfigureActivity, sampleToggle.isChecked)

                val checkedId = radioGroup.checkedRadioButtonId
                val selectedMatchId = matchIdByRadioId[checkedId]
                val teamCode = teamInput.text.toString().trim().uppercase().ifBlank { "IND" }
                val mode = when {
                    sampleToggle.isChecked -> "sample"
                    selectedMatchId != null -> "match"
                    else -> "team"
                }

                lifecycleScope.launch {
                    val glanceId = GlanceAppWidgetManager(this@CricketWidgetConfigureActivity)
                        .getGlanceIdBy(appWidgetId)
                    updateAppWidgetState(this@CricketWidgetConfigureActivity, glanceId) { prefs ->
                        prefs[MODE_KEY] = mode
                        if (selectedMatchId != null) {
                            prefs[MATCH_ID_KEY] = selectedMatchId
                        } else {
                            prefs.remove(MATCH_ID_KEY)
                        }
                        prefs[TEAM_CODE_KEY] = teamCode
                        prefs.remove(ERROR_KEY)
                    }
                    refreshWidget(this@CricketWidgetConfigureActivity, glanceId)
                    ScoreSyncWorker.schedule(this@CricketWidgetConfigureActivity)

                    val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    setResult(Activity.RESULT_OK, result)
                    finish()
                }
            }
        }
        root.addView(saveBtn)

        setContentView(scroll)
        loadMatches()
    }
}
