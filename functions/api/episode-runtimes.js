// Exact per-episode runtimes through frameapp.cv. The app supplies its
// already-embedded catalogue key over HTTPS to its own domain; the key is
// used only for this request and is never stored or logged. Ambiguous title
// matches return no runtimes rather than a guessed duration.
function normTitle(value) {
  return String(value || "").toLowerCase().normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/[^a-z0-9\u0600-\u06ff]+/g, " ").trim();
}

async function tmdbJson(key, path) {
  const separator = path.includes("?") ? "&" : "?";
  const response = await fetch(
    `https://api.themoviedb.org/3/${path}${separator}api_key=${encodeURIComponent(key)}`,
    {
      headers: { Accept: "application/json", "User-Agent": "Frame/7.16" },
      signal: AbortSignal.timeout(15000),
      cf: { cacheTtl: 21600, cacheEverything: true },
    });
  if (!response.ok) throw new Error(`tmdb ${response.status}`);
  return response.json();
}

async function resolveShowId(key, { imdb, title, originalTitle, englishTitle, year }) {
  if (/^tt\d+$/.test(imdb)) {
    const found = await tmdbJson(key,
      `find/${imdb}?language=fa-IR&external_source=imdb_id`);
    const hit = Array.isArray(found.tv_results) ? found.tv_results[0] : null;
    if (hit?.id) return hit.id;
  }
  const queries = [...new Set([originalTitle, englishTitle, title].filter(Boolean))];
  const wanted = new Set(queries.map(normTitle).filter(Boolean));
  for (const query of queries) {
    const searches = await Promise.allSettled(["fa-IR", "en-US"].map((language) =>
      tmdbJson(key,
        `search/tv?language=${language}&include_adult=false&query=${encodeURIComponent(query)}`)));
    const byId = new Map();
    for (const search of searches) {
      if (search.status !== "fulfilled") continue;
      for (const item of Array.isArray(search.value.results) ? search.value.results : []) {
        if (!item?.id) continue;
        const existing = byId.get(item.id);
        if (!existing) byId.set(item.id, { ...item, names: [item.name, item.original_name] });
        else existing.names.push(item.name, item.original_name);
      }
    }
    const results = [...byId.values()];
    const exact = results.filter((item) =>
      (item.names || [item.name, item.original_name])
        .some((name) => wanted.has(normTitle(name))) &&
      (!year || !item.first_air_date ||
        Math.abs(Number(String(item.first_air_date).slice(0, 4)) - year) <= 1));
    if (exact.length === 1) return exact[0].id;
    if (exact.length > 1) {
      const sorted = exact.sort((a, b) =>
        (Number(b.popularity) || 0) - (Number(a.popularity) || 0));
      // Only accept a clear winner; otherwise no duration is safer than a
      // duration from the wrong series.
      if ((Number(sorted[0].popularity) || 0) >
          (Number(sorted[1].popularity) || 0) * 3) return sorted[0].id;
      return null;
    }
  }
  return null;
}

export async function buildEpisodeRuntimes(key, params) {
  const showId = await resolveShowId(key, params);
  if (!showId) return { showId: null, episodes: [] };
  const season = await tmdbJson(key,
    `tv/${showId}/season/${params.season}?language=fa-IR`);
  const episodes = (Array.isArray(season.episodes) ? season.episodes : [])
    .map((episode) => ({
      number: Number(episode.episode_number) || 0,
      runtimeMin: Number(episode.runtime) || 0,
      name: episode.name || "",
      overview: episode.overview || "",
      rating: Number(episode.vote_average) || 0,
    }))
    .filter((episode) => episode.number > 0);
  return { showId, episodes };
}

export async function onRequestGet({ request, env }) {
  const url = new URL(request.url);
  const season = Number(url.searchParams.get("season"));
  const title = (url.searchParams.get("title") || "").trim().slice(0, 160);
  const originalTitle = (url.searchParams.get("originalTitle") || "")
    .trim().slice(0, 160);
  const englishTitle = (url.searchParams.get("englishTitle") || "")
    .trim().slice(0, 160);
  const imdb = (url.searchParams.get("imdb") || "").trim();
  const year = Number(url.searchParams.get("year")) || 0;
  if (!Number.isInteger(season) || season < 1 || season > 100 ||
      (!title && !originalTitle && !englishTitle && !imdb)) {
    return Response.json({ ok: false, error: "bad_request" }, { status: 400 });
  }
  const key = request.headers.get("x-frame-tmdb-key") || env?.TMDB_API_KEY || "";
  if (!key) {
    return Response.json({ ok: false, error: "key_missing" }, { status: 400 });
  }
  try {
    const result = await buildEpisodeRuntimes(key,
      { imdb, title, originalTitle, englishTitle, year, season });
    return Response.json({
      ok: true,
      season,
      fetchedAt: Date.now(),
      ...result,
    }, {
      headers: {
        "Cache-Control": "public, max-age=21600, stale-while-revalidate=86400",
        "Access-Control-Allow-Origin": "*",
      },
    });
  } catch (_) {
    return Response.json(
      { ok: false, error: "episode_runtimes_unavailable" },
      { status: 502, headers: { "Cache-Control": "no-store" } });
  }
}
