// Frame box-office gateway: the phone talks only to frameapp.cv. This free
// Cloudflare Pages Function reads the public chart upstream, enriches titles
// with posters, rewrites every image to the Frame domain, and caches the
// compact response at the edge so Iranian internet needs no VPN.
const NUMBERS_BASE = "https://www.the-numbers.com";
const MONTHS = {
  January: 1, February: 2, March: 3, April: 4, May: 5, June: 6,
  July: 7, August: 8, September: 9, October: 10, November: 11, December: 12,
};
const FA_DIGITS = "۰۱۲۳۴۵۶۷۸۹";
const GREGORIAN_MONTHS_FA = [
  "ژانویه", "فوریه", "مارس", "آوریل", "مه", "ژوئن",
  "ژوئیه", "اوت", "سپتامبر", "اکتبر", "نوامبر", "دسامبر",
];
const WEEKDAYS_FA = [
  "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه", "شنبه", "یکشنبه",
];
const SOURCE_NOTE =
  "منبع: The Numbers • خودکار هر ۳۰ دقیقه در این صفحه و هر ۶ ساعت در پس‌زمینه بررسی می‌شود";

function faNum(value) {
  return String(value).replace(/\d/g, (d) => FA_DIGITS[Number(d)]);
}

function parseDate(value) {
  const [y, m, d] = value.split("-").map(Number);
  return new Date(Date.UTC(y, m - 1, d, 12));
}

function isoDate(date) {
  return date.toISOString().slice(0, 10);
}

function addDays(value, days) {
  const date = parseDate(value);
  date.setUTCDate(date.getUTCDate() + days);
  return isoDate(date);
}

function gregorianLabel(value) {
  const date = parseDate(value);
  return `${faNum(date.getUTCDate())} ${GREGORIAN_MONTHS_FA[date.getUTCMonth()]} ${faNum(date.getUTCFullYear())}`;
}

function weekdayLabel(value) {
  const date = parseDate(value);
  const mondayFirst = (date.getUTCDay() + 6) % 7;
  return `${WEEKDAYS_FA[mondayFirst]} ${gregorianLabel(value)}`;
}

function northAmericaToday() {
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: "America/New_York", year: "numeric", month: "2-digit", day: "2-digit",
  }).formatToParts(new Date());
  const p = Object.fromEntries(parts.map((x) => [x.type, x.value]));
  return `${p.year}-${p.month}-${p.day}`;
}

function daysBetween(a, b) {
  return Math.round((parseDate(b) - parseDate(a)) / 86400000);
}

function isStale(tab, chartDate, today = northAmericaToday()) {
  const age = daysBetween(chartDate, today);
  if (tab === "today" || tab === "month") return age > 3;
  if (tab === "week") return age > 10;
  return false;
}

function isTooOld(tab, chartDate, today = northAmericaToday()) {
  const age = daysBetween(chartDate, today);
  if (tab === "today" || tab === "month") return age > 7;
  if (tab === "week") return age > 17;
  return false;
}

function htmlText(raw) {
  let text = String(raw || "")
    .replace(/<script[\s\S]*?<\/script>|<style[\s\S]*?<\/style>/gi, " ")
    .replace(/<br\s*\/?>/gi, " ")
    .replace(/<[^>]+>/g, " ");
  text = text.replace(/&nbsp;/g, " ").replace(/&amp;/g, "&")
    .replace(/&quot;/g, '"').replace(/&#39;|&apos;/g, "'")
    .replace(/&lt;/g, "<").replace(/&gt;/g, ">");
  text = text.replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Number(n)) || " ");
  text = text.replace(/&#x([0-9a-f]+);/gi,
    (_, n) => String.fromCodePoint(parseInt(n, 16)) || " ");
  return text.replace(/\s+/g, " ").trim();
}

