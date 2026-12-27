// Cast lookup through frameapp.cv for catalogue titles that have no TMDB id
// on the phone. The app supplies its already-embedded catalogue key over
// HTTPS to its own domain; the key is used only for this request and is
// never stored or logged. Only an exact title/year/type match is accepted,
// so a similar title cannot lend its cast to the wrong work.
function normTitle(value) {
  return String(value || "").toLowerCase().normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/ı/g, "i").replace(/ß/g, "ss").replace(/æ/g, "ae")
    .replace(/œ/g, "oe").replace(/ø/g, "o").replace(/å/g, "a")
    .replace(/ð/g, "d").replace(/þ/g, "th").replace(/ł/g, "l")
    .replace(/đ/g, "d").replace(/ŋ/g, "n")
    .replace(/ي/g, "ی").replace(/ك/g, "ک").replace(/ة/g, "ه")
    .replace(/[^a-z0-9\u0600-\u06ff\u3040-\u30ff\u4e00-\u9fff\uac00-\ud7af]+/g, " ")
    .trim().replace(/\s+/g, " ");
}

function imageUrl(path) {
  if (!path || !/^\/[A-Za-z0-9._-]+\.(?:jpg|jpeg|png|webp)$/i.test(path)) return "";
  return `https://frameapp.cv/api/box-office-image/w185${path}`;
}

async function tmdbJson(key, path) {
  const separator = path.includes("?") ? "&" : "?";
  const response = await fetch(
    `https://api.themoviedb.org/3/${path}${separator}api_key=${encodeURIComponent(key)}`,
    {
      headers: { Accept: "application/json", "User-Agent": "Frame Cast" },
      signal: AbortSignal.timeout(15000),
      cf: { cacheTtl: 604800, cacheEverything: true },
    });
  if (!response.ok) throw new Error(`tmdb ${response.status}`);
  return response.json();
}

function itemYear(item, isTv) {
  const date = isTv ? item.first_air_date : item.release_date;
  return Number(String(date || "").slice(0, 4)) || 0;
}

async function resolveId(key, params) {
  const { id, imdb, title, originalTitle, englishTitle, year, isTv } = params;
  if (/^\d{1,9}$/.test(id)) return Number(id);
  if (/^tt\d+$/.test(imdb)) {
    const found = await tmdbJson(key,
      `find/${imdb}?language=en-US&external_source=imdb_id`);
    const hit = (isTv ? found.tv_results : found.movie_results)?.[0];
    if (hit?.id) return hit.id;
  }
  const queries = [...new Set([originalTitle, englishTitle, title].filter(Boolean))];
  const wanted = new Set(queries.map(normTitle).filter(Boolean));
  const kind = isTv ? "tv" : "movie";
  for (const query of queries) {
    const searches = await Promise.allSettled(["en-US", "fa-IR"].map((language) =>
      tmdbJson(key,
        `search/${kind}?language=${language}&include_adult=false&query=${encodeURIComponent(query)}`)));
    const byId = new Map();
    for (const search of searches) {
      if (search.status !== "fulfilled") continue;
      for (const item of Array.isArray(search.value.results) ? search.value.results : []) {
        if (!item?.id) continue;
        const names = isTv
          ? [item.name, item.original_name]
          : [item.title, item.original_title];
        const existing = byId.get(item.id);
        if (!existing) byId.set(item.id, { ...item, names });
        else existing.names.push(...names);
      }
    }
    const exact = [...byId.values()].filter((item) =>
      item.names.some((name) => wanted.has(normTitle(name))) &&
      (!year || !itemYear(item, isTv) ||
        Math.abs(itemYear(item, isTv) - year) <= 1));
    if (exact.length === 1) return exact[0].id;
    if (exact.length > 1) {
      const sorted = exact.sort((a, b) =>
        (Number(b.popularity) || 0) - (Number(a.popularity) || 0));
      if ((Number(sorted[0].popularity) || 0) >
          (Number(sorted[1].popularity) || 0) * 3) return sorted[0].id;
      return null;
    }
  }
  return null;
}

function parseCast(cast) {
  const seen = new Set();
  return (Array.isArray(cast) ? cast : [])
    .map((member) => ({
      name: String(member.name || member.original_name || "").trim(),
      photo: imageUrl(member.profile_path),
      order: Number.isFinite(Number(member.order)) ? Number(member.order) : 999,
      episodes: Number(member.total_episode_count) || 0,
    }))
    .filter((member) => member.name && !seen.has(member.name.toLowerCase()) &&
      seen.add(member.name.toLowerCase()))
    .sort((a, b) => b.episodes - a.episodes || a.order - b.order)
    .slice(0, 12)
    .map(({ name, photo }) => ({ name, photo }));
}

export async function buildCast(key, params) {
  const resolvedId = await resolveId(key, params);
  if (!resolvedId) return { tmdbId: null, cast: [] };
  const kind = params.isTv ? "tv" : "movie";
  const paths = params.isTv
    ? [`tv/${resolvedId}/aggregate_credits?language=en-US`,
       `tv/${resolvedId}/credits?language=en-US`]
    : [`movie/${resolvedId}/credits?language=en-US`];
  for (const path of paths) {
    try {
      const credits = await tmdbJson(key, path);
      const cast = parseCast(credits.cast);
      if (cast.length) return { tmdbId: resolvedId, cast };
    } catch (_) { /* try the next credits shape */ }
  }
  return { tmdbId: resolvedId, cast: [] };
}

export async function onRequestGet({ request, env }) {
  const url = new URL(request.url);
  const params = {
    id: (url.searchParams.get("id") || "").trim().replace(/^tmdb/, ""),
    imdb: (url.searchParams.get("imdb") || "").trim(),
    title: (url.searchParams.get("title") || "").trim().slice(0, 160),
    originalTitle: (url.searchParams.get("originalTitle") || "").trim().slice(0, 160),
    englishTitle: (url.searchParams.get("englishTitle") || "").trim().slice(0, 160),
    year: Number(url.searchParams.get("year")) || 0,
    isTv: url.searchParams.get("isTv") === "1",
  };
  if (!params.id && !params.imdb && !params.title &&
      !params.originalTitle && !params.englishTitle) {
    return Response.json({ ok: false, error: "bad_request" }, { status: 400 });
  }
  const key = request.headers.get("x-frame-tmdb-key") || env?.TMDB_API_KEY || "";
  if (!key) return Response.json({ ok: false, error: "key_missing" }, { status: 400 });
  try {
    const result = await buildCast(key, params);
    return Response.json({ ok: true, ...result }, {
      headers: {
        "Cache-Control": result.cast.length
          ? "public, max-age=604800, stale-while-revalidate=86400" : "no-store",
        "Access-Control-Allow-Origin": "*",
      },
    });
  } catch (_) {
    return Response.json({ ok: false, error: "cast_unavailable" },
      { status: 502, headers: { "Cache-Control": "no-store" } });
  }
}
