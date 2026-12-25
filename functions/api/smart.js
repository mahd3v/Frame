// Frame smart gateway: taste recommendations, related titles, smart search
// and title detail run on frameapp.cv so Iranian internet needs no VPN.
// The phone sends only the taste/intent fields needed for one answer; nothing
// is stored or logged, edge cache keys are SHA-256 hashes of the parameters,
// and the user's optional AI key never passes through here (intent parsing
// stays on the phone). Images are rewritten to the Frame domain at the same
// full sizes the app already uses (poster w500, backdrop w1280, cast w185).

const GENRES = {
  "اکشن": [28, 10759], "ماجراجویی": [12, 10759], "انیمیشن": [16, 16],
  "کمدی": [35, 35], "جنایی": [80, 80], "مستند": [99, 99], "درام": [18, 18],
  "خانوادگی": [10751, 10751], "فانتزی": [14, 10765], "تاریخی": [36, 36],
  "ترسناک": [27, 9648], "معمایی": [9648, 9648], "عاشقانه": [10749, 18],
  "علمی‌تخیلی": [878, 10765], "هیجانی": [53, 9648], "جنگی": [10752, 10768],
  "وسترن": [37, 37], "موزیکال": [10402, 10764],
};
const MOOD_GENRES = {
  "پرهیجان": ["اکشن", "هیجانی"], "خنده‌دار": ["کمدی"],
  "احساسی": ["درام", "عاشقانه"], "تاریک و سنگین": ["درام", "جنایی", "معمایی"],
  "خانوادگی": ["خانوادگی"],
};
const TYPES = { "فیلم": "MOVIE", "سریال": "TV", "انیمه": "ANIME" };

function imageUrl(size, path) {
  if (!path || !/^\/[A-Za-z0-9._-]+\.(?:jpg|jpeg|png|webp)$/i.test(path)) return "";
  return `https://frameapp.cv/api/box-office-image/${size}${path}`;
}

function movieFromTmdb(item, isTv) {
  const title = item.title || item.name || item.original_title || item.original_name || "";
  if (!item.id || !title) return null;
  const originalTitle = item.original_title || item.original_name || "";
  return {
    id: `tmdb${item.id}`,
    title,
    year: Number(String(item.release_date || item.first_air_date || "").slice(0, 4)) || 0,
    rating: Number(item.vote_average) || 0,
    poster: imageUrl("w500", item.poster_path),
    backdrop: imageUrl("w1280", item.backdrop_path),
    overview: item.overview || "",
    genres: Array.isArray(item.genres) ? item.genres.map((g) => g.name).filter(Boolean) : [],
    imdb: item.imdb_id || item.external_ids?.imdb_id || "",
    runtime: Number(item.runtime) || 0,
    isTv: !!isTv,
    trailer: "",
    popularity: Number(item.popularity) || 0,
    originalTitle,
    englishTitle: /[A-Za-z]/.test(title) && !/[\u0600-\u06FF]/.test(title) ? title : "",
    genreIds: Array.isArray(item.genre_ids) ? item.genre_ids.filter((n) => n > 0) :
      Array.isArray(item.genres) ? item.genres.map((g) => g.id).filter((n) => n > 0) : [],
    originalLanguage: item.original_language || "",
  };
}

async function tmdbJson(key, path) {
  const separator = path.includes("?") ? "&" : "?";
  const response = await fetch(
    `https://api.themoviedb.org/3/${path}${separator}api_key=${encodeURIComponent(key)}`,
    {
      headers: { Accept: "application/json", "User-Agent": "Frame Smart" },
      signal: AbortSignal.timeout(15000),
      cf: { cacheTtl: 21600, cacheEverything: true },
    });
  if (!response.ok) throw new Error(`tmdb ${response.status}`);
  return response.json();
}

async function tmdbList(key, path, isTv) {
  try {
    const data = await tmdbJson(key, path);
    return (Array.isArray(data.results) ? data.results : [])
      .map((item) => movieFromTmdb(item, isTv)).filter(Boolean);
  } catch (_) {
    return [];
  }
}

function discover(key, isTv, params) {
  const sort = params.includes("sort_by=") ? "" : "&sort_by=popularity.desc";
  const votes = params.includes("vote_count") ? "" : "&vote_count.gte=50";
  return tmdbList(key,
    `discover/${isTv ? "tv" : "movie"}?language=fa-IR${sort}${votes}${params}`, isTv);
}

