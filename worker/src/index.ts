export interface Env {
  CRICKETDATA_API_KEY?: string;
  SPORTMONKS_API_KEY?: string;
}

interface TeamInfo {
  name: string;
  shortname?: string;
}

interface InningScore {
  r: number;
  w: number;
  o: number;
  inning: string;
}

interface CricMatch {
  id: string;
  name: string;
  matchType?: string;
  status?: string;
  venue?: string;
  dateTimeGMT?: string;
  teams?: string[];
  teamInfo?: TeamInfo[];
  score?: InningScore[];
  fantasyEnabled?: boolean;
  bbbEnabled?: boolean;
  matchStarted?: boolean;
  matchEnded?: boolean;
}

interface BattingRow {
  batsman?: { name?: string };
  dismissal?: string;
  "dismissal-text"?: string;
  r?: number;
  b?: number;
}

interface BowlingRow {
  bowler?: { name?: string };
  o?: number;
  r?: number;
  w?: number;
}

interface ScorecardInning {
  inning?: string;
  batting?: BattingRow[];
  bowling?: BowlingRow[];
}

interface QuotaInfo {
  hitsUsed?: number;
  hitsLimit?: number;
}

const CRICAPI_BASE = "https://api.cricapi.com/v1";
const SPORTMONKS_BASE = "https://cricket.sportmonks.com/api/v2.0";

const LIVE_CACHE_TTL_SECONDS = 30;
const IDLE_CACHE_TTL_SECONDS = 600; // 10 min when no match is live
const STALE_CACHE_TTL_SECONDS = 86400; // 24h emergency fallback

function jsonResponse(data: unknown, status = 200, cacheSeconds = 0): Response {
  const headers: Record<string, string> = {
    "Content-Type": "application/json; charset=utf-8",
    "Access-Control-Allow-Origin": "*",
    "Cache-Control": cacheSeconds > 0 ? `public, max-age=${cacheSeconds}` : "no-store",
  };
  return new Response(JSON.stringify(data), { status, headers });
}

function oversToBalls(overs: number | undefined): number {
  if (overs == null || Number.isNaN(overs)) return 0;
  const whole = Math.floor(overs);
  const part = Math.round((overs - whole) * 10);
  return whole * 6 + Math.min(part, 5);
}

function shortName(name: string | undefined, teamInfo?: TeamInfo[]): string {
  if (!name) return "TBD";
  const found = teamInfo?.find((t) => t.name.toLowerCase() === name.toLowerCase());
  if (found?.shortname) return found.shortname.toUpperCase().slice(0, 5);
  return name.replace(/[^A-Za-z]/g, "").toUpperCase().slice(0, 3) || "TBD";
}

function shortPlayer(name: string | undefined): string {
  if (!name) return "";
  const parts = name.trim().split(/\s+/);
  return parts[parts.length - 1] || name;
}

async function putCached(
  keyUrl: string,
  payload: unknown,
  ttlSeconds: number,
  ctx: ExecutionContext
) {
  const cacheKey = new Request(keyUrl, { method: "GET" });
  const toCache = new Response(JSON.stringify(payload), {
    headers: {
      "Content-Type": "application/json",
      "Cache-Control": `public, max-age=${ttlSeconds}`,
    },
  });
  ctx.waitUntil(caches.default.put(cacheKey, toCache));
}

async function getCached<T = any>(keyUrl: string): Promise<T | null> {
  const cached = await caches.default.match(new Request(keyUrl, { method: "GET" }));
  if (!cached) return null;
  try {
    return (await cached.json()) as T;
  } catch {
    return null;
  }
}