export function parseNumbersChart(html) {
  const titleStart = String(html).toLowerCase().indexOf("box office chart for");
  const dateScope = titleStart >= 0 ? String(html).slice(titleStart) : String(html);
  const dateMatch = dateScope.match(
    /(January|February|March|April|May|June|July|August|September|October|November|December)\s+(\d{1,2}),\s+(\d{4})/);
  if (!dateMatch) return null;
  const chartDate = `${dateMatch[3]}-${String(MONTHS[dateMatch[1]]).padStart(2, "0")}-${String(Number(dateMatch[2])).padStart(2, "0")}`;

  const rawRows = [];
  for (const rowMatch of String(html).matchAll(/<tr\b[^>]*>([\s\S]*?)<\/tr>/gi)) {
    const cells = [...rowMatch[1].matchAll(/<td\b[^>]*>([\s\S]*?)<\/td>/gi)]
      .map((m) => htmlText(m[1]));
    if (cells.length < 8) continue;
    if (!/^(\d+|-)$/.test(cells[0])) continue;
    const prev = cells[1].trim();
    if (!/^\(\d+\)$|^\(new\)$|^\(-\)$/i.test(prev)) continue;
    const title = cells[2].trim();
    if (!title || /^Reporting/i.test(title)) continue;
    const gross = Number(cells[3].replace(/[^0-9]/g, ""));
    if (!Number.isFinite(gross) || gross <= 0) continue;
    const last = prev.match(/\((\d+)\)/);
    rawRows.push({
      title,
      gross,
      lastRank: last ? Number(last[1]) : null,
      isNew: /^\(new\)$/i.test(prev),
      estimated: false,
    });
  }
  if (!rawRows.length) return null;
  const seen = new Set();
  const rows = rawRows.sort((a, b) => b.gross - a.gross)
    .filter((row) => {
      const key = row.title.toLowerCase();
      if (seen.has(key)) return false;
      seen.add(key);
      return true;
    })
    .map((row, i) => ({ rank: i + 1, ...row }));
  return { chartDate, rows };
}

async function fetchText(url) {
  const response = await fetch(url, {
    headers: {
      Accept: "text/html,application/xhtml+xml",
      "Accept-Language": "en-US,en;q=0.9",
      "User-Agent": "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126 Mobile Safari/537.36 Frame/7.17",
    },
    signal: AbortSignal.timeout(20000),
    cf: { cacheTtl: 1800, cacheEverything: true },
  });
  if (!response.ok) throw new Error(`upstream ${response.status}`);
  return response.text();
}

async function fetchNumbers(path) {
  const parsed = parseNumbersChart(await fetchText(NUMBERS_BASE + path));
  if (!parsed) throw new Error("upstream shape");
  return parsed;
}

function imageUrl(size, path) {
  if (!path || !/^\/[A-Za-z0-9._-]+\.(?:jpg|jpeg|png|webp)$/i.test(path)) return "";
  return `https://frameapp.cv/api/box-office-image/${size}${path}`;
}

function movieFromTmdb(item, englishTitle = "") {
  const title = item.title || item.name || item.original_title || item.original_name || "";
  const originalTitle = item.original_title || item.original_name || "";
  return {
    id: `tmdb${item.id}`,
    title,
    year: Number(String(item.release_date || item.first_air_date || "").slice(0, 4)) || 0,
    rating: Number(item.vote_average) || 0,
    poster: imageUrl("w500", item.poster_path),
    posterFallback: imageUrl("w500", item.poster_path),
    backdrop: imageUrl("w1280", item.backdrop_path),
    backdropFallback: imageUrl("w1280", item.backdrop_path),
    overview: item.overview || "",
    genres: Array.isArray(item.genres)
      ? item.genres.map((g) => g.name).filter(Boolean) : [],
    imdb: item.imdb_id || "",
    runtime: Number(item.runtime) || 0,
    isTv: false,
    trailer: "",
    popularity: Number(item.popularity) || 0,
    originalTitle,
    englishTitle: englishTitle || originalTitle || title,
    genreIds: Array.isArray(item.genre_ids) ? item.genre_ids :
      Array.isArray(item.genres) ? item.genres.map((g) => g.id).filter(Boolean) : [],
    originalLanguage: item.original_language || "",
  };
}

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
      headers: { Accept: "application/json", "User-Agent": "Frame/7.17" },
      signal: AbortSignal.timeout(15000),
      cf: { cacheTtl: 21600, cacheEverything: true },
    });
  if (!response.ok) throw new Error(`tmdb ${response.status}`);
  return response.json();
}

async function enrichOneRow(row, key) {
  for (let attempt = 0; attempt < 2; attempt++) {
    try {
      const language = attempt === 0 ? "fa-IR" : "en-US";
      const data = await tmdbJson(key,
        `search/movie?language=${language}&include_adult=false&query=${encodeURIComponent(row.title)}`);
      const wanted = normTitle(row.title);
      const results = Array.isArray(data.results) ? data.results : [];
      const exact = results.filter((item) =>
        [item.title, item.original_title].some((name) => normTitle(name) === wanted));
      const chosen = (exact.length ? exact : results)
        .filter((item) => item.poster_path && item.backdrop_path)
        .sort((a, b) => (Number(b.popularity) || 0) - (Number(a.popularity) || 0))[0];
      if (chosen) return { ...row, movie: movieFromTmdb(chosen, row.title) };
    } catch (_) {
      // One bounded retry below; incomplete charts are never edge-cached.
    }
  }
  return row;
}