async function recommendations(key, id, isTv) {
  const out = new Map();
  for (const path of ["recommendations", "similar"]) {
    const list = await tmdbList(key,
      `${isTv ? "tv" : "movie"}/${id}/${path}?language=fa-IR`, isTv);
    for (const m of list) if (m.id !== `tmdb${id}` && !out.has(m.id)) out.set(m.id, m);
    if (out.size >= 20) break;
  }
  return [...out.values()];
}

async function searchAll(key, q) {
  const enc = encodeURIComponent(q.trim());
  const jobs = [];
  for (const lang of ["fa-IR", "en-US"]) {
    jobs.push([`search/multi?language=${lang}&query=${enc}&include_adult=false`, null]);
    jobs.push([`search/movie?language=${lang}&query=${enc}&include_adult=false`, false]);
    jobs.push([`search/tv?language=${lang}&query=${enc}&include_adult=false`, true]);
  }
  const lists = await Promise.all(jobs.map(async ([path, tv]) => {
    try {
      const data = await tmdbJson(key, path);
      return (Array.isArray(data.results) ? data.results : [])
        .filter((item) => item.media_type !== "person")
        .map((item) => movieFromTmdb(item, tv ?? item.media_type === "tv"))
        .filter(Boolean);
    } catch (_) { return []; }
  }));
  const merged = new Map();
  for (const m of lists.flat()) {
    const k = `${m.isTv}:${m.id}`;
    const old = merged.get(k);
    merged.set(k, old ? {
      ...old,
      title: old.title || m.title, poster: old.poster || m.poster,
      backdrop: old.backdrop || m.backdrop, overview: old.overview || m.overview,
      popularity: Math.max(old.popularity, m.popularity),
      originalTitle: old.originalTitle || m.originalTitle,
      genreIds: old.genreIds.length ? old.genreIds : m.genreIds,
      originalLanguage: old.originalLanguage || m.originalLanguage,
    } : m);
  }
  const nq = normTitle(q);
  const score = (m) => {
    if (!nq) return 1;
    const titles = [m.title, m.originalTitle].map(normTitle).filter(Boolean);
    if (titles.some((t) => t === nq)) return 4;
    if (titles.some((t) => t.startsWith(nq))) return 3;
    if (titles.some((t) => t.includes(nq))) return 2;
    return 1;
  };
  return [...merged.values()].sort((a, b) =>
    score(b) - score(a) || b.popularity - a.popularity ||
    b.year - a.year || b.rating - a.rating).slice(0, 60);
}

function normTitle(value) {
  return String(value || "").toLowerCase().normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/ı/g, "i").replace(/ß/g, "ss").replace(/æ/g, "ae")
    .replace(/œ/g, "oe").replace(/ø/g, "o").replace(/å/g, "a")
    .replace(/ð/g, "d").replace(/þ/g, "th").replace(/ł/g, "l").replace(/đ/g, "d")
    .replace(/[^a-z0-9\u0600-\u06ff]+/g, " ").trim();
}

// ---------- shared intent logic (mirrors the app's Smart.kt) ----------

function genreId(genre, isTv) {
  const ids = GENRES[genre];
  return ids ? ids[isTv ? 1 : 0] : 0;
}

function matchesIntent(movie, intent, tasteMode) {
  if (intent.type === "ANIME") {
    if (!movie.genreIds.includes(16)) return false;
    if (movie.originalLanguage && movie.originalLanguage !== "ja") return false;
  }
  if (intent.type === "MOVIE" && movie.isTv) return false;
  if (intent.type === "TV" && !movie.isTv) return false;
  if (intent.language && movie.originalLanguage &&
      movie.originalLanguage !== intent.language) return false;
  if (intent.yearFrom > 0 && movie.year > 0 && movie.year < intent.yearFrom) return false;
  if (intent.yearTo > 0 && movie.year > intent.yearTo) return false;
  if (tasteMode) {
    const wanted = intent.genres.filter((g) => g !== "انیمیشن");
    if (wanted.length && movie.genreIds.length &&
        !wanted.some((g) => movie.genreIds.includes(genreId(g, movie.isTv)))) return false;
  } else {
    for (const g of intent.genres) {
      if (movie.genreIds.length && !movie.genreIds.includes(genreId(g, movie.isTv))) return false;
    }
    if (intent.minRating > 0 && movie.rating > 0.1 &&
        movie.rating < intent.minRating - 0.5) return false;
  }
  return true;
}