async function fetchCricApiWithAdaptiveCache(
  endpoint: string,
  params: Record<string, string>,
  apiKey: string,
  ctx: ExecutionContext,
  ttlResolver: (data: any) => number
): Promise<{ data: any; fromStale: boolean }> {
  const qs = new URLSearchParams(params).toString();
  const freshUrl = `https://cache.cric-score.internal/cd/${endpoint}?${qs}`;
  const staleUrl = `https://stale.cric-score.internal/cd/${endpoint}?${qs}`;

  const fresh = await getCached(freshUrl);
  if (fresh) return { data: fresh, fromStale: false };

  const upstream = new URL(`${CRICAPI_BASE}/${endpoint}`);
  upstream.searchParams.set("apikey", apiKey);
  for (const [k, v] of Object.entries(params)) {
    upstream.searchParams.set(k, v);
  }

  try {
    const res = await fetch(upstream.toString());
    const data = (await res.json()) as any;
    if (res.ok && data?.status === "success") {
      const ttl = ttlResolver(data);
      await putCached(freshUrl, data, ttl, ctx);
      await putCached(staleUrl, data, STALE_CACHE_TTL_SECONDS, ctx);
      return { data, fromStale: false };
    }
    const stale = await getCached(staleUrl);
    if (stale) return { data: stale, fromStale: true };
    return { data, fromStale: false };
  } catch {
    const stale = await getCached(staleUrl);
    if (stale) return { data: stale, fromStale: true };
    return { data: { status: "failure", reason: "Upstream network error" }, fromStale: false };
  }
}

function pickTeams(match: CricMatch): { bat: string; bow: string } {
  const t0 = match.teams?.[0];
  const t1 = match.teams?.[1];
  const lastInning = match.score?.[match.score.length - 1]?.inning?.toLowerCase() || "";
  if (t0 && t1) {
    if (lastInning.includes(t1.toLowerCase()) && !lastInning.includes(t0.toLowerCase())) {
      return { bat: shortName(t1, match.teamInfo), bow: shortName(t0, match.teamInfo) };
    }
    return { bat: shortName(t0, match.teamInfo), bow: shortName(t1, match.teamInfo) };
  }
  return {
    bat: (match.teamInfo?.[0]?.shortname || "T1").toUpperCase(),
    bow: (match.teamInfo?.[1]?.shortname || "T2").toUpperCase(),
  };
}

function normalizeMatchSummary(m: CricMatch) {
  const { bat, bow } = pickTeams(m);
  return {
    id: m.id,
    name: m.name,
    matchType: m.matchType || "",
    status: m.status || "",
    venue: m.venue || "",
    dateTimeGMT: m.dateTimeGMT || "",
    live: Boolean(m.matchStarted && !m.matchEnded),
    ended: Boolean(m.matchEnded),
    bat,
    bow,
    teams: (m.teamInfo || []).map((t) => ({
      name: t.name,
      shortname: shortName(t.name, m.teamInfo),
    })),
    score: (m.score || []).map((s) => ({
      r: s.r ?? 0,
      w: s.w ?? 0,
      o: s.o ?? 0,
      inning: s.inning || "",
    })),
    fantasyEnabled: Boolean(m.fantasyEnabled),
    bbbEnabled: Boolean(m.bbbEnabled),
  };
}

function buildNormalizedScore(match: CricMatch, scorecardData: any, source: string, quota?: QuotaInfo) {
  const { bat, bow } = pickTeams(match);
  const scores = match.score || [];
  const currentInn = scores[scores.length - 1];
  const runs = currentInn?.r ?? 0;
  const wkts = currentInn?.w ?? 0;
  const balls = oversToBalls(currentInn?.o);

  const mt = (match.matchType || "").toLowerCase();
  const maxBalls = mt.includes("odi") ? 300 : mt.includes("t20") ? 120 : 0;
  const target = scores.length >= 2 && maxBalls > 0 ? (scores[0]?.r ?? 0) + 1 : 0;

  let batters: string[] = [];
  let r: number[] = [];
  let b: number[] = [];
  let bowlers: string[] = [];
  let bo: number[] = [];

  const innings: ScorecardInning[] = scorecardData?.scorecard || [];
  const activeInn = innings[innings.length - 1];
  if (activeInn) {
    const battingRows = activeInn.batting || [];
    const notOut = battingRows.filter(
      (row) =>
        !row.dismissal ||
        row["dismissal-text"]?.toLowerCase().includes("not out") ||
        row["dismissal-text"]?.toLowerCase().includes("batting")
    );
    const chosenBatters = (notOut.length >= 2 ? notOut : battingRows).slice(0, 2);
    batters = chosenBatters.map((row) => shortPlayer(row.batsman?.name));
    r = chosenBatters.map((row) => row.r ?? 0);
    b = chosenBatters.map((row) => row.b ?? 0);

    const bowlingRows = activeInn.bowling || [];
    const chosenBowlers = bowlingRows.slice(-2);
    bowlers = chosenBowlers.map((row) => shortPlayer(row.bowler?.name));
    bo = chosenBowlers.flatMap((row) => [row.w ?? 0, row.r ?? 0, oversToBalls(row.o)]);
  }

  return {
    matchId: match.id,
    name: match.name,
    bat,
    bow,
    target,
    maxBalls,
    live: Boolean(match.matchStarted && !match.matchEnded),
    ended: Boolean(match.matchEnded),
    statusText: match.status || "",
    runs,
    wkts,
    balls,
    on: 0,
    last: bowlers.length > 0 ? bowlers.length - 1 : 0,
    batters,
    r,
    b,
    bowlers,
    bo,
    cur: [] as string[],
    prev: [] as string[],
    source,
    quota,
    updatedAt: Date.now(),
  };
}

