// Poster/backdrop gateway for box-office cards. Restricted to the catalogue
// image host and known sizes so it cannot be used as an open proxy. The app
// asks for the full poster first and a smaller copy only as fallback.
export function boxOfficeImageTarget(request) {
  const url = new URL(request.url);
  const match = url.pathname.match(
    /^\/api\/box-office-image\/(w185|w500|w780|w1280)\/([A-Za-z0-9._-]+\.(?:jpg|jpeg|png|webp))$/i);
  if (!match) return null;
  return new URL(`https://image.tmdb.org/t/p/${match[1]}/${match[2]}`);
}

export async function serveBoxOfficeImage(request, waitUntil) {
  const target = boxOfficeImageTarget(request);
  if (!target) return new Response("bad image", { status: 400 });

  const cache = globalThis.caches?.default;
  const cacheKey = new Request(request.url);
  const cached = cache ? await cache.match(cacheKey) : null;
  if (cached) return cached;

  try {
    let upstream = null;
    for (let attempt = 0; attempt < 2; attempt++) {
      upstream = await fetch(target.toString(), {
        headers: { Accept: "image/*", "User-Agent": "Frame/7.17 Box Office" },
        signal: AbortSignal.timeout(30000),
        cf: { cacheTtl: 604800, cacheEverything: true },
      });
      if (upstream.ok && upstream.body) break;
    }
    if (!upstream?.ok || !upstream.body) {
      return new Response("image unavailable", { status: 502 });
    }
    const headers = new Headers(upstream.headers);
    headers.set("Cache-Control", "public, max-age=604800, immutable");
    headers.set("Access-Control-Allow-Origin", "*");
    headers.delete("set-cookie");
    const response = new Response(upstream.body, { status: 200, headers });
    if (cache) {
      const put = cache.put(cacheKey, response.clone());
      if (waitUntil) waitUntil(put); else await put;
    }
    return response;
  } catch (_) {
    return new Response("image unavailable", { status: 502 });
  }
}

export async function onRequestGet({ request, waitUntil }) {
  return serveBoxOfficeImage(request, waitUntil);
}
