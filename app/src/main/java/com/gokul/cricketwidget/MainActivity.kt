package com.gokul.cricketwidget

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val dp = resources.displayMetrics.density
        val pad = (24 * dp).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 24f
        }

        val body = TextView(this).apply {
            text = getString(R.string.launcher_instructions)
            textSize = 16f
            setPadding(0, (12 * dp).toInt(), 0, 0)
        }

        root.addView(title)
        root.addView(body)
        setContentView(root)
    }
}