async function enrichRows(rows, key) {
  if (!key) return rows;
  const out = new Array(rows.length);
  let next = 0;
  async function worker() {
    while (next < rows.length) {
      const index = next++;
      out[index] = await enrichOneRow(rows[index], key);
    }
  }
  await Promise.all(Array.from(
    { length: Math.min(6, rows.length) }, () => worker()));
  return out;
}

function chartComplete(chart) {
  return Array.isArray(chart?.rows) && chart.rows.length > 0 &&
    chart.rows.every((row) => row.movie?.poster && row.movie?.backdrop);
}

async function buildToday(key) {
  const parsed = await fetchNumbers("/daily-box-office-chart");
  const today = northAmericaToday();
  if (isTooOld("today", parsed.chartDate, today)) throw new Error("chart too old");
  const stale = isStale("today", parsed.chartDate, today);
  return {
    chartDate: parsed.chartDate,
    stale,
    periodLabel: parsed.chartDate === today
      ? `جدول روزانه امروز آمریکای شمالی • ${weekdayLabel(parsed.chartDate)}`
      : stale
        ? `داده تازه‌تر هنوز منتشر نشده است؛ آخرین جدول روزانه • ${weekdayLabel(parsed.chartDate)}`
        : `آخرین جدول روزانه منتشرشده • ${weekdayLabel(parsed.chartDate)}`,
    scopeLabel: "فروش داخلی آمریکا و کانادا",
    grossLabel: "فروش روز",
    sourceNote: SOURCE_NOTE,
    rows: await enrichRows(parsed.rows.slice(0, 20), key),
  };
}

async function buildWeek(key) {
  const parsed = await fetchNumbers("/weekend-box-office-chart");
  const today = northAmericaToday();
  if (isTooOld("week", parsed.chartDate, today)) throw new Error("chart too old");
  const stale = isStale("week", parsed.chartDate, today);
  const endDate = addDays(parsed.chartDate, 2);
  const currentWeekend = today >= parsed.chartDate && today <= endDate;
  return {
    chartDate: parsed.chartDate,
    endDate,
    stale,
    periodLabel: `${currentWeekend ? "آخر هفته جاری" :
      stale ? "داده تازه‌تر هنوز منتشر نشده است؛ آخرین آخر هفته" :
        "آخرین آخر هفته منتشرشده"} • ${gregorianLabel(parsed.chartDate)} تا ${gregorianLabel(endDate)}`,
    scopeLabel: "فروش داخلی آمریکا و کانادا",
    grossLabel: "فروش آخر هفته",
    sourceNote: SOURCE_NOTE,
    rows: await enrichRows(parsed.rows.slice(0, 20), key),
  };
}

async function buildMonth(key) {
  const latest = await fetchNumbers("/daily-box-office-chart");
  const today = northAmericaToday();
  if (isTooOld("month", latest.chartDate, today)) throw new Error("chart too old");
  const stale = isStale("month", latest.chartDate, today);
  const [year, month, day] = latest.chartDate.split("-").map(Number);
  const dates = Array.from({ length: day }, (_, i) =>
    `${year}-${String(month).padStart(2, "0")}-${String(i + 1).padStart(2, "0")}`);
  const settled = await Promise.allSettled(dates.map(async (date) => {
    if (date === latest.chartDate) return latest;
    const [y, m, d] = date.split("-");
    return fetchNumbers(`/box-office-chart/daily/${y}/${m}/${d}`);
  }));
  const charts = settled.filter((x) => x.status === "fulfilled")
    .map((x) => x.value)
    .filter((chart) => dates.includes(chart.chartDate));
  const uniqueCharts = [...new Map(charts.map((chart) => [chart.chartDate, chart])).values()];
  const minimum = Math.max(1, Math.ceil(dates.length * 0.9));
  if (uniqueCharts.length < minimum) throw new Error("month incomplete");
  const totals = new Map();
  for (const chart of uniqueCharts) {
    for (const row of chart.rows) {
      totals.set(row.title, (totals.get(row.title) || 0) + row.gross);
    }
  }
  const rows = [...totals.entries()].sort((a, b) => b[1] - a[1]).slice(0, 20)
    .map(([title, gross], i) => ({
      rank: i + 1, title, gross, lastRank: null, isNew: false, estimated: false,
    }));
  if (!rows.length) throw new Error("month empty");
  const missing = dates.length - uniqueCharts.length;
  return {
    chartDate: latest.chartDate,
    stale,
    periodLabel: `${stale ? "داده تازه‌تر هنوز منتشر نشده است؛ " : ""}فروش ${GREGORIAN_MONTHS_FA[month - 1]} ${faNum(year)} تا ${weekdayLabel(latest.chartDate)} • جمع ${faNum(uniqueCharts.length)} جدول روزانه منتشرشده${missing ? ` • ${faNum(missing)} روز گرفته نشد` : ""}`,
    scopeLabel: "فروش داخلی آمریکا و کانادا",
    grossLabel: "فروش ماه تا آخرین جدول",
    sourceNote: `جمع خودکار جدول‌های روزانه منتشرشده؛ ${SOURCE_NOTE}`,
    rows: await enrichRows(rows, key),
  };
}