function relevance(movie, intent, votes) {
  let score = votes * 10 + (Number.isFinite(movie.rating) ? movie.rating : 0);
  for (const g of intent.genres) {
    if (movie.genreIds.includes(genreId(g, movie.isTv))) score += 3;
  }
  if (intent.type === "ANIME" && movie.genreIds.includes(16)) score += 5;
  return score;
}

function dedupe(picks, exclude, limit) {
  const byKey = new Map();
  for (const pick of picks) {
    const k = `${pick.movie.isTv}:${pick.movie.id}`;
    if (exclude.has(k)) continue;
    const old = byKey.get(k);
    if (old) old.votes += 1;
    else byKey.set(k, { ...pick, votes: 1 });
  }
  return [...byKey.values()].sort((a, b) => b.votes - a.votes).slice(0, limit);
}

function discoverParams(intent, isTv, orGenres) {
  let params = "";
  const ids = [...new Set(intent.genres.map((g) => genreId(g, isTv)).filter(Boolean))];
  if (ids.length) params += `&with_genres=${ids.join(orGenres ? "|" : ",")}`;
  if (intent.language) params += `&with_original_language=${intent.language}`;
  const field = isTv ? "first_air_date" : "primary_release_date";
  if (intent.yearFrom > 0) params += `&${field}.gte=${intent.yearFrom}-01-01`;
  if (intent.yearTo > 0) params += `&${field}.lte=${intent.yearTo}-12-31`;
  if (!orGenres && intent.minRating > 0) params += `&vote_average.gte=${intent.minRating}`;
  return params;
}

// ---------- taste recommendations ----------

function tasteGenres(taste) {
  return [...new Set([...taste.genres,
    ...taste.moods.flatMap((m) => MOOD_GENRES[m] || [])])];
}

function tasteIntents(taste) {
  const genres = tasteGenres(taste);
  const types = taste.types.length ? taste.types : ["MOVIE", "TV"];
  const year = new Date().getUTCFullYear();
  const yearFrom = taste.freshness === "new" ? year - 3 : 0;
  const yearTo = taste.freshness === "classic" ? 2000 : 0;
  const perType = types.map((type) => {
    const langs = type === "ANIME" ? ["ja"]
      : taste.languages.length ? taste.languages : [""];
    return langs.map((language) => ({
      type,
      genres: type === "ANIME" ? [...new Set(["انیمیشن", ...genres])] : genres,
      language, yearFrom, yearTo, minRating: 0,
    }));
  });
  const out = [];
  let idx = 0;
  while (out.length < 6 && perType.some((list) => idx < list.length)) {
    for (const list of perType) {
      if (idx < list.length && out.length < 6) out.push(list[idx]);
    }
    idx++;
  }
  return out;
}

function tasteReason(movie, taste) {
  const shared = tasteGenres(taste)
    .filter((g) => movie.genreIds.includes(genreId(g, movie.isTv)));
  if (shared.length) return `چون ${shared.slice(0, 2).join(" و ")} دوست داری`;
  if (taste.moods.length) return `مطابق حال‌وهوای ${taste.moods[0]}`;
  return "بر اساس سلیقه‌ات";
}

async function buildTaste(key, taste, seeds, exclude) {
  const intents = taste.empty ? [] : tasteIntents(taste);
  const jobs = [];
  for (const intent of intents) {
    jobs.push((async () => {
      const isTv = intent.type !== "MOVIE";
      const list = await discover(key, isTv, discoverParams(intent, isTv, true));
      return list.filter((m) => matchesIntent(m, intent, true))
        .map((movie) => ({ movie, reason: tasteReason(movie, taste), seedKey: "" }));
    })());
  }
  for (const seed of seeds) {
    jobs.push((async () => {
      const list = await recommendations(key, seed.id, seed.isTv);
      return list
        .filter((m) => !intents.length || intents.some((i) => matchesIntent(m, i, true)))
        .map((movie) => ({ movie, reason: "", seedKey: `${seed.isTv}:${seed.id}` }));
    })());
  }
  const picks = (await Promise.all(jobs)).flat();
  const deduped = dedupe(picks, exclude, 30);
  const sorted = deduped.sort((a, b) => {
    const best = (pick) => intents.length
      ? Math.max(...intents.map((i) => relevance(pick.movie, i, pick.votes)))
      : pick.votes * 10 + pick.movie.rating;
    return best(b) - best(a) || b.movie.popularity - a.movie.popularity;
  }).slice(0, 18);
  return { picks: sorted };
}

// ---------- smart search (intent parsed on the phone) ----------

