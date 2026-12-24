// Poster gateway for calendar cards. Restricted to the schedule image host so
// it cannot be used as a general-purpose open proxy. New app versions use a
// clean path URL; the old ?u= form stays supported for cached calendars.
export function calendarImageTarget(request) {
  const url = new URL(request.url);
  const pathMatch = url.pathname.match(
    /^\/api\/calendar-image\/(original_untouched|medium_portrait)\/(\d+)\/(\d+\.(?:jpg|jpeg|png|webp))$/i);
  if (pathMatch) {
    return new URL(
      `https://static.tvmaze.com/uploads/images/${pathMatch[1]}/${pathMatch[2]}/${pathMatch[3]}`);
  }
  let target;
  try {
    target = new URL(url.searchParams.get("u") || "");
  } catch (_) {
    return null;
  }
  return target.protocol === "https:" &&
      target.hostname === "static.tvmaze.com" ? target : null;
}

export async function serveCalendarImage(request) {
  const target = calendarImageTarget(request);
  if (!target) return new Response("bad image", { status: 400 });

  const cache = globalThis.caches?.default;
  const cacheKey = new Request(request.url);
  const cached = cache ? await cache.match(cacheKey) : null;
  if (cached) return cached;

  try {
    const upstream = await fetch(target.toString(), {
      headers: { Accept: "image/*", "User-Agent": "Frame/6.0 Calendar" },
      signal: AbortSignal.timeout(20000),
      cf: { cacheTtl: 604800, cacheEverything: true },
    });
    if (!upstream.ok || !upstream.body) {
      return new Response("image unavailable", { status: 502 });
    }
    const headers = new Headers(upstream.headers);
    headers.set("Cache-Control", "public, max-age=604800, immutable");
    headers.set("Access-Control-Allow-Origin", "*");
    headers.delete("set-cookie");
    const response = new Response(upstream.body, { status: 200, headers });
    if (cache) await cache.put(cacheKey, response.clone());
    return response;
  } catch (_) {
    return new Response("image unavailable", { status: 502 });
  }
}

export async function onRequestGet({ request }) {
  return serveCalendarImage(request);
}
