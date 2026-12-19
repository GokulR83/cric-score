/*
 * Final live cricket home-screen widget (Jetpack Glance), sample data version.
 * Tap the refresh button to bowl the next ball. Replace Score.next() with real API data later.
 * Android widgets cannot animate, so the red Live dot is static here.
 */
package com.gokul.cricketwidget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.*
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.layout.*
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider

private const val BAT = "IND"
private const val BOW = "AUS"
private const val TARGET = 168
private val BATTERS = listOf("Kohli", "Pant")
private val BOWLERS = listOf("Starc", "Cummins")
private val SCORE_KEY = stringPreferencesKey("score")
private val RED = Color(0xFFE5483F)

private class Theme(val b: Color, val a: Color, val t: Color, val m: Color)
private val THEMES = mapOf(
    "IND" to Theme(Color(0xFF12306B), Color(0xFFFFB347), Color(0xFFF3F6FF), Color(0xFF9DB4E6)),
    "AUS" to Theme(Color(0xFF0B5D3B), Color(0xFFFFCD00), Color(0xFFF7FBF0), Color(0xFFA9D4B9)),
    "CSK" to Theme(Color(0xFFF5C400), Color(0xFF1B2A6B), Color(0xFF1B1B1B), Color(0xFF5B4F00)),
    "MI" to Theme(Color(0xFF0A3A7A), Color(0xFF4CC3FF), Color(0xFFF2F8FF), Color(0xFF8DB6E8)),
    "ENG" to Theme(Color(0xFF14224D), Color(0xFFFF5C7A), Color(0xFFF4F5FB), Color(0xFF9AA6D0)),
    "PAK" to Theme(Color(0xFF0E5A2D), Color(0xFFB8F26B), Color(0xFFF2FBF2), Color(0xFF9FD3AD)),
)

data class Score(
    val runs: Int = 0, val wkts: Int = 0, val balls: Int = 0, val on: Int = 0, val last: Int = 0,
    val r: List<Int> = listOf(0, 0), val b: List<Int> = listOf(0, 0),
    val cur: List<String> = emptyList(), val prev: List<String> = emptyList(),
    val bo: List<Int> = List(6) { 0 }, // per bowler: wickets, runs, balls
) {
    fun encode() = listOf(
        runs, wkts, balls, on, last, r.joinToString(" "), b.joinToString(" "),
        cur.joinToString(" "), prev.joinToString(" "), bo.joinToString(" "),
    ).joinToString(",")

    // Sample data. Replace with values from a cricket API once you have a key.
    fun next(): Score {
        if (wkts >= 10 || balls >= 120 || runs >= TARGET) return this
        var c = cur; var p = prev
        if (c.size == 6) { p = c; c = emptyList() }
        val o = listOf("0", "0", "1", "1", "1", "2", "4", "4", "6", "W").random()
        val bi = (balls / 6) % 2
        val rr = r.toMutableList(); val bb = b.toMutableList(); val bw = bo.toMutableList()
        bb[on]++; bw[bi * 3 + 2]++
        var w = wkts; var st = on; var run = 0
        if (o == "W") { w++; bw[bi * 3]++; rr[on] = 0; bb[on] = 0 }
        else { run = o.toInt(); bw[bi * 3 + 1] += run; rr[on] += run; if (run % 2 == 1) st = 1 - st }
        val n = balls + 1
        if (n % 6 == 0) st = 1 - st
        return copy(runs = runs + run, wkts = w, balls = n, on = st, last = bi, r = rr, b = bb, cur = c + o, prev = p, bo = bw)
    }

    companion object {
        fun decode(s: String?): Score {
            if (s.isNullOrEmpty()) return Score()
            val p = s.split(",")
            fun ints(x: String) = x.split(" ").map { it.toInt() }
            fun words(x: String) = x.split(" ").filter { it.isNotBlank() }
            return Score(p[0].toInt(), p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4].toInt(),
                ints(p[5]), ints(p[6]), words(p[7]), words(p[8]), ints(p[9]))
        }
    }
}

private fun cp(c: Color) = ColorProvider(c)
private fun ts(c: Color, size: Int, bold: Boolean = false) =
    TextStyle(color = cp(c), fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)

@Composable
private fun Dot(c: Color) = Box(GlanceModifier.size(8.dp).background(c).cornerRadius(4.dp)) {}

@Composable
private fun Pill(text: String, bg: Color, fg: Color) =
    Box(GlanceModifier.background(bg).cornerRadius(14.dp).padding(horizontal = 10.dp, vertical = 2.dp)) {
        Text(text, style = ts(fg, 15, true))
    }

