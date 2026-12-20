export interface Env {
  CRICKETDATA_API_KEY: string;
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

const API_BASE = "https://api.cricapi.com/v1";
const CACHE_TTL_SECONDS = 20;

function jsonResponse(data: unknown, status = 200, cacheSeconds = 0): Response {
  const headers: Record<string, string> = {
    "Content-Type": "application/json; charset=utf-8",
    "Access-Control-Allow-Origin": "*",
  };
  if (cacheSeconds > 0) {
    headers["Cache-Control"] = `public, max-age=${cacheSeconds}`;
  } else {
    headers["Cache-Control"] = "no-store";
  }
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
  const found = teamInfo?.find(
    (t) => t.name.toLowerCase() === name.toLowerCase()
  );
  if (found?.shortname) return found.shortname.toUpperCase().slice(0, 5);
  return name.replace(/[^A-Za-z]/g, "").toUpperCase().slice(0, 3) || "TBD";
}

function shortPlayer(name: string | undefined): string {
  if (!name) return "";
  const parts = name.trim().split(/\s+/);
  return parts[parts.length - 1] || name;
}

async function fetchCricApiCached(
  endpoint: string,
  params: Record<string, string>,
  apiKey: string,
  ctx: ExecutionContext
): Promise<any> {
  const cacheUrl = new URL(`https://cache.cric-score.internal/${endpoint}`);
  for (const [k, v] of Object.entries(params)) {
    cacheUrl.searchParams.set(k, v);
  }
  const cacheKey = new Request(cacheUrl.toString(), { method: "GET" });
  const cache = caches.default;

  const cached = await cache.match(cacheKey);
  if (cached) {
    return cached.json();
  }

  const upstream = new URL(`${API_BASE}/${endpoint}`);
  upstream.searchParams.set("apikey", apiKey);
  for (const [k, v] of Object.entries(params)) {
    upstream.searchParams.set(k, v);
  }

  const res = await fetch(upstream.toString());
  const data = await res.json();

  if (res.ok && (data as any)?.status === "success") {
    const toCache = new Response(JSON.stringify(data), {
      headers: {
        "Content-Type": "application/json",
        "Cache-Control": `public, max-age=${CACHE_TTL_SECONDS}`,
      },
    });
    ctx.waitUntil(cache.put(cacheKey, toCache));
  }

  return data;
}

function pickTeams(match: CricMatch): { bat: string; bow: string } {
  const t0 = match.teams?.[0];
  const t1 = match.teams?.[1];
  const lastInning = match.score?.[match.score.length - 1]?.inning?.toLowerCase() || "";
  if (t0 && t1) {
    if (lastInning.includes(t1.toLowerCase()) && !lastInning.includes(t0.toLowerCase())) {
      return {
        bat: shortName(t1, match.teamInfo),
        bow: shortName(t0, match.teamInfo),
      };
    }
    return {
      bat: shortName(t0, match.teamInfo),
      bow: shortName(t1, match.teamInfo),
    };
  }
  const info0 = match.teamInfo?.[0]?.shortname || "T1";
  const info1 = match.teamInfo?.[1]?.shortname || "T2";
  return { bat: info0.toUpperCase(), bow: info1.toUpperCase() };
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

function buildNormalizedScore(match: CricMatch, scorecardData: any) {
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
    bo = chosenBowlers.flatMap((row) => [
      row.w ?? 0,
      row.r ?? 0,
      oversToBalls(row.o),
    ]);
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
    updatedAt: Date.now(),
  };
}

export default {
  async fetch(
    request: Request,
    env: Env,
    ctx: ExecutionContext
  ): Promise<Response> {
    if (!env.CRICKETDATA_API_KEY) {
      return jsonResponse({ error: "CRICKETDATA_API_KEY is not configured" }, 500);
    }

    const url = new URL(request.url);

    if (url.pathname === "/health") {
      return jsonResponse({ ok: true });
    }

    const current = await fetchCricApiCached(
      "currentMatches",
      { offset: "0" },
      env.CRICKETDATA_API_KEY,
      ctx
    );

    if (current?.status !== "success") {
      return jsonResponse(
        { error: current?.reason || "Upstream currentMatches failed" },
        502
      );
    }

    const matches: CricMatch[] = current.data || [];

    if (url.pathname === "/matches") {
      return jsonResponse(
        { matches: matches.map(normalizeMatchSummary), updatedAt: Date.now() },
        200,
        CACHE_TTL_SECONDS
      );
    }

    if (url.pathname === "/score") {
      const matchId = url.searchParams.get("matchId")?.trim();
      const team = url.searchParams.get("team")?.trim().toLowerCase();

      let match: CricMatch | undefined;
      if (matchId) {
        match = matches.find((m) => m.id === matchId);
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
        match =
          teamMatches.find((m) => m.matchStarted && !m.matchEnded) ||
          teamMatches[0];
      } else {
        match = matches.find((m) => m.matchStarted && !m.matchEnded) || matches[0];
      }

      if (!match) {
        return jsonResponse({ error: "No matching cricket match found" }, 404);
      }

      let scorecardData: any = null;
      if (match.fantasyEnabled) {
        const sc = await fetchCricApiCached(
          "match_scorecard",
          { id: match.id },
          env.CRICKETDATA_API_KEY,
          ctx
        );
        if (sc?.status === "success") {
          scorecardData = sc.data;
        }
      }

      return jsonResponse(
        buildNormalizedScore(match, scorecardData),
        200,
        CACHE_TTL_SECONDS
      );
    }

    return jsonResponse(
      { error: "Not found. Use /matches or /score?matchId=... or /score?team=..." },
      404
    );
  },
};
