package com.gokul.cricketwidget

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val CbGreen = Color(0xFF009270)
private val CbDarkBg = Color(0xFF0F141E)
private val CbCardBg = Color(0xFF18202E)
private val CbText = Color(0xFFF3F6FF)
private val CbMuted = Color(0xFF9AA6C4)
private val CbLiveRed = Color(0xFFE5483F)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = CbGreen,
                    background = CbDarkBg,
                    surface = CbCardBg,
                    onBackground = CbText,
                    onSurface = CbText,
                )
            ) {
                CricScoreApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CricScoreApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var sampleMode by remember { mutableStateOf(ScoreConfig.isSampleMode(context)) }
    var workerUrl by remember { mutableStateOf(ScoreConfig.getWorkerUrl(context)) }
    var matches by remember { mutableStateOf<List<MatchOption>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Live, 1: Recent, 2: All
    var showSettings by remember { mutableStateOf(false) }
    var detailMatch by remember { mutableStateOf<MatchOption?>(null) }
    var detailScore by remember { mutableStateOf<LiveScore?>(null) }
    var detailLoading by remember { mutableStateOf(false) }

    fun loadMatches() {
        scope.launch {
            loading = true
            errorMsg = null
            try {
                val list = withContext(Dispatchers.IO) {
                    if (sampleMode || workerUrl.isBlank()) {
                        LiveScore.sampleMatches()
                    } else {
                        ScoreApiClient.fetchMatches(workerUrl)
                    }
                }
                matches = list
            } catch (e: Exception) {
                errorMsg = e.message ?: "Network error"
                if (matches.isEmpty()) {
                    matches = LiveScore.sampleMatches()
                }
            } finally {
                loading = false
            }
        }
    }

    fun pinMatchToWidgets(matchId: String?, mode: String = "match") {
        scope.launch {
            val manager = GlanceAppWidgetManager(context)
            val ids = manager.getGlanceIds(CricketWidget::class.java)
            if (ids.isEmpty()) {
                snackbarHostState.showSnackbar("Add the Cricket Widget to your home screen first.")
                return@launch
            }
            for (id in ids) {
                updateAppWidgetState(context, id) { prefs ->
                    prefs[MODE_KEY] = mode
                    if (matchId != null) prefs[MATCH_ID_KEY] = matchId
                    if (sampleMode) {
                        val idx = LiveScore.SAMPLE_SCORES.indexOfFirst { it.matchId == matchId }.coerceAtLeast(0)
                        prefs[MATCH_INDEX_KEY] = idx
                        prefs[SCORE_JSON_KEY] = LiveScore.SAMPLE_SCORES[idx].toJsonString()
                    }
                }
                refreshWidget(context, id)
            }
            ScoreSyncWorker.schedule(context)
            snackbarHostState.showSnackbar("Pinned to ${ids.size} home widget(s).")
        }
    }

    fun openMatchDetail(m: MatchOption) {
        detailMatch = m
        detailScore = null
        detailLoading = true
        scope.launch {
            try {
                detailScore = withContext(Dispatchers.IO) {
                    if (sampleMode || m.id.startsWith("sample-")) {
                        LiveScore.SAMPLE_SCORES.find { it.matchId == m.id } ?: LiveScore.SAMPLE_SCORES[0]
                    } else {
                        ScoreApiClient.fetchScore(workerUrl, m.id, null)
                    }
                }
            } catch (_: Exception) {
                detailScore = null
            } finally {
                detailLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        loadMatches()
    }

    val liveMatches = remember(matches) { matches.filter { it.live } }
    val recentMatches = remember(matches) { matches.filter { !it.live } }
    val featuredMatches = remember(matches, liveMatches) {
        liveMatches.ifEmpty { matches.take(5) }
    }
    val visibleMatches = when (selectedTab) {
        0 -> liveMatches.ifEmpty { emptyList() }
        1 -> recentMatches
        else -> matches
    }

    Scaffold(
        containerColor = CbDarkBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = CbGreen,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("CricScore", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        if (sampleMode) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = Color.Black.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(99.dp)
                            ) {
                                Text(
                                    "SAMPLE",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        } else if (liveMatches.isNotEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            Box(Modifier.size(8.dp).clip(CircleShape).background(CbLiveRed))
                            Spacer(Modifier.width(4.dp))
                            Text("${liveMatches.size} LIVE", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { loadMatches() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (errorMsg != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(CbLiveRed.copy(alpha = 0.18f))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = CbLiveRed, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Offline / API error — showing fallback", color = CbText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { loadMatches() }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Retry", color = CbLiveRed, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (loading && matches.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = CbGreen)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    if (featuredMatches.isNotEmpty()) {
                        item {
                            Text(
                                if (liveMatches.isNotEmpty()) "LIVE NOW • SWIPE" else "FEATURED MATCHES • SWIPE",
                                color = CbMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 8.dp)
                            )
                            val pagerState = rememberPagerState(pageCount = { featuredMatches.size })
                            HorizontalPager(
                                state = pagerState,
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                pageSpacing = 12.dp,
                            ) { page ->
                                val m = featuredMatches[page]
                                FeaturedMatchCard(
                                    match = m,
                                    onClick = { openMatchDetail(m) },
                                    onPin = { pinMatchToWidgets(m.id, if (sampleMode) "sample" else "match") }
                                )
                            }
                            if (featuredMatches.size > 1) {
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 8.dp),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    repeat(featuredMatches.size) { i ->
                                        val active = pagerState.currentPage == i
                                        Box(
                                            Modifier
                                                .padding(horizontal = 3.dp)
                                                .size(if (active) 8.dp else 6.dp)
                                                .clip(CircleShape)
                                                .background(if (active) CbGreen else CbMuted.copy(alpha = 0.4f))
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Spacer(Modifier.height(10.dp))
                        TabRow(
                            selectedTabIndex = selectedTab,
                            containerColor = CbDarkBg,
                            contentColor = CbGreen,
                        ) {
                            listOf("Live (${liveMatches.size})", "Recent (${recentMatches.size})", "All (${matches.size})").forEachIndexed { idx, label ->
                                Tab(
                                    selected = selectedTab == idx,
                                    onClick = { selectedTab = idx },
                                    text = {
                                        Text(
                                            label,
                                            color = if (selectedTab == idx) Color.White else CbMuted,
                                            fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Normal,
                                            fontSize = 13.sp
                                        )
                                    }
                                )
                            }
                        }
                    }

                    if (visibleMatches.isEmpty()) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    if (selectedTab == 0) "No live matches right now. Check Recent or All, or enable Sample Mode in Settings."
                                    else "No matches found.",
                                    color = CbMuted,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    } else {
                        items(visibleMatches, key = { it.id }) { m ->
                            CricbuzzMatchCard(
                                match = m,
                                onClick = { openMatchDetail(m) },
                                onPin = { pinMatchToWidgets(m.id, if (sampleMode) "sample" else "match") }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        var urlDraft by remember { mutableStateOf(workerUrl) }
        var sampleDraft by remember { mutableStateOf(sampleMode) }
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = CbCardBg,
            title = { Text("Widget & API Settings", color = CbText) },
            text = {
                Column {
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        label = { Text("Cloudflare Worker URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { sampleDraft = !sampleDraft }
                    ) {
                        Checkbox(checked = sampleDraft, onCheckedChange = { sampleDraft = it })
                        Spacer(Modifier.width(8.dp))
                        Text("Use sample data (demo mode)", color = CbText)
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = CbGreen),
                    onClick = {
                        ScoreConfig.setWorkerUrl(context, urlDraft)
                        ScoreConfig.setSampleMode(context, sampleDraft)
                        workerUrl = ScoreConfig.getWorkerUrl(context)
                        sampleMode = ScoreConfig.isSampleMode(context)
                        showSettings = false
                        loadMatches()
                        pinMatchToWidgets(null, if (sampleMode) "sample" else "auto")
                    }
                ) { Text("Save & Refresh") }
            },
            dismissButton = {
                TextButton(onClick = { showSettings = false }) { Text("Cancel", color = CbMuted) }
            }
        )
    }

    if (detailMatch != null) {
        val m = detailMatch!!
        ModalBottomSheet(
            onDismissRequest = { detailMatch = null },
            containerColor = CbCardBg,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(m.name, color = CbMuted, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${m.bat} vs ${m.bow}", color = CbText, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    if (m.live) {
                        Surface(color = CbLiveRed, shape = RoundedCornerShape(99.dp)) {
                            Text("LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))

                if (detailLoading) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = CbGreen)
                    }
                } else if (detailScore != null) {
                    val s = detailScore!!
                    val ov = "${s.balls / 6}.${s.balls % 6}"
                    Text("${s.bat} ${s.runs}/${s.wkts} ($ov ov)", color = CbGreen, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    if (s.statusText.isNotBlank()) {
                        Text(s.statusText, color = CbText, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    if (s.batters.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text("BATTING", color = CbMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        s.batters.forEachIndexed { i, name ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                Text("$name${if (s.on == i) "*" else ""}", color = CbText, modifier = Modifier.weight(1f))
                                Text("${s.r.getOrElse(i) { 0 }} (${s.b.getOrElse(i) { 0 }})", color = CbMuted)
                            }
                        }
                    }
                    if (s.bowlers.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text("BOWLING", color = CbMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        s.bowlers.forEachIndexed { i, name ->
                            val w = s.bo.getOrElse(i * 3) { 0 }
                            val r = s.bo.getOrElse(i * 3 + 1) { 0 }
                            val o = s.bo.getOrElse(i * 3 + 2) { 0 }
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                Text(name, color = CbText, modifier = Modifier.weight(1f))
                                Text("$w-$r (${o / 6}.${o % 6})", color = CbMuted)
                            }
                        }
                    }
                } else {
                    Text(m.status.ifBlank { "Scorecard unavailable on current plan." }, color = CbMuted, fontSize = 14.sp)
                }

                Spacer(Modifier.height(16.dp))
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = CbGreen),
                    onClick = {
                        pinMatchToWidgets(m.id, if (sampleMode || m.id.startsWith("sample-")) "sample" else "match")
                        detailMatch = null
                    }
                ) {
                    Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Show on Home Widget")
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun FeaturedMatchCard(
    match: MatchOption,
    onClick: () -> Unit,
    onPin: () -> Unit,
) {
    val th = themeForTeam(match.bat)
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = th.b),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().background(th.a).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = th.b, shape = RoundedCornerShape(99.dp)) {
                    Text(
                        match.bat,
                        color = th.a,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                    )
                }
                Text("  vs ${match.bow}", color = th.b, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                if (match.live) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(CbLiveRed))
                    Spacer(Modifier.width(4.dp))
                    Text("Live", color = th.b, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                } else {
                    Text("Final", color = th.b, fontSize = 12.sp)
                }
            }
            Column(Modifier.padding(16.dp)) {
                val lastInn = match.scores.lastOrNull()
                if (lastInn != null) {
                    Text(
                        "${lastInn.runs}/${lastInn.wkts} (${lastInn.overs} ov)",
                        color = th.t,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    match.status.ifBlank { match.name },
                    color = th.m,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        match.matchType.uppercase().ifBlank { "MATCH" },
                        color = th.m,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.weight(1f))
                    FilledTonalButton(
                        onClick = onPin,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = th.t.copy(alpha = 0.14f),
                            contentColor = th.t
                        )
                    ) {
                        Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Pin to Widget", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun CricbuzzMatchCard(
    match: MatchOption,
    onClick: () -> Unit,
    onPin: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CbCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val th = themeForTeam(match.bat)
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(th.a)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    match.name,
                    color = CbMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                if (match.live) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(CbLiveRed))
                    Spacer(Modifier.width(4.dp))
                    Text("LIVE", color = CbLiveRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                } else {
                    Text(match.matchType.uppercase(), color = CbMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(10.dp))
            if (match.scores.isNotEmpty()) {
                match.scores.forEach { inn ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            inn.inning.ifBlank { match.bat },
                            color = CbText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${inn.runs}/${inn.wkts} (${inn.overs})",
                            color = CbText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                Text("${match.bat} vs ${match.bow}", color = CbText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    match.status.ifBlank { match.venue },
                    color = if (match.live) CbGreen else CbMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onPin, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.PushPin, contentDescription = "Pin to widget", tint = CbMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