@Composable
private fun Line(th: Theme, left: String, right: String, marker: Boolean? = null) {
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
        if (marker != null) { Dot(if (marker) th.a else Color.Transparent); Spacer(GlanceModifier.width(6.dp)) }
        Text(left, style = ts(th.t, 14))
        Spacer(GlanceModifier.defaultWeight())
        Text(right, style = ts(th.m, 14))
    }
}

@Composable
private fun OverRow(th: Theme, label: String, balls: List<String>, trailing: @Composable () -> Unit = {}) {
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = ts(th.m, 11), modifier = GlanceModifier.width(58.dp))
        balls.forEach {
            val c = when (it) { "W" -> RED; "4", "6" -> th.a; else -> th.t }
            Text(it, style = ts(c, 15, true), modifier = GlanceModifier.width(22.dp))
        }
        Spacer(GlanceModifier.defaultWeight())
        trailing()
    }
}

class CricketWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val s = Score.decode(currentState<Preferences>()[SCORE_KEY])
            val th = THEMES.getValue(BAT)
            val need = TARGET - s.runs; val left = 120 - s.balls
            val won = need <= 0; val over = s.wkts >= 10 || left <= 0
            val live = !won && !over
            val big = when { won -> "$BAT won"; over -> "$BOW won"; else -> "Need $need" }
            val ov = "${s.balls / 6}.${s.balls % 6}"
            val pr = s.prev.sumOf { it.toIntOrNull() ?: 0 }
            val pw = s.prev.count { it == "W" }
            Column(GlanceModifier.fillMaxSize().background(th.b).cornerRadius(24.dp)) {
                Row(GlanceModifier.fillMaxWidth().background(th.a).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Pill(BAT, th.b, th.a)
                            Text("  vs $BOW  ", style = ts(th.b, 13))
                            if (live) { Dot(RED); Spacer(GlanceModifier.width(4.dp)) }
                            Text(if (live) "Live" else "Final", style = ts(th.b, 12))
                        }
                        Spacer(GlanceModifier.height(6.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${s.runs}/${s.wkts}", style = ts(th.b, 40, true))
                            Text("  ($ov ov)", style = ts(th.b, 15))
                        }
                    }
                    Column(GlanceModifier.width(112.dp), horizontalAlignment = Alignment.End) {
                        Text(big, style = ts(th.b, 24, true))
                        if (live) {
                            Text("from $left balls", style = ts(th.b, 13))
                            Spacer(GlanceModifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = (s.runs / TARGET.toFloat()).coerceIn(0f, 1f),
                                modifier = GlanceModifier.fillMaxWidth(),
                                color = cp(th.b), backgroundColor = cp(th.b.copy(alpha = 0.25f)),
                            )
                        }
                    }
                }
                Column(GlanceModifier.fillMaxWidth().padding(14.dp)) {
                    Row(GlanceModifier.fillMaxWidth()) {
                        Column(GlanceModifier.defaultWeight()) {
                            Text("Batting", style = ts(th.m, 11))
                            for (i in 0..1) Line(th, "${BATTERS[i]}${if (s.on == i) "*" else ""}", "${s.r[i]} (${s.b[i]})")
                        }
                        Spacer(GlanceModifier.width(14.dp))
                        Column(GlanceModifier.defaultWeight()) {
                            Text("Bowling", style = ts(th.m, 11))
                            for (i in 0..1) {
                                val o = s.bo[i * 3 + 2]
                                Line(th, BOWLERS[i], "${s.bo[i * 3]}-${s.bo[i * 3 + 1]} (${o / 6}.${o % 6})", marker = s.last == i)
                            }
                        }
                    }
                    Spacer(GlanceModifier.height(6.dp))
                    Box(GlanceModifier.fillMaxWidth().height(1.dp).background(th.t.copy(alpha = 0.18f))) {}
                    Spacer(GlanceModifier.height(6.dp))
                    OverRow(th, "This over", s.cur) {
                        Box(
                            GlanceModifier.size(30.dp).background(th.t.copy(alpha = 0.14f)).cornerRadius(15.dp)
                                .clickable(actionRunCallback<Refresh>()),
                            contentAlignment = Alignment.Center,
                        ) { Text("↻", style = ts(th.t, 16, true)) }
                    }
                    OverRow(th, "Last over", s.prev) {
                        if (s.prev.isNotEmpty()) Text("$pr runs, $pw wkt", style = ts(th.m, 11))
                    }
                }
            }
        }
    }
}

class Refresh : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[SCORE_KEY] = Score.decode(prefs[SCORE_KEY]).next().encode()
        }
        CricketWidget().update(context, glanceId)
    }
}

class CricketWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = CricketWidget()
}
