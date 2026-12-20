/*
 * Final live cricket home-screen widget (Jetpack Glance).
 * Auto-shows live matches and supports sliding left/right between matches with ‹ / ›.
 * Android widgets cannot animate, so the red Live dot stays static.
 */
package com.gokul.cricketwidget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

val SCORE_JSON_KEY = stringPreferencesKey("score_json")
val MATCH_ID_KEY = stringPreferencesKey("match_id")
val TEAM_CODE_KEY = stringPreferencesKey("team_code")
val MODE_KEY = stringPreferencesKey("mode") // "auto", "match", "team", or "sample"
val MATCH_INDEX_KEY = intPreferencesKey("match_index")
val ERROR_KEY = stringPreferencesKey("error_msg")

private val RED = Color(0xFFE5483F)

class TeamTheme(val b: Color, val a: Color, val t: Color, val m: Color)
val DEFAULT_TEAM_THEME = TeamTheme(Color(0xFF12306B), Color(0xFFFFB347), Color(0xFFF3F6FF), Color(0xFF9DB4E6))
val TEAM_THEMES = mapOf(
    "IND" to DEFAULT_TEAM_THEME,
    "AUS" to TeamTheme(Color(0xFF0B5D3B), Color(0xFFFFCD00), Color(0xFFF7FBF0), Color(0xFFA9D4B9)),
    "CSK" to TeamTheme(Color(0xFFF5C400), Color(0xFF1B2A6B), Color(0xFF1B1B1B), Color(0xFF5B4F00)),
    "MI" to TeamTheme(Color(0xFF0A3A7A), Color(0xFF4CC3FF), Color(0xFFF2F8FF), Color(0xFF8DB6E8)),
    "ENG" to TeamTheme(Color(0xFF14224D), Color(0xFFFF5C7A), Color(0xFFF4F5FB), Color(0xFF9AA6D0)),
    "PAK" to TeamTheme(Color(0xFF0E5A2D), Color(0xFFB8F26B), Color(0xFFF2FBF2), Color(0xFF9FD3AD)),
)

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
private fun Line(th: TeamTheme, left: String, right: String, marker: Boolean? = null) {
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
        if (marker != null) { Dot(if (marker) th.a else Color.Transparent); Spacer(GlanceModifier.width(6.dp)) }
        Text(left, style = ts(th.t, 14), maxLines = 1)
        Spacer(GlanceModifier.defaultWeight())
        Text(right, style = ts(th.m, 14))
    }
}

@Composable
private fun OverRow(th: TeamTheme, label: String, balls: List<String>, trailing: @Composable () -> Unit = {}) {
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

@Composable
private fun CircleBtn(th: TeamTheme, label: String, action: androidx.glance.action.Action) {
    Box(
        GlanceModifier.size(28.dp).background(th.t.copy(alpha = 0.14f)).cornerRadius(14.dp)
            .clickable(action),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = ts(th.t, 15, true)) }
}

@Composable
private fun WidgetControls(th: TeamTheme) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircleBtn(th, "‹", actionRunCallback<PrevMatch>())
        Spacer(GlanceModifier.width(6.dp))
        CircleBtn(th, "›", actionRunCallback<NextMatch>())
        Spacer(GlanceModifier.width(6.dp))
        CircleBtn(th, "↻", actionRunCallback<Refresh>())
    }
}

class CricketWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val s = LiveScore.fromJsonString(prefs[SCORE_JSON_KEY])
            val err = prefs[ERROR_KEY]
            val th = TEAM_THEMES[s.bat] ?: DEFAULT_TEAM_THEME

            val chase = s.target > 0
            val need = s.target - s.runs
            val left = if (s.maxBalls > 0) (s.maxBalls - s.balls).coerceAtLeast(0) else 0
            val won = chase && need <= 0
            val over = s.ended || s.wkts >= 10 || (s.maxBalls > 0 && left <= 0)
            val live = s.live && !won && !over
            val crr = if (s.balls > 0) s.runs / (s.balls / 6.0) else 0.0

            val big = when {
                !live && chase -> if (won) "${s.bat} won" else "${s.bow} won"
                !live -> "Final"
                chase -> "Need $need"
                s.maxBalls > 0 -> "CRR ${"%.2f".format(crr)}"
                else -> "Live"
            }
            val sub = when {
                !live -> s.statusText.takeIf { it.isNotBlank() }?.take(22) ?: ""
                chase -> "from $left balls"
                s.maxBalls > 0 -> "Proj ${(crr * (s.maxBalls / 6.0)).roundToInt()}"
                else -> ""
            }

            val ov = "${s.balls / 6}.${s.balls % 6}"
            val pr = s.prev.sumOf { it.toIntOrNull() ?: 0 }
            val pw = s.prev.count { it == "W" }

            Column(GlanceModifier.fillMaxSize().background(th.b).cornerRadius(24.dp)) {
                Row(GlanceModifier.fillMaxWidth().background(th.a).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Pill(s.bat, th.b, th.a)
                            Text("  vs ${s.bow}  ", style = ts(th.b, 13))
                            if (live) { Dot(RED); Spacer(GlanceModifier.width(4.dp)) }
                            Text(if (live) "Live" else "Final", style = ts(th.b, 12))
                            if (!err.isNullOrBlank()) {
                                Text(" • $err", style = ts(RED, 11, true))
                            }
                        }
                        Spacer(GlanceModifier.height(6.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${s.runs}/${s.wkts}", style = ts(th.b, 40, true))
                            Text("  ($ov ov)", style = ts(th.b, 15))
                        }
                    }
                    Column(GlanceModifier.width(112.dp), horizontalAlignment = Alignment.End) {
                        Text(big, style = ts(th.b, 24, true))
                        if (sub.isNotEmpty()) {
                            Text(sub, style = ts(th.b, 13), maxLines = 1)
                        }
                        if (chase && live) {
                            Spacer(GlanceModifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = (s.runs / s.target.toFloat()).coerceIn(0f, 1f),
                                modifier = GlanceModifier.fillMaxWidth(),
                                color = cp(th.b),
                                backgroundColor = cp(th.b.copy(alpha = 0.25f)),
                            )
                        }
                    }
                }
                Column(GlanceModifier.fillMaxWidth().padding(14.dp)) {
                    val hasBatters = s.batters.isNotEmpty()
                    val hasBowlers = s.bowlers.isNotEmpty()
                    if (hasBatters || hasBowlers) {
                        Row(GlanceModifier.fillMaxWidth()) {
                            if (hasBatters) {
                                Column(GlanceModifier.defaultWeight()) {
                                    Text("Batting", style = ts(th.m, 11))
                                    for (i in s.batters.indices.take(2)) {
                                        val br = s.r.getOrElse(i) { 0 }
                                        val bb = s.b.getOrElse(i) { 0 }
                                        Line(th, "${s.batters[i]}${if (s.on == i) "*" else ""}", "$br ($bb)")
                                    }
                                }
                            }
                            if (hasBatters && hasBowlers) {
                                Spacer(GlanceModifier.width(14.dp))
                            }
                            if (hasBowlers) {
                                Column(GlanceModifier.defaultWeight()) {
                                    Text("Bowling", style = ts(th.m, 11))
                                    for (i in s.bowlers.indices.take(2)) {
                                        val w = s.bo.getOrElse(i * 3) { 0 }
                                        val r = s.bo.getOrElse(i * 3 + 1) { 0 }
                                        val o = s.bo.getOrElse(i * 3 + 2) { 0 }
                                        Line(th, s.bowlers[i], "$w-$r (${o / 6}.${o % 6})", marker = s.last == i)
                                    }
                                }
                            }
                        }
                        Spacer(GlanceModifier.height(6.dp))
                        Box(GlanceModifier.fillMaxWidth().height(1.dp).background(th.t.copy(alpha = 0.18f))) {}
                        Spacer(GlanceModifier.height(6.dp))
                    }

                    if (s.cur.isNotEmpty()) {
                        OverRow(th, "This over", s.cur) {
                            WidgetControls(th)
                        }
                    } else {
                        Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (s.statusText.isNotBlank()) {
                                Text(s.statusText, style = ts(th.m, 12), modifier = GlanceModifier.defaultWeight(), maxLines = 1)
                            } else {
                                Spacer(GlanceModifier.defaultWeight())
                            }
                            WidgetControls(th)
                        }
                    }

                    if (s.prev.isNotEmpty()) {
                        OverRow(th, "Last over", s.prev) {
                            Text("$pr runs, $pw wkt", style = ts(th.m, 11))
                        }
                    }
                }
            }
        }
    }
}

