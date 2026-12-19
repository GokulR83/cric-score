package com.gokul.cricketwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object ScoreConfig {
    private const val PREFS_NAME = "cricket_widget_config"
    private const val KEY_WORKER_URL = "worker_url"
    private const val KEY_USE_SAMPLE = "use_sample"
    private const val DEFAULT_WORKER_URL = "https://cric-score-worker.withgokulr.workers.dev"

    fun getWorkerUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_WORKER_URL, null)?.trim()?.trimEnd('/')
        return if (saved.isNullOrEmpty()) DEFAULT_WORKER_URL else saved
    }

    fun setWorkerUrl(context: Context, url: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_WORKER_URL, url.trim().trimEnd('/'))
            .apply()
    }

    fun isSampleMode(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_USE_SAMPLE)) {
            return getWorkerUrl(context).isEmpty()
        }
        return prefs.getBoolean(KEY_USE_SAMPLE, false)
    }

    fun setSampleMode(context: Context, sample: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_USE_SAMPLE, sample)
            .apply()
    }
}

data class MatchOption(
    val id: String,
    val name: String,
    val status: String,
    val live: Boolean,
    val bat: String,
    val bow: String,
)

data class LiveScore(
    val matchId: String = "sample",
    val bat: String = "IND",
    val bow: String = "AUS",
    val target: Int = 168,
    val maxBalls: Int = 120,
    val live: Boolean = true,
    val ended: Boolean = false,
    val statusText: String = "",
    val runs: Int = 0,
    val wkts: Int = 0,
    val balls: Int = 0,
    val on: Int = 0,
    val last: Int = 0,
    val batters: List<String> = listOf("Kohli", "Pant"),
    val r: List<Int> = listOf(0, 0),
    val b: List<Int> = listOf(0, 0),
    val bowlers: List<String> = listOf("Starc", "Cummins"),
    val bo: List<Int> = List(6) { 0 },
    val cur: List<String> = emptyList(),
    val prev: List<String> = emptyList(),
    val updatedAt: Long = 0L,
) {
    fun nextSampleBall(): LiveScore {
        if (wkts >= 10 || (maxBalls > 0 && balls >= maxBalls) || (target > 0 && runs >= target)) {
            return copy(live = false, ended = true)
        }
        var c = cur
        var p = prev
        if (c.size == 6) {
            p = c
            c = emptyList()
        }
        val o = listOf("0", "0", "1", "1", "1", "2", "4", "4", "6", "W").random()
        val bi = (balls / 6) % 2
        val rr = r.toMutableList()
        val bb = b.toMutableList()
        val bw = bo.toMutableList()
        bb[on]++
        bw[bi * 3 + 2]++
        var w = wkts
        var st = on
        var run = 0
        if (o == "W") {
            w++
            bw[bi * 3]++
            rr[on] = 0
            bb[on] = 0
        } else {
            run = o.toInt()
            bw[bi * 3 + 1] += run
            rr[on] += run
            if (run % 2 == 1) st = 1 - st
        }
        val n = balls + 1
        if (n % 6 == 0) st = 1 - st
        val newRuns = runs + run
        val isOver = w >= 10 || (maxBalls > 0 && n >= maxBalls) || (target > 0 && newRuns >= target)
        return copy(
            runs = newRuns,
            wkts = w,
            balls = n,
            on = st,
            last = bi,
            r = rr,
            b = bb,
            cur = c + o,
            prev = p,
            bo = bw,
            live = !isOver,
            ended = isOver,
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun toJsonString(): String {
        return JSONObject().apply {
            put("matchId", matchId)
            put("bat", bat)
            put("bow", bow)
            put("target", target)
            put("maxBalls", maxBalls)
            put("live", live)
            put("ended", ended)
            put("statusText", statusText)
            put("runs", runs)
            put("wkts", wkts)
            put("balls", balls)
            put("on", on)
            put("last", last)
            put("batters", JSONArray(batters))
            put("r", JSONArray(r))
            put("b", JSONArray(b))
            put("bowlers", JSONArray(bowlers))
            put("bo", JSONArray(bo))
            put("cur", JSONArray(cur))
            put("prev", JSONArray(prev))
            put("updatedAt", updatedAt)
        }.toString()
    }

    companion object {
        fun fromJsonString(jsonStr: String?): LiveScore {
            if (jsonStr.isNullOrBlank()) return LiveScore()
            return try {
                val j = JSONObject(jsonStr)
                fun strList(key: String): List<String> {
                    val arr = j.optJSONArray(key) ?: return emptyList()
                    return List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
                }
                fun intList(key: String): List<Int> {
                    val arr = j.optJSONArray(key) ?: return emptyList()
                    return List(arr.length()) { arr.optInt(it, 0) }
                }
                LiveScore(
                    matchId = j.optString("matchId", ""),
                    bat = j.optString("bat", "IND"),
                    bow = j.optString("bow", "AUS"),
                    target = j.optInt("target", 0),
                    maxBalls = j.optInt("maxBalls", 120),
                    live = j.optBoolean("live", true),
                    ended = j.optBoolean("ended", false),
                    statusText = j.optString("statusText", ""),
                    runs = j.optInt("runs", 0),
                    wkts = j.optInt("wkts", 0),
                    balls = j.optInt("balls", 0),
                    on = j.optInt("on", 0),
                    last = j.optInt("last", 0),
                    batters = strList("batters"),
                    r = intList("r"),
                    b = intList("b"),
                    bowlers = strList("bowlers"),
                    bo = intList("bo"),
                    cur = strList("cur"),
                    prev = strList("prev"),
                    updatedAt = j.optLong("updatedAt", 0L),
                )
            } catch (_: Exception) {
                LiveScore()
            }
        }
    }
}

object ScoreApiClient {
    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code: $body")
            }
            return body
        } finally {
            conn.disconnect()
        }
    }

    fun fetchMatches(workerUrl: String): List<MatchOption> {
        val body = httpGet("$workerUrl/matches")
        val root = JSONObject(body)
        val arr = root.optJSONArray("matches") ?: return emptyList()
        return List(arr.length()) { i ->
            val m = arr.getJSONObject(i)
            MatchOption(
                id = m.optString("id"),
                name = m.optString("name"),
                status = m.optString("status"),
                live = m.optBoolean("live", false),
                bat = m.optString("bat", "T1"),
                bow = m.optString("bow", "T2"),
            )
        }
    }

    fun fetchScore(workerUrl: String, matchId: String?, teamCode: String?): LiveScore {
        val query = when {
            !matchId.isNullOrBlank() -> "matchId=${URLEncoder.encode(matchId, "UTF-8")}"
            !teamCode.isNullOrBlank() -> "team=${URLEncoder.encode(teamCode, "UTF-8")}"
            else -> ""
        }
        val url = if (query.isNotEmpty()) "$workerUrl/score?$query" else "$workerUrl/score"
        val body = httpGet(url)
        val j = JSONObject(body)
        if (j.has("error")) {
            throw IllegalStateException(j.optString("error"))
        }
        return LiveScore.fromJsonString(body)
    }
}
