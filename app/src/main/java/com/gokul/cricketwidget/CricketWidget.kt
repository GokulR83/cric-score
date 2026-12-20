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

private val IND_THEME = TeamTheme(Color(0xFF12306B), Color(0xFFFFB347), Color(0xFFF3F6FF), Color(0xFF9DB4E6))
private val AUS_THEME = TeamTheme(Color(0xFF0B5D3B), Color(0xFFFFCD00), Color(0xFFF7FBF0), Color(0xFFA9D4B9))
private val ENG_THEME = TeamTheme(Color(0xFF14224D), Color(0xFFFF5C7A), Color(0xFFF4F5FB), Color(0xFF9AA6D0))
private val PAK_THEME = TeamTheme(Color(0xFF0E5A2D), Color(0xFFB8F26B), Color(0xFFF2FBF2), Color(0xFF9FD3AD))
private val SA_THEME = TeamTheme(Color(0xFF0B4F32), Color(0xFFF6C90E), Color(0xFFF2FBF5), Color(0xFFA2CFB6))
private val NZ_THEME = TeamTheme(Color(0xFF151922), Color(0xFFE5EAF5), Color(0xFFF5F7FC), Color(0xFF9DA7BD))
private val SL_THEME = TeamTheme(Color(0xFF102A6B), Color(0xFFF7C948), Color(0xFFF4F7FF), Color(0xFFA0B6E8))
private val WI_THEME = TeamTheme(Color(0xFF5D1324), Color(0xFFF5B700), Color(0xFFFFF4F6), Color(0xFFDDA8B4))
private val BAN_THEME = TeamTheme(Color(0xFF0D4E3A), Color(0xFFE63946), Color(0xFFF1FBF7), Color(0xFF9ACBB8))
private val AFG_THEME = TeamTheme(Color(0xFF163D8C), Color(0xFFFF6B57), Color(0xFFF3F7FF), Color(0xFFA2BAE8))
private val IRE_THEME = TeamTheme(Color(0xFF0F6B3E), Color(0xFFB4F06A), Color(0xFFF2FBF4), Color(0xFFA3D6B3))
private val SCO_THEME = TeamTheme(Color(0xFF1A2859), Color(0xFF6EC1FF), Color(0xFFF3F6FF), Color(0xFFA0B0D8))
private val NED_THEME = TeamTheme(Color(0xFF1B2438), Color(0xFFFF7A1A), Color(0xFFFFF7F2), Color(0xFFCEB3A1))
private val ZIM_THEME = TeamTheme(Color(0xFF6E161E), Color(0xFFFFCE3B), Color(0xFFFFF5F5), Color(0xFFDFAAB0))
private val USA_THEME = TeamTheme(Color(0xFF152952), Color(0xFFEF476F), Color(0xFFF4F7FF), Color(0xFF9EB1D8))
private val UAE_THEME = TeamTheme(Color(0xFF1D2430), Color(0xFFD4AF37), Color(0xFFF8F8FA), Color(0xFFB8BFC9))
private val NAM_THEME = TeamTheme(Color(0xFF103468), Color(0xFFE94F37), Color(0xFFF3F7FF), Color(0xFF9CB4D9))
private val OMA_THEME = TeamTheme(Color(0xFF7A1C1C), Color(0xFFFFD166), Color(0xFFFFF6F5), Color(0xFFE0B0AA))
private val NEP_THEME = TeamTheme(Color(0xFF192B68), Color(0xFFE63946), Color(0xFFF4F6FF), Color(0xFFA2B2DE))
private val CAN_THEME = TeamTheme(Color(0xFF8A1822), Color(0xFFF8F9FA), Color(0xFFFFF5F6), Color(0xFFE2B0B5))
private val PNG_THEME = TeamTheme(Color(0xFF1B191E), Color(0xFFF2A900), Color(0xFFFBF9F5), Color(0xFFCBBBA0))
private val SGP_THEME = TeamTheme(Color(0xFF8F1D2C), Color(0xFFFFF1F2), Color(0xFFFFF6F7), Color(0xFFE3B1B8))
private val THAI_THEME = TeamTheme(Color(0xFF173068), Color(0xFFE63946), Color(0xFFF3F6FF), Color(0xFF9DB2DC))
private val HK_THEME = TeamTheme(Color(0xFF7C1D24), Color(0xFFFFC857), Color(0xFFFFF5F6), Color(0xFFDFB0B4))

// IPL Teams
private val CSK_THEME = TeamTheme(Color(0xFFF5C400), Color(0xFF1B2A6B), Color(0xFF1B1B1B), Color(0xFF5B4F00))
private val MI_THEME = TeamTheme(Color(0xFF0A3A7A), Color(0xFF4CC3FF), Color(0xFFF2F8FF), Color(0xFF8DB6E8))
private val RCB_THEME = TeamTheme(Color(0xFF1C1C22), Color(0xFFD92638), Color(0xFFFFF6F6), Color(0xFFE2B59A))
private val KKR_THEME = TeamTheme(Color(0xFF2E1A47), Color(0xFFF2C14E), Color(0xFFF9F4FF), Color(0xFFC4B0DE))
private val SRH_THEME = TeamTheme(Color(0xFF1B1B1F), Color(0xFFFF7A1A), Color(0xFFFFF7F1), Color(0xFFD8B89E))
private val RR_THEME = TeamTheme(Color(0xFF1B2A6B), Color(0xFFEA4C89), Color(0xFFF9F4FF), Color(0xFFC5B1DE))
private val DC_THEME = TeamTheme(Color(0xFF14357A), Color(0xFFE63946), Color(0xFFF3F7FF), Color(0xFF9EB5E0))
private val PBKS_THEME = TeamTheme(Color(0xFF8B1726), Color(0xFFF5C451), Color(0xFFFFF5F6), Color(0xFFE2B4BA))
private val GT_THEME = TeamTheme(Color(0xFF132238), Color(0xFFD4AF37), Color(0xFFF4F7FC), Color(0xFFA0B1CB))
private val LSG_THEME = TeamTheme(Color(0xFF0D4E6E), Color(0xFFFF9F1C), Color(0xFFF2FAFF), Color(0xFF9BC6DA))