// --- Sportmonks fallback provider ---

function dateRange(daysBack = 2, daysAhead = 1): string {
  const now = new Date();
  const start = new Date(now.getTime() - daysBack * 86400_000);
  const end = new Date(now.getTime() + daysAhead * 86400_000);
  return `${start.toISOString().slice(0, 10)},${end.toISOString().slice(0, 10)}`;
}

async function fetchSportmonksMatches(apiKey: string, ctx: ExecutionContext) {
  const freshUrl = "https://cache.cric-score.internal/sm/matches";
  const staleUrl = "https://stale.cric-score.internal/sm/matches";
  const cached = await getCached<any[]>(freshUrl);
  if (cached) return { matches: cached, fromStale: false };

  try {
    const url = `${SPORTMONKS_BASE}/fixtures?filter[starts_between]=${dateRange()}&include=localteam,visitorteam,runs&api_token=${encodeURIComponent(apiKey)}`;
    const res = await fetch(url);
    const json = (await res.json()) as any;
    const rows = Array.isArray(json?.data) ? json.data : [];
    const normalized = rows.map((f: any) => {
      const local = f.localteam || {};
      const visitor = f.visitorteam || {};
      const runs = Array.isArray(f.runs) ? f.runs : [];
      const lastRun = runs[runs.length - 1];
      const batIsVisitor = lastRun && lastRun.team_id === visitor.id;
      const bat = ((batIsVisitor ? visitor.code : local.code) || "T1").toUpperCase();
      const bow = ((batIsVisitor ? local.code : visitor.code) || "T2").toUpperCase();
      const isLive = Boolean(f.live);
      const isEnded = f.status === "Finished" || f.status === "Aban." || f.status === "Cancl.";
      return {
        id: `sm-${f.id}`,
        name: `${local.name || bat} vs ${visitor.name || bow} • ${f.round || f.type || "Match"}`,
        matchType: (f.type || "").toLowerCase(),
        status: f.note || f.status || "",
        venue: "",
        dateTimeGMT: f.starting_at || "",
        live: isLive,
        ended: isEnded,
        bat,
        bow,
        teams: [
          { name: local.name || bat, shortname: (local.code || bat).toUpperCase() },
          { name: visitor.name || bow, shortname: (visitor.code || bow).toUpperCase() },
        ],
        score: runs.map((r: any) => ({
          r: r.score ?? 0,
          w: r.wickets ?? 0,
          o: r.overs ?? 0,
          inning: r.team_id === visitor.id ? (visitor.code || bow) : (local.code || bat),
        })),
        fantasyEnabled: true,
        bbbEnabled: false,
      };
    });

    const hasLive = normalized.some((m: any) => m.live);
    const ttl = hasLive ? LIVE_CACHE_TTL_SECONDS : IDLE_CACHE_TTL_SECONDS;
    if (normalized.length > 0) {
      await putCached(freshUrl, normalized, ttl, ctx);
      await putCached(staleUrl, normalized, STALE_CACHE_TTL_SECONDS, ctx);
    }
    return { matches: normalized, fromStale: false };
  } catch {
    const stale = await getCached<any[]>(staleUrl);
    if (stale) return { matches: stale, fromStale: true };
    return { matches: [], fromStale: false };
  }
}

