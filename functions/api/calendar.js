// Frame calendar gateway: the phone talks only to frameapp.cv, while this
// free Cloudflare Pages Function reads the public schedule upstream and
// caches a compact, Tehran-date-filtered response at the edge.
const GENRE_FA = {
  Drama: "درام", Comedy: "کمدی", Action: "اکشن", Thriller: "هیجان‌انگیز",
  Romance: "عاشقانه", Crime: "جنایی", "Science-Fiction": "علمی‌تخیلی",
  Fantasy: "فانتزی", Horror: "ترسناک", Animation: "انیمیشن", Anime: "انیمه",
  Mystery: "معمایی", Adventure: "ماجراجویی", Family: "خانوادگی",
  History: "تاریخی", War: "جنگی", Western: "وسترن", Music: "موسیقی",
  Supernatural: "فراطبیعی", Legal: "حقوقی", Medical: "پزشکی",
  Espionage: "جاسوسی",
};

function addDays(date, days) {
  const d = new Date(`${date}T12:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

function tehranDate(ms) {
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Tehran", year: "numeric", month: "2-digit", day: "2-digit",
  }).formatToParts(new Date(ms));
  const p = Object.fromEntries(parts.map((x) => [x.type, x.value]));
  return `${p.year}-${p.month}-${p.day}`;
}

function genreFa(genres) {
  if (!Array.isArray(genres)) return "";
  for (const g of genres) if (g !== "Anime") return GENRE_FA[g] || g;
  return genres.includes("Anime") ? "انیمه" : "";
}

function normTitle(title) {
  return String(title || "").toLowerCase().normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "").replace(/[^a-z0-9\u0600-\u06ff]+/g, " ").trim();
}

async function fetchJson(url) {
  const response = await fetch(url, {
    headers: { Accept: "application/json", "User-Agent": "Frame/6.0 Calendar" },
    signal: AbortSignal.timeout(12000),
    cf: { cacheTtl: 1800, cacheEverything: true },
  });
  if (!response.ok) throw new Error(`upstream ${response.status}`);
  const data = await response.json();
  if (!Array.isArray(data)) throw new Error("upstream shape");
  return data;
}

export async function buildCalendar(date, fetcher = fetchJson) {
  const jobs = [];
  for (const country of ["US", "GB", "TR"]) {
    for (const d of [addDays(date, -1), date]) {
      jobs.push({ url: `https://api.tvmaze.com/schedule?country=${country}&date=${d}`, hint: country });
    }
  }
  for (const country of ["KR", "JP"]) {
    for (const d of [date, addDays(date, 1)]) {
      jobs.push({ url: `https://api.tvmaze.com/schedule?country=${country}&date=${d}`, hint: country });
    }
  }
  for (const d of [addDays(date, -1), date]) {
    jobs.push({ url: `https://api.tvmaze.com/schedule/web?date=${d}`, hint: "" });
  }
  jobs.push({ url: "https://api.tvmaze.com/schedule/full", hint: "" });

  const settled = await Promise.allSettled(jobs.map(async (job) => ({
    job, rows: await fetcher(job.url),
  })));
  const okJobs = settled.filter((x) => x.status === "fulfilled");
  if (!okJobs.length) throw new Error("all upstream jobs failed");

  const byEpisode = new Map();
  for (const { value } of okJobs) {
    for (const ep of value.rows) {
      const show = ep?._embedded?.show || ep?.show;
      if (!show || !["Scripted", "Animation"].includes(show.type)) continue;
      const season = Number(ep.season) || 0;
      const episode = Number(ep.number) || 0;
      const title = String(show.name || "").trim();
      if (!title || season <= 0 || episode <= 0) continue;
      const hasExactTime = Boolean(String(ep.airtime || "").trim());
      const airMs = Date.parse(ep.airstamp || "") || 0;
      const belongs = hasExactTime && airMs > 0
        ? tehranDate(airMs) === date
        : ep.airdate === date;
      if (!belongs) continue;

      const language = show.language || "";
      const genres = Array.isArray(show.genres) ? show.genres : [];
      const country = show.network?.country?.code ||
        show.webChannel?.country?.code || value.job.hint;
      const category = genres.includes("Anime") ||
          (language === "Japanese" && show.type === "Animation") ? "ANIME"
        : language === "Turkish" || country === "TR" ? "TURKISH"
        : language === "Korean" || country === "KR" ? "KOREAN"
        : language === "English" ? "HOLLYWOOD" : "OTHER";
      const imdb = show.externals?.imdb || "";
      const rawPoster = show.image?.original || show.image?.medium || "";
      const rawFallback = show.image?.medium || "";
      const posterPath = (raw) => {
        const match = String(raw || "").match(
          /^https:\/\/static\.tvmaze\.com\/uploads\/images\/(original_untouched|medium_portrait)\/(\d+)\/(\d+\.(?:jpg|jpeg|png|webp))$/i);
        return match
          ? `https://frameapp.cv/api/calendar-image/${match[1]}/${match[2]}/${match[3]}`
          : "";
      };
      // مسیر بدون query است؛ بعضی شبکه‌های ایران query طولانی تصویر را خراب
      // می‌کردند و همه قاب‌ها خالی می‌ماندند. نسخه اصلی اول می‌آید و
      // نسخه سبک فقط پشتیبانِ شکست دانلود است، نه جایگزین کیفیت.
      const poster = posterPath(rawPoster);
      const posterFallback = posterPath(rawFallback);
      const entry = {
        key: `${imdb || normTitle(title)}:${season}:${episode}`,
        originalTitle: title,
        season,
        episode,
        episodeName: ep.name || "",
        airMs: hasExactTime ? airMs : 0,
        hasExactTime: hasExactTime && airMs > 0,
        runtimeMin: Number(ep.runtime) || Number(show.averageRuntime) ||
          Number(show.runtime) || 0,
        category,
        genreFa: genreFa(genres),
        poster,
        posterFallback,
        imdb,
        year: Number(String(show.premiered || "").slice(0, 4)) || 0,
        weight: Number(show.weight) || 0,
      };
      const old = byEpisode.get(entry.key);
      const score = (e) => (e.hasExactTime ? 4 : 0) +
        (e.poster ? 2 : 0) + Math.min(e.weight, 100) / 1000;
      if (!old || score(entry) > score(old)) byEpisode.set(entry.key, entry);
    }
  }

  return {
    ok: true,
    date,
    fetchedAt: Date.now(),
    partial: okJobs.length < jobs.length,
    entries: [...byEpisode.values()],
  };
}

export async function onRequestGet({ request }) {
  const url = new URL(request.url);
  const date = url.searchParams.get("date") || "";
  const today = tehranDate(Date.now());
  const valid = /^\d{4}-\d{2}-\d{2}$/.test(date) &&
    !Number.isNaN(Date.parse(`${date}T12:00:00Z`)) &&
    date >= addDays(today, -14) && date <= addDays(today, 14);
  if (!valid) {
    return Response.json({ ok: false, error: "bad_date" }, { status: 400 });
  }

  const cache = globalThis.caches?.default;
  const cacheKey = new Request(`https://frameapp.cv/api/calendar?date=${date}`);
  const cached = cache ? await cache.match(cacheKey) : null;
  if (cached) return cached;

  try {
    const payload = await buildCalendar(date);
    const response = Response.json(payload, {
      headers: {
        "Cache-Control": "public, max-age=1800, stale-while-revalidate=21600",
        "Access-Control-Allow-Origin": "*",
      },
    });
    if (cache) await cache.put(cacheKey, response.clone());
    return response;
  } catch (_) {
    return Response.json(
      { ok: false, error: "calendar_unavailable", date },
      { status: 502, headers: { "Cache-Control": "no-store" } });
  }
}