async function buildAllTime(key) {
  if (!key) throw new Error("tmdb key missing");
  const discover = await tmdbJson(key,
    "discover/movie?language=fa-IR&sort_by=revenue.desc&vote_count.gte=0&page=1");
  const movies = (Array.isArray(discover.results) ? discover.results : []).slice(0, 20);
  const detailed = await Promise.allSettled(movies.map(async (movie) => {
    const detail = await tmdbJson(key, `movie/${movie.id}?language=fa-IR`);
    return { detail, revenue: Number(detail.revenue) || 0 };
  }));
  const ranked = detailed.filter((x) => x.status === "fulfilled")
    .map((x) => x.value).filter((x) => x.revenue > 0)
    .sort((a, b) => b.revenue - a.revenue);
  if (!ranked.length) throw new Error("all-time empty");
  const today = northAmericaToday();
  return {
    chartDate: today,
    stale: false,
    periodLabel: "پرفروش‌ترین فیلم‌های تاریخ بر اساس فروش جهانی ثبت‌شده",
    scopeLabel: "فروش جهانی",
    grossLabel: "فروش جهانی",
    sourceNote: "منبع فروش جهانی: TMDB • خودکار هر ۲۴ ساعت بررسی می‌شود",
    rows: ranked.map(({ detail, revenue }, i) => {
      const movie = movieFromTmdb(detail);
      return {
        rank: i + 1,
        title: movie.englishTitle || movie.originalTitle || movie.title,
        gross: revenue,
        lastRank: null,
        isNew: false,
        estimated: false,
        movie,
      };
    }),
  };
}

export async function buildBoxOffice(tab, key) {
  if (tab === "today") return buildToday(key);
  if (tab === "week") return buildWeek(key);
  if (tab === "month") return buildMonth(key);
  if (tab === "all-time") return buildAllTime(key);
  throw new Error("bad tab");
}

export async function onRequestGet({ request, env, waitUntil }) {
  const url = new URL(request.url);
  const tab = url.searchParams.get("tab") || "";
  if (!["today", "week", "month", "all-time"].includes(tab)) {
    return Response.json({ ok: false, error: "bad_tab" }, { status: 400 });
  }
  const cache = globalThis.caches?.default;
  const cacheKey = new Request(`https://frameapp.cv/api/box-office?tab=${tab}&v=2`);
  const cached = cache ? await cache.match(cacheKey) : null;
  if (cached) {
    try {
      const payload = await cached.clone().json();
      if (chartComplete(payload)) return cached;
    } catch (_) {
      // A poisoned/incomplete cached chart must not hide real posters.
    }
  }

  // The app supplies its already-embedded catalogue key over HTTPS to its own
  // domain; it is used only for this request and is never stored or logged.
  const key = request.headers.get("x-frame-tmdb-key") || env?.TMDB_API_KEY || "";
  try {
    const chart = await buildBoxOffice(tab, key);
    const complete = chartComplete(chart);
    const maxAge = complete ? (tab === "all-time" ? 86400 : 1800) : 0;
    const response = Response.json({
      ok: true,
      tab,
      fetchedAt: Date.now(),
      ...chart,
    }, {
      headers: {
        "Cache-Control": complete
          ? `public, max-age=${maxAge}, stale-while-revalidate=21600`
          : "no-store",
        "Access-Control-Allow-Origin": "*",
      },
    });
    if (cache && complete) {
      const put = cache.put(cacheKey, response.clone());
      if (waitUntil) waitUntil(put); else await put;
    }
    return response;
  } catch (_) {
    return Response.json(
      { ok: false, error: "box_office_unavailable", tab },
      { status: 502, headers: { "Cache-Control": "no-store" } });
  }
}