async function fetchSportmonksScore(fixtureId: string, apiKey: string, ctx: ExecutionContext) {
  const id = fixtureId.replace(/^sm-/, "");
  const freshUrl = `https://cache.cric-score.internal/sm/score/${id}`;
  const staleUrl = `https://stale.cric-score.internal/sm/score/${id}`;
  const cached = await getCached(freshUrl);
  if (cached) return cached;

  const url = `${SPORTMONKS_BASE}/fixtures/${encodeURIComponent(id)}?include=localteam,visitorteam,runs,batting.batsman,bowling.bowler&api_token=${encodeURIComponent(apiKey)}`;
  const res = await fetch(url);
  const json = (await res.json()) as any;
  const f = json?.data;
  if (!f) throw new Error("Sportmonks fixture not found");

  const local = f.localteam || {};
  const visitor = f.visitorteam || {};
  const runs = Array.isArray(f.runs) ? f.runs : [];
  const lastRun = runs[runs.length - 1];
  const batIsVisitor = lastRun && lastRun.team_id === visitor.id;
  const bat = ((batIsVisitor ? visitor.code : local.code) || "T1").toUpperCase();
  const bow = ((batIsVisitor ? local.code : visitor.code) || "T2").toUpperCase();
  const mt = (f.type || "").toLowerCase();
  const maxBalls = mt.includes("odi") ? 300 : mt.includes("t20") ? 120 : 0;
  const target = runs.length >= 2 && maxBalls > 0 ? (runs[0]?.score ?? 0) + 1 : 0;

  const batting = (Array.isArray(f.batting) ? f.batting : []).slice(-2);
  const bowling = (Array.isArray(f.bowling) ? f.bowling : []).slice(-2);

  const normalized = {
    matchId: `sm-${f.id}`,
    name: `${local.name || bat} vs ${visitor.name || bow}`,
    bat,
    bow,
    target,
    maxBalls,
    live: Boolean(f.live),
    ended: f.status === "Finished",
    statusText: f.note || f.status || "",
    runs: lastRun?.score ?? 0,
    wkts: lastRun?.wickets ?? 0,
    balls: oversToBalls(lastRun?.overs),
    on: 0,
    last: bowling.length > 0 ? bowling.length - 1 : 0,
    batters: batting.map((x: any) => shortPlayer(x.batsman?.fullname)),
    r: batting.map((x: any) => x.score ?? 0),
    b: batting.map((x: any) => x.ball ?? 0),
    bowlers: bowling.map((x: any) => shortPlayer(x.bowler?.fullname)),
    bo: bowling.flatMap((x: any) => [x.wickets ?? 0, x.runs ?? 0, oversToBalls(x.overs)]),
    cur: [] as string[],
    prev: [] as string[],
    source: "sportmonks",
    updatedAt: Date.now(),
  };

  const ttl = normalized.live ? LIVE_CACHE_TTL_SECONDS : IDLE_CACHE_TTL_SECONDS;
  await putCached(freshUrl, normalized, ttl, ctx);
  await putCached(staleUrl, normalized, STALE_CACHE_TTL_SECONDS, ctx);
  return normalized;
}

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const url = new URL(request.url);

    if (url.pathname === "/health") {
      return jsonResponse({
        ok: true,
        providers: {
          cricketdata: Boolean(env.CRICKETDATA_API_KEY),
          sportmonks: Boolean(env.SPORTMONKS_API_KEY),
        },
        caching: {
          liveSeconds: LIVE_CACHE_TTL_SECONDS,
          idleSeconds: IDLE_CACHE_TTL_SECONDS,
        },
      });
    }

    // Direct Sportmonks lookup for sm-* match IDs
    const requestedMatchId = url.searchParams.get("matchId")?.trim();
    if (url.pathname === "/score" && requestedMatchId?.startsWith("sm-") && env.SPORTMONKS_API_KEY) {
      try {
        const sc = await fetchSportmonksScore(requestedMatchId, env.SPORTMONKS_API_KEY, ctx);
        return jsonResponse(sc, 200, sc.live ? LIVE_CACHE_TTL_SECONDS : IDLE_CACHE_TTL_SECONDS);
      } catch (err: any) {
        return jsonResponse({ error: err?.message || "Sportmonks error" }, 502);
      }
    }

    let source = "cricketdata";
    let quota: QuotaInfo | undefined;
    let matches: CricMatch[] = [];
    let hasLive = false;

    // 1. Primary: CricketData.org (with adaptive cache + stale fallback)
    if (env.CRICKETDATA_API_KEY) {
      const cd = await fetchCricApiWithAdaptiveCache(
        "currentMatches",
        { offset: "0" },
        env.CRICKETDATA_API_KEY,
        ctx,
        (d) => {
          const list: CricMatch[] = d?.data || [];
          return list.some((m) => m.matchStarted && !m.matchEnded)
            ? LIVE_CACHE_TTL_SECONDS
            : IDLE_CACHE_TTL_SECONDS;
        }
      );

      if (cd.data?.info) {
        quota = { hitsUsed: cd.data.info.hitsUsed, hitsLimit: cd.data.info.hitsLimit };
      }
      if (cd.data?.status === "success") {
        matches = cd.data.data || [];
        hasLive = matches.some((m) => m.matchStarted && !m.matchEnded);
        if (cd.fromStale) source = "cricketdata-stale";
      }
    }

    // 2. Fallback: Sportmonks if CricketData failed or returned nothing
    if (matches.length === 0 && env.SPORTMONKS_API_KEY) {
      const sm = await fetchSportmonksMatches(env.SPORTMONKS_API_KEY, ctx);
      if (sm.matches.length > 0) {
        source = sm.fromStale ? "sportmonks-stale" : "sportmonks";
        hasLive = sm.matches.some((m: any) => m.live);
        const ttl = hasLive ? LIVE_CACHE_TTL_SECONDS : IDLE_CACHE_TTL_SECONDS;

        if (url.pathname === "/matches") {
          return jsonResponse(
            { matches: sm.matches, source, cacheTtlSeconds: ttl, quota, updatedAt: Date.now() },
            200,
            ttl
          );
        }
        if (url.pathname === "/score") {
          const picked =
            sm.matches.find((m: any) => m.live) || sm.matches[0];
          try {
            const sc = await fetchSportmonksScore(picked.id, env.SPORTMONKS_API_KEY, ctx);
            return jsonResponse(sc, 200, ttl);
          } catch (err: any) {
            return jsonResponse({ error: err?.message || "Sportmonks score failed" }, 502);
          }
        }
      }
    }

    if (matches.length === 0) {
      return jsonResponse({ error: "No cricket data available from configured providers" }, 502);
    }

    const ttl = hasLive ? LIVE_CACHE_TTL_SECONDS : IDLE_CACHE_TTL_SECONDS;

    if (url.pathname === "/matches") {
      return jsonResponse(
        {
          matches: matches.map(normalizeMatchSummary),
          source,
          cacheTtlSeconds: ttl,
          quota,
          updatedAt: Date.now(),
        },
        200,
        ttl
      );
    }

    if (url.pathname === "/score") {
      const team = url.searchParams.get("team")?.trim().toLowerCase();
      let match: CricMatch | undefined;

      if (requestedMatchId) {
        match = matches.find((m) => m.id === requestedMatchId);
      } else if (team) {
        const teamMatches = matches.filter(
          (m) =>
            m.teams?.some((t) => t.toLowerCase().includes(team)) ||
            m.teamInfo?.some(
              (ti) =>
                ti.name.toLowerCase().includes(team) ||
                ti.shortname?.toLowerCase() === team
            )
        );
        match = teamMatches.find((m) => m.matchStarted && !m.matchEnded) || teamMatches[0];
      } else {
        match = matches.find((m) => m.matchStarted && !m.matchEnded) || matches[0];
      }

      if (!match) {
        return jsonResponse({ error: "No matching cricket match found" }, 404);
      }

      let scorecardData: any = null;
      if (match.fantasyEnabled && env.CRICKETDATA_API_KEY) {
        const matchIsLive = Boolean(match.matchStarted && !match.matchEnded);
        const sc = await fetchCricApiWithAdaptiveCache(
          "match_scorecard",
          { id: match.id },
          env.CRICKETDATA_API_KEY,
          ctx,
          () => (matchIsLive ? LIVE_CACHE_TTL_SECONDS : IDLE_CACHE_TTL_SECONDS)
        );
        if (sc.data?.status === "success") {
          scorecardData = sc.data.data;
        }
      }

      return jsonResponse(buildNormalizedScore(match, scorecardData, source, quota), 200, ttl);
    }

    return jsonResponse(
      { error: "Not found. Use /health, /matches, or /score?matchId=... or /score?team=..." },
      404
    );
  },
};
