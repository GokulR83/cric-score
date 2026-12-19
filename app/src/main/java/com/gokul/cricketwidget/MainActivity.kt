package com.gokul.cricketwidget

import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val dp = resources.displayMetrics.density
        val pad = (24 * dp).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 24f
        }

        val body = TextView(this).apply {
            text = getString(R.string.launcher_instructions)
            textSize = 15f
            setPadding(0, (10 * dp).toInt(), 0, (16 * dp).toInt())
        }

        val workerInput = EditText(this).apply {
            hint = "Cloudflare Worker URL (https://...workers.dev)"
            setText(ScoreConfig.getWorkerUrl(this@MainActivity))
        }

        val sampleToggle = CheckBox(this).apply {
            text = "Use sample data (demo mode)"
            isChecked = ScoreConfig.isSampleMode(this@MainActivity)
        }

        val status = TextView(this).apply {
            setPadding(0, (10 * dp).toInt(), 0, 0)
        }

        val saveBtn = Button(this).apply {
            text = "Save & Refresh Widgets"
            setOnClickListener {
                ScoreConfig.setWorkerUrl(this@MainActivity, workerInput.text.toString())
                ScoreConfig.setSampleMode(this@MainActivity, sampleToggle.isChecked)
                status.text = "Refreshing widgets..."
                lifecycleScope.launch {
                    val ids = GlanceAppWidgetManager(this@MainActivity)
                        .getGlanceIds(CricketWidget::class.java)
                    for (id in ids) {
                        refreshWidget(this@MainActivity, id)
                    }
                    ScoreSyncWorker.schedule(this@MainActivity)
                    status.text = "Saved. Updated ${ids.size} widget(s)."
                }
            }
        }

        root.addView(title)
        root.addView(body)
        root.addView(workerInput)
        root.addView(sampleToggle)
        root.addView(saveBtn)
        root.addView(status)
        setContentView(root)
    }
}