async function buildSearch(key, intent) {
  let picks = [];
  if (intent.similarTo) {
    const candidates = await searchAll(key, intent.similarTo);
    const seed = candidates.find((m) =>
      intent.type === "MOVIE" ? !m.isTv :
      intent.type === "TV" || intent.type === "ANIME" ? m.isTv : true)
      || candidates[0];
    if (seed) {
      if (seed.genreIds.includes(16) && seed.originalLanguage === "ja" &&
          intent.type === "ANY") {
        intent = { ...intent, type: "ANIME",
          genres: [...new Set(["انیمیشن", ...intent.genres])], language: "ja" };
      }
      const list = await recommendations(key, seed.id.replace("tmdb", ""), seed.isTv);
      picks = list.map((movie) => ({ movie, reason: `شبیه «${seed.title}»`, seedKey: "" }));
    }
  }
  if (picks.filter((p) => matchesIntent(p.movie, intent, false)).length < 20) {
    const types = intent.type === "MOVIE" ? [false] :
      intent.type === "TV" || intent.type === "ANIME" ? [true] : [false, true];
    const reason = (intent.genres.join(" و ") || "بر اساس درخواستت") +
      (intent.minRating > 0 ? " • امتیاز بالا" : "");
    for (const isTv of types) {
      const list = await discover(key, isTv, discoverParams(intent, isTv, false));
      picks.push(...list.map((movie) => ({ movie, reason, seedKey: "" })));
    }
  }
  if (intent.keywords && !intent.similarTo) {
    const kw = await searchAll(key, intent.keywords);
    picks = [...kw.map((movie) => ({ movie, reason: "نزدیک به داستانی که گفتی", seedKey: "" })),
      ...picks];
  }
  const filtered = picks.filter((p) => matchesIntent(p.movie, intent, false));
  const deduped = dedupe(filtered, new Set(), 30);
  const sorted = deduped.sort((a, b) =>
    relevance(b.movie, intent, b.votes) - relevance(a.movie, intent, a.votes) ||
    b.movie.popularity - a.movie.popularity);
  return {
    intent: { type: intent.type, genres: intent.genres, similarTo: intent.similarTo },
    picks: sorted,
  };
}

// ---------- related titles (franchise first, then genre + language) ----------

async function buildRelated(key, base) {
  const out = new Map();
  const baseOf = (t) => String(t || "").trim()
    .replace(/[\s:\-–—]*[0-9\u06F0-\u06F9\u0660-\u0669]+$/, "").trim();
  const bases = [...new Set([base.title, base.originalTitle].map(baseOf)
    .filter((t) => t.length >= 3))];
  const baseNorms = [...new Set(bases.map(normTitle).filter(Boolean))];
  const found = new Map();
  const lists = await Promise.all(bases.map((b) => tmdbList(key,
    `search/${base.isTv ? "tv" : "movie"}?language=fa-IR&query=${encodeURIComponent(b)}`,
    base.isTv)));
  for (const m of lists.flat()) if (!found.has(m.id)) found.set(m.id, m);
  [...found.values()]
    .filter((m) => m.id !== base.id && m.poster)
    .filter((m) => [m.title, m.originalTitle].map(normTitle).filter(Boolean)
      .some((name) => baseNorms.some((b) => name === b || name.startsWith(`${b} `))))
    .sort((a, b) => a.year - b.year)
    .forEach((m) => { if (!out.has(m.id)) out.set(m.id, m); });

  if (out.size < 12) {
    const genres = base.genreIds.slice(0, 2).join("|");
    const lang = base.originalLanguage;
    const stages = [];
    if (genres && lang) stages.push(`&with_genres=${genres}&with_original_language=${lang}&vote_average.gte=6.0&vote_count.gte=100`);
    if (lang) stages.push(`&with_original_language=${lang}&vote_average.gte=5.5&vote_count.gte=50`);
    if (genres) stages.push(`&with_genres=${genres}&vote_average.gte=5.5&vote_count.gte=50`);
    if (genres && lang) stages.push(`&with_genres=${genres}&with_original_language=${lang}&vote_count.gte=10`);
    if (lang) stages.push(`&with_original_language=${lang}&vote_count.gte=10`);
    if (genres) stages.push(`&with_genres=${genres}&vote_count.gte=10`);
    stages.push("&vote_average.gte=6.0&vote_count.gte=100");
    for (const params of [...new Set(stages)]) {
      if (out.size >= 12) break;
      const list = await discover(key, base.isTv, params);
      list.filter((m) => m.id !== base.id && m.poster)
        .sort((a, b) => b.popularity - a.popularity || b.rating - a.rating)
        .forEach((m) => { if (!out.has(m.id)) out.set(m.id, m); });
    }
  }
  return { items: [...out.values()].slice(0, 12) };
}