suspend fun refreshWidget(context: Context, glanceId: GlanceId, stepDelta: Int = 0) {
    val workerUrl = ScoreConfig.getWorkerUrl(context)
    val sampleFlag = ScoreConfig.isSampleMode(context)

    updateAppWidgetState(context, glanceId) { prefs ->
        val mode = prefs[MODE_KEY] ?: if (sampleFlag) "sample" else "auto"
        val curIndex = prefs[MATCH_INDEX_KEY] ?: 0

        if (sampleFlag || mode == "sample" || workerUrl.isBlank()) {
            val samples = LiveScore.SAMPLE_SCORES
            if (stepDelta != 0) {
                val nextIdx = ((curIndex + stepDelta) % samples.size + samples.size) % samples.size
                prefs[MATCH_INDEX_KEY] = nextIdx
                prefs[SCORE_JSON_KEY] = samples[nextIdx].toJsonString()
            } else {
                val next = LiveScore.fromJsonString(prefs[SCORE_JSON_KEY]).nextSampleBall()
                prefs[SCORE_JSON_KEY] = next.toJsonString()
            }
            prefs.remove(ERROR_KEY)
        } else {
            try {
                val live = withContext(Dispatchers.IO) {
                    if (stepDelta != 0 || mode == "auto") {
                        val allMatches = ScoreApiClient.fetchMatches(workerUrl)
                        val pool = allMatches.filter { it.live }.ifEmpty { allMatches }
                        if (pool.isEmpty()) {
                            ScoreApiClient.fetchScore(workerUrl, null, null)
                        } else {
                            val nextIdx = ((curIndex + stepDelta) % pool.size + pool.size) % pool.size
                            prefs[MATCH_INDEX_KEY] = nextIdx
                            prefs[MATCH_ID_KEY] = pool[nextIdx].id
                            if (stepDelta != 0) prefs[MODE_KEY] = "auto"
                            ScoreApiClient.fetchScore(workerUrl, pool[nextIdx].id, null)
                        }
                    } else {
                        val matchId = if (mode == "match") prefs[MATCH_ID_KEY] else null
                        val teamCode = if (mode == "team") prefs[TEAM_CODE_KEY] else null
                        ScoreApiClient.fetchScore(workerUrl, matchId, teamCode)
                    }
                }
                prefs[SCORE_JSON_KEY] = live.toJsonString()
                prefs.remove(ERROR_KEY)
            } catch (_: Exception) {
                prefs[ERROR_KEY] = "Offline"
            }
        }
    }
    CricketWidget().update(context, glanceId)
}

class Refresh : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        refreshWidget(context, glanceId, stepDelta = 0)
    }
}

class PrevMatch : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        refreshWidget(context, glanceId, stepDelta = -1)
    }
}

class NextMatch : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        refreshWidget(context, glanceId, stepDelta = 1)
    }
}

class CricketWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = CricketWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        ScoreSyncWorker.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        ScoreSyncWorker.cancel(context)
    }
}