val TEAM_THEMES = mapOf(
    // Top 20+ International Teams (with common aliases)
    "IND" to IND_THEME,
    "AUS" to AUS_THEME,
    "ENG" to ENG_THEME,
    "PAK" to PAK_THEME,
    "SA" to SA_THEME, "RSA" to SA_THEME,
    "NZ" to NZ_THEME, "NZL" to NZ_THEME,
    "SL" to SL_THEME, "SRI" to SL_THEME,
    "WI" to WI_THEME, "WIN" to WI_THEME,
    "BAN" to BAN_THEME, "BGD" to BAN_THEME,
    "AFG" to AFG_THEME,
    "IRE" to IRE_THEME, "IRL" to IRE_THEME,
    "SCO" to SCO_THEME, "SCT" to SCO_THEME,
    "NED" to NED_THEME, "NL" to NED_THEME,
    "ZIM" to ZIM_THEME, "ZWE" to ZIM_THEME,
    "USA" to USA_THEME,
    "UAE" to UAE_THEME,
    "NAM" to NAM_THEME, "NMB" to NAM_THEME,
    "OMA" to OMA_THEME, "OMN" to OMA_THEME,
    "NEP" to NEP_THEME, "NPL" to NEP_THEME,
    "CAN" to CAN_THEME,
    "PNG" to PNG_THEME,
    "SGP" to SGP_THEME, "SIN" to SGP_THEME,
    "THAI" to THAI_THEME, "THA" to THAI_THEME,
    "HK" to HK_THEME, "HKG" to HK_THEME,
    // IPL Teams
    "CSK" to CSK_THEME,
    "MI" to MI_THEME,
    "RCB" to RCB_THEME,
    "KKR" to KKR_THEME,
    "SRH" to SRH_THEME,
    "RR" to RR_THEME,
    "DC" to DC_THEME, "DD" to DC_THEME,
    "PBKS" to PBKS_THEME, "KXIP" to PBKS_THEME,
    "GT" to GT_THEME,
    "LSG" to LSG_THEME,
)

fun themeForTeam(code: String?): TeamTheme {
    val key = code?.trim()?.uppercase() ?: return DEFAULT_TEAM_THEME
    return TEAM_THEMES[key] ?: DEFAULT_TEAM_THEME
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
private fun CircleBtn(th: TeamTheme, label: String, action: androidx.glance.action.Action, active: Boolean = false) {
    val bg = if (active) th.a else th.t.copy(alpha = 0.14f)
    val fg = if (active) th.b else th.t
    Box(
        GlanceModifier.size(28.dp).background(bg).cornerRadius(14.dp)
            .clickable(action),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = ts(fg, 14, true)) }
}

@Composable
private fun WidgetControls(th: TeamTheme, isPinned: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircleBtn(th, "‹", actionRunCallback<PrevMatch>())
        Spacer(GlanceModifier.width(5.dp))
        CircleBtn(th, "›", actionRunCallback<NextMatch>())
        Spacer(GlanceModifier.width(5.dp))
        CircleBtn(th, if (isPinned) "★" else "☆", actionRunCallback<PinMatch>(), active = isPinned)
        Spacer(GlanceModifier.width(5.dp))
        CircleBtn(th, "↻", actionRunCallback<Refresh>())
    }
}

class CricketWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val s = LiveScore.fromJsonString(prefs[SCORE_JSON_KEY])
            val isPinned = (prefs[MODE_KEY] ?: "auto") == "match"
            val err = prefs[ERROR_KEY]
            val th = themeForTeam(s.bat)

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
                            WidgetControls(th, isPinned)
                        }
                    } else {
                        Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (s.statusText.isNotBlank()) {
                                Text(s.statusText, style = ts(th.m, 12), modifier = GlanceModifier.defaultWeight(), maxLines = 1)
                            } else {
                                Spacer(GlanceModifier.defaultWeight())
                            }
                            WidgetControls(th, isPinned)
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

class PinMatch : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { prefs ->
            val currentMode = prefs[MODE_KEY] ?: "auto"
            val score = LiveScore.fromJsonString(prefs[SCORE_JSON_KEY])
            if (currentMode == "match") {
                prefs[MODE_KEY] = "auto"
            } else {
                prefs[MODE_KEY] = "match"
                if (score.matchId.isNotBlank()) {
                    prefs[MATCH_ID_KEY] = score.matchId
                }
            }
        }
        CricketWidget().update(context, glanceId)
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