// ---------- title detail ----------

function parseCast(cast) {
  return (Array.isArray(cast) ? cast : []).slice(0, 12)
    .map((c) => ({
      name: c.name || c.original_name || "",
      photo: imageUrl("w185", c.profile_path),
    }))
    .filter((c) => c.name);
}

function trailerKey(videos) {
  const list = Array.isArray(videos?.results) ? videos.results : [];
  let fallback = "";
  for (const v of list) {
    if (v.site !== "YouTube" || !v.key) continue;
    if (v.type === "Trailer") return v.key;
    if (!fallback) fallback = v.key;
  }
  return fallback;
}

async function buildDetail(key, id, isTv, season) {
  const kind = isTv ? "tv" : "movie";
  const [detail, english, credits, episodes] = await Promise.all([
    tmdbJson(key, `${kind}/${id}?language=fa-IR&append_to_response=credits,external_ids,videos`),
    tmdbJson(key, `${kind}/${id}?language=en-US`).catch(() => ({})),
    tmdbJson(key, `${kind}/${id}/credits?language=en-US`).catch(() => ({})),
    isTv && season > 0
      ? tmdbJson(key, `tv/${id}/season/${season}?language=fa-IR`).catch(() => ({}))
      : Promise.resolve({}),
  ]);
  const movie = movieFromTmdb(detail, isTv);
  if (!movie) throw new Error("detail empty");
  movie.cast = parseCast(credits.cast).length
    ? parseCast(credits.cast) : parseCast(detail.credits?.cast);
  movie.trailer = trailerKey(detail.videos);
  movie.englishTitle = english.title || english.name || movie.englishTitle;
  const seasons = isTv
    ? [...new Set((Array.isArray(detail.seasons) ? detail.seasons : [])
        .map((s) => s.season_number).filter((n) => n > 0))].sort((a, b) => a - b)
    : [];
  const eps = (Array.isArray(episodes.episodes) ? episodes.episodes : []).map((e) => ({
    season, number: e.episode_number || 0, name: e.name || "",
    overview: e.overview || "", still: imageUrl("w500", e.still_path),
    rating: Number(e.vote_average) || 0,
  })).filter((e) => e.number > 0);
  return { movie, seasons: seasons.length ? seasons : (isTv ? [1] : []), episodes: eps };
}

// ---------- request handling ----------

function csvParam(url, name, allowed, limit = 8) {
  return [...new Set((url.searchParams.get(name) || "").split(",")
    .map((v) => v.trim()).filter((v) => allowed.includes(v)))].slice(0, limit);
}

function textParam(url, name, limit = 120) {
  return (url.searchParams.get(name) || "").trim().slice(0, limit);
}

function intParam(url, name, min, max) {
  const value = Number(url.searchParams.get(name) || 0);
  return Number.isFinite(value) && value >= min && value <= max ? Math.trunc(value) : 0;
}

async function cacheKeyFor(canonical) {
  const digest = await crypto.subtle.digest("SHA-256",
    new TextEncoder().encode(canonical));
  const hex = [...new Uint8Array(digest)]
    .map((b) => b.toString(16).padStart(2, "0")).join("");
  return new Request(`https://frameapp.cv/api/smart-cache/${hex}`);
}

