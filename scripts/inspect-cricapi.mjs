#!/usr/bin/env node
/**
 * Phase 2 pre-flight check: inspect CricketData.org API responses on the current plan.
 * Usage (PowerShell):
 *   $env:CRICKETDATA_API_KEY="your-key-here"; node scripts/inspect-cricapi.mjs
 *
 * Never commit or print the API key.
 */

const apiKey = process.env.CRICKETDATA_API_KEY;
if (!apiKey) {
  console.error("Missing CRICKETDATA_API_KEY environment variable.");
  process.exit(1);
}

const BASE = "https://api.cricapi.com/v1";

async function callApi(endpoint, params = {}) {
  const url = new URL(`${BASE}/${endpoint}`);
  url.searchParams.set("apikey", apiKey);
  for (const [k, v] of Object.entries(params)) {
    url.searchParams.set(k, String(v));
  }
  const res = await fetch(url);
  const json = await res.json();
  return { httpStatus: res.status, json };
}

function showKeys(label, obj) {
  if (!obj || typeof obj !== "object") {
    console.log(`  ${label}: <none>`);
    return;
  }
  console.log(`  ${label} keys:`, Object.keys(obj).join(", "));
}

async function main() {
  console.log("1) Calling currentMatches...");
  const current = await callApi("currentMatches", { offset: 0 });
  console.log("  status:", current.json.status, "http:", current.httpStatus);
  if (current.json.info) console.log("  plan info:", current.json.info);
  if (current.json.status !== "success") {
    console.log("  reason/error:", current.json.reason || current.json);
    return;
  }

  const matches = current.json.data || [];
  console.log(`  matches returned: ${matches.length}`);
  const sample =
    matches.find((m) => m.matchStarted && !m.matchEnded) || matches[0];

  if (!sample) {
    console.log("  No matches returned to inspect.");
    return;
  }

  console.log("\n  Sample match:", sample.name, `(${sample.id})`);
  showKeys("match", sample);
  console.log("  teamInfo:", sample.teamInfo);
  console.log("  score:", sample.score);
  console.log("  status:", sample.status);

  console.log("\n2) Calling match_scorecard for", sample.id, "...");
  const sc = await callApi("match_scorecard", { id: sample.id });
  console.log("  status:", sc.json.status, "http:", sc.httpStatus);
  if (sc.json.info) console.log("  plan info:", sc.json.info);
  if (sc.json.status === "success" && sc.json.data) {
    showKeys("scorecard.data", sc.json.data);
    const innings = sc.json.data.scorecard || [];
    console.log(`  innings count: ${innings.length}`);
    if (innings[0]) {
      showKeys("innings[0]", innings[0]);
      if (innings[0].batting?.[0]) showKeys("batting[0]", innings[0].batting[0]);
      if (innings[0].bowling?.[0]) showKeys("bowling[0]", innings[0].bowling[0]);
    }
  } else {
    console.log("  reason/error:", sc.json.reason || sc.json);
  }

  console.log("\n3) Calling match_bbb (ball-by-ball) for", sample.id, "...");
  const bbb = await callApi("match_bbb", { id: sample.id });
  console.log("  status:", bbb.json.status, "http:", bbb.httpStatus);
  if (bbb.json.info) console.log("  plan info:", bbb.json.info);
  if (bbb.json.status === "success" && bbb.json.data) {
    showKeys("bbb.data", bbb.json.data);
    if (Array.isArray(bbb.json.data.bbb)) {
      console.log("  bbb entries:", bbb.json.data.bbb.length);
      if (bbb.json.data.bbb[0]) showKeys("bbb[0]", bbb.json.data.bbb[0]);
    }
  } else {
    console.log("  reason/error:", bbb.json.reason || bbb.json);
  }
}

main().catch((err) => {
  console.error("Script failed:", err.message);
  process.exit(1);
});
