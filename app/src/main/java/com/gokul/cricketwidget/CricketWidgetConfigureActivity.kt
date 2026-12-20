package com.gokul.cricketwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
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

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF009270),
                    background = Color(0xFF0F141E),
                    surface = Color(0xFF18202E),
                )
            ) {
                ConfigureScreen(
                    onSave = { mode, matchId, teamCode, sampleMode ->
                        val scope = kotlinx.coroutines.MainScope()
                        scope.launch {
                            ScoreConfig.setSampleMode(this@CricketWidgetConfigureActivity, sampleMode)
                            val glanceId = GlanceAppWidgetManager(this@CricketWidgetConfigureActivity)
                                .getGlanceIdBy(appWidgetId)
                            updateAppWidgetState(this@CricketWidgetConfigureActivity, glanceId) { prefs ->
                                prefs[MODE_KEY] = mode
                                prefs[MATCH_INDEX_KEY] = 0
                                if (matchId != null) prefs[MATCH_ID_KEY] = matchId else prefs.remove(MATCH_ID_KEY)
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
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigureScreen(
    onSave: (mode: String, matchId: String?, teamCode: String, sampleMode: Boolean) -> Unit,
) {
    val context = LocalContext.current
    var sampleMode by remember { mutableStateOf(ScoreConfig.isSampleMode(context)) }
    var selectedMode by remember { mutableStateOf("auto") }
    var selectedMatchId by remember { mutableStateOf<String?>(null) }
    var teamCode by remember { mutableStateOf("IND") }
    var matches by remember { mutableStateOf<List<MatchOption>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(sampleMode) {
        loading = true
        matches = try {
            withContext(Dispatchers.IO) {
                if (sampleMode) LiveScore.sampleMatches()
                else ScoreApiClient.fetchMatches(ScoreConfig.getWorkerUrl(context))
            }
        } catch (_: Exception) {
            LiveScore.sampleMatches()
        }
        loading = false
    }

    Scaffold(
        containerColor = Color(0xFF0F141E),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF009270),
                    titleContentColor = Color.White,
                ),
                title = { Text("Configure Cricket Widget", fontWeight = FontWeight.Bold) }
            )
        },
        bottomBar = {
            Surface(color = Color(0xFF18202E)) {
                Button(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF009270)),
                    onClick = {
                        val finalMode = if (sampleMode && selectedMode == "auto") "sample" else selectedMode
                        onSave(finalMode, selectedMatchId, teamCode.trim().uppercase().ifBlank { "IND" }, sampleMode)
                    }
                ) {
                    Text("Add Widget to Home Screen", fontWeight = FontWeight.Bold)
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF18202E)),
                    modifier = Modifier.fillMaxWidth().clickable {
                        selectedMode = "auto"
                        selectedMatchId = null
                    }
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selectedMode == "auto", onClick = {
                            selectedMode = "auto"
                            selectedMatchId = null
                        })
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Auto Live Match (Recommended)", color = Color.White, fontWeight = FontWeight.Bold)
                            Text("Shows live matches & lets you slide ‹ › on the widget", color = Color(0xFF9AA6C4), fontSize = 12.sp)
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF18202E)),
                    modifier = Modifier.fillMaxWidth().clickable {
                        selectedMode = "team"
                        selectedMatchId = null
                    }
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = selectedMode == "team", onClick = {
                                selectedMode = "team"
                                selectedMatchId = null
                            })
                            Spacer(Modifier.width(8.dp))
                            Text("Follow Favorite Team", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        if (selectedMode == "team") {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = teamCode,
                                onValueChange = { teamCode = it },
                                label = { Text("Team code (IND, AUS, CSK, MI, ENG, PAK)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    Modifier.fillMaxWidth().clickable { sampleMode = !sampleMode },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = sampleMode, onCheckedChange = { sampleMode = it })
                    Text("Use sample data (offline demo)", color = Color(0xFF9AA6C4), fontSize = 13.sp)
                }
                Text("OR PICK A SPECIFIC MATCH", color = Color(0xFF9AA6C4), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }

            if (loading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFF009270))
                    }
                }
            } else {
                items(matches, key = { it.id }) { m ->
                    val isSelected = selectedMode == "match" && selectedMatchId == m.id
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF18202E)),
                        modifier = Modifier.fillMaxWidth().clickable {
                            selectedMode = if (sampleMode) "sample" else "match"
                            selectedMatchId = m.id
                        }
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = isSelected, onClick = {
                                selectedMode = if (sampleMode) "sample" else "match"
                                selectedMatchId = m.id
                            })
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text("${m.bat} vs ${m.bow}", color = Color.White, fontWeight = FontWeight.Bold)
                                Text(m.name, color = Color(0xFF9AA6C4), fontSize = 12.sp)
                            }
                            if (m.live) {
                                Text("LIVE", color = Color(0xFFE5483F), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
