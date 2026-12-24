// Poster gateway for calendar cards. Restricted to the schedule image host so
// it cannot be used as a general-purpose open proxy.
export async function onRequestGet({ request }) {
  const raw = new URL(request.url).searchParams.get("u") || "";
  let target;
  try {
    target = new URL(raw);
  } catch (_) {
    return new Response("bad image", { status: 400 });
  }
  if (target.protocol !== "https:" || target.hostname !== "static.tvmaze.com") {
    return new Response("bad image", { status: 400 });
  }

  const cache = globalThis.caches?.default;
  const cacheKey = new Request(request.url);
  const cached = cache ? await cache.match(cacheKey) : null;
  if (cached) return cached;

  try {
    const upstream = await fetch(target.toString(), {
      headers: { Accept: "image/*", "User-Agent": "Frame/6.0 Calendar" },
      signal: AbortSignal.timeout(12000),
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