export async function onRequestGet({ request, env, waitUntil }) {
  const url = new URL(request.url);
  const mode = url.searchParams.get("mode") || "";
  if (!["taste", "related", "search", "detail"].includes(mode)) {
    return Response.json({ ok: false, error: "bad_mode" }, { status: 400 });
  }
  // The app supplies its already-embedded catalogue key over HTTPS to its own
  // domain; it is used only for this request and is never stored or logged.
  const key = request.headers.get("x-frame-tmdb-key") || env?.TMDB_API_KEY || "";
  if (!key) {
    return Response.json({ ok: false, error: "key_missing" },
      { status: 502, headers: { "Cache-Control": "no-store" } });
  }

  let canonical = mode;
  let ttl = 3600;
  let build;
  try {
    if (mode === "taste") {
      const taste = {
        genres: csvParam(url, "genres", Object.keys(GENRES)),
        types: csvParam(url, "types", Object.keys(TYPES), 3)
          .map((t) => TYPES[t]),
        languages: csvParam(url, "languages",
          ["fa", "tr", "ko", "ja", "en", "hi", "fr", "es"], 5),
        moods: csvParam(url, "moods", Object.keys(MOOD_GENRES), 5),
        freshness: ["new", "classic", "any"].includes(url.searchParams.get("freshness"))
          ? url.searchParams.get("freshness") : "",
      };
      taste.empty = !taste.genres.length && !taste.types.length &&
        !taste.languages.length && !taste.moods.length && !taste.freshness;
      const seeds = (url.searchParams.get("seeds") || "").split(",")
        .map((v) => v.trim().match(/^(tv|movie):(\d{1,9})$/))
        .filter(Boolean).slice(0, 4)
        .map((m) => ({ isTv: m[1] === "tv", id: m[2] }));
      const exclude = new Set((url.searchParams.get("exclude") || "").split(",")
        .map((v) => v.trim()).filter((v) => /^(true|false):tmdb\d{1,9}$/.test(v))
        .slice(0, 200));
      canonical += JSON.stringify({ taste, seeds, exclude: [...exclude].sort() });
      ttl = 21600;
      build = () => buildTaste(key, taste, seeds, exclude);
    } else if (mode === "related") {
      const id = textParam(url, "id", 20).replace(/^tmdb/, "");
      if (!/^\d{1,9}$/.test(id)) throw new Error("bad id");
      const base = {
        id: `tmdb${id}`,
        isTv: url.searchParams.get("isTv") === "1",
        title: textParam(url, "title"),
        originalTitle: textParam(url, "originalTitle"),
        genreIds: (url.searchParams.get("genreIds") || "").split(",")
          .map(Number).filter((n) => n > 0 && n < 200000).slice(0, 6),
        originalLanguage: /^[a-z]{2}$/.test(url.searchParams.get("lang") || "")
          ? url.searchParams.get("lang") : "",
      };
      canonical += JSON.stringify(base);
      ttl = 604800;
      build = () => buildRelated(key, base);
    } else if (mode === "search") {
      const type = ["ANY", "MOVIE", "TV", "ANIME"].includes(url.searchParams.get("type"))
        ? url.searchParams.get("type") : "ANY";
      const intent = {
        type,
        genres: csvParam(url, "genres", Object.keys(GENRES)),
        similarTo: textParam(url, "similarTo"),
        keywords: textParam(url, "keywords"),
        yearFrom: intParam(url, "yearFrom", 1900, 2100),
        yearTo: intParam(url, "yearTo", 1900, 2100),
        minRating: Math.min(10, Math.max(0,
          Number(url.searchParams.get("minRating") || 0) || 0)),
        language: /^[a-z]{2}$/.test(url.searchParams.get("lang") || "")
          ? url.searchParams.get("lang") : "",
      };
      canonical += JSON.stringify(intent);
      ttl = 86400;
      build = () => buildSearch(key, intent);
    } else {
      const id = textParam(url, "id", 20).replace(/^tmdb/, "");
      if (!/^\d{1,9}$/.test(id)) throw new Error("bad id");
      const isTv = url.searchParams.get("isTv") === "1";
      const season = intParam(url, "season", 0, 100);
      canonical += JSON.stringify({ id, isTv, season });
      ttl = 86400;
      build = () => buildDetail(key, id, isTv, season);
    }
  } catch (_) {
    return Response.json({ ok: false, error: "bad_request" }, { status: 400 });
  }

  const cache = globalThis.caches?.default;
  const cacheKey = cache ? await cacheKeyFor(canonical) : null;
  if (cache && cacheKey) {
    const cached = await cache.match(cacheKey);
    if (cached) return cached;
  }
  try {
    const payload = await build();
    const hasData = (payload.picks?.length || payload.items?.length ||
      payload.movie) > 0;
    const response = Response.json({ ok: true, mode, ...payload }, {
      headers: {
        "Cache-Control": hasData
          ? `public, max-age=${ttl}, stale-while-revalidate=21600` : "no-store",
        "Access-Control-Allow-Origin": "*",
      },
    });
    if (cache && cacheKey && hasData) {
      const put = cache.put(cacheKey, response.clone());
      if (waitUntil) waitUntil(put); else await put;
    }
    return response;
  } catch (_) {
    return Response.json({ ok: false, error: "smart_unavailable", mode },
      { status: 502, headers: { "Cache-Control": "no-store" } });
  }
}
