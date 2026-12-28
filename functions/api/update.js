// Frame update gateway: the phone checks frameapp.cv, so update discovery
// and APK download keep working on Iranian internet without a VPN.
// It deliberately avoids api.github.com: unauthenticated GitHub API calls
// are rate-limited per shared IP and were returning 403, which made the
// in-app update check fail even though the release existed. The public
// latest-release redirect, Atom feed, and expanded-assets page identify
// the latest stable release without that API limit.
const REPO = "https://github.com/mahd3v/Frame";

function normalizeVersion(tag) {
  const parts = String(tag || "").trim().replace(/^[vV]\.?/, "")
    .split(".").map((part) => Number.parseInt(part.replace(/\D/g, ""), 10) || 0);
  while (parts.length > 1 && parts[parts.length - 1] === 0) parts.pop();
  return parts.join(".") || "0";
}

function decodeHtml(value) {
  return String(value || "")
    .replace(/&lt;/g, "<").replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"').replace(/&#39;|&apos;/g, "'")
    .replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Number(n)) || " ")
    .replace(/&amp;/g, "&");
}

export function parseAtomNotes(atom, tag) {
  const entries = String(atom || "").split(/<entry>/).slice(1);
  for (const entry of entries) {
    if (!entry.includes(`/releases/tag/${tag}"`)) continue;
    const content = entry.match(/<content[^>]*>([\s\S]*?)<\/content>/)?.[1] || "";
    const updated = entry.match(/<updated>([^<]+)<\/updated>/)?.[1] || "";
    const notes = decodeHtml(content)
      .replace(/<\/(?:p|li|h\d)>/gi, "\n")
      .replace(/<[^>]+>/g, "")
      .split("\n").map((line) => line.trim()).filter(Boolean).join("\n");
    return { notes, publishedAt: updated };
  }
  return { notes: "", publishedAt: "" };
}

export function parseAssets(html, tag) {
  const version = normalizeVersion(tag);
  const hrefs = [...String(html || "").matchAll(
    /href="(\/mahd3v\/Frame\/releases\/download\/[^"]+\.apk)"/gi)]
    .map((match) => decodeHtml(match[1]));
  const unique = [...new Set(hrefs)];
  unique.sort((a, b) => {
    const score = (href) => href.endsWith(`/Frame-v${version}.apk`) ? 2
      : /\/Frame-[^/]+\.apk$/i.test(href) ? 1 : 0;
    return score(b) - score(a);
  });
  if (!unique.length) return null;
  const path = unique[0];
  return {
    assetName: decodeURIComponent(path.split("/").pop()),
    githubUrl: `https://github.com${path}`,
  };
}

async function fetchText(url, accept) {
  const response = await fetch(url, {
    headers: { Accept: accept, "User-Agent": "Frame Update Gateway" },
    signal: AbortSignal.timeout(15000),
    cf: { cacheTtl: 300, cacheEverything: true },
  });
  if (!response.ok) throw new Error(`upstream ${response.status}`);
  return response.text();
}

async function exactSize(url) {
  try {
    const response = await fetch(url, {
      headers: { Range: "bytes=0-0", "User-Agent": "Frame Update Gateway" },
      redirect: "follow",
      signal: AbortSignal.timeout(15000),
    });
    const total = Number(response.headers.get("content-range")?.split("/").pop());
    await response.body?.cancel();
    return Number.isFinite(total) && total > 0 ? total : 0;
  } catch (_) { return 0; }
}

async function latestRelease() {
  const latest = await fetch(`${REPO}/releases/latest`, {
    redirect: "manual",
    headers: { "User-Agent": "Frame Update Gateway" },
    signal: AbortSignal.timeout(15000),
  });
  const location = latest.headers.get("location") || "";
  const tag = location.match(/\/releases\/tag\/([^/?#]+)/)?.[1];
  if (!tag) throw new Error("latest_tag_missing");
  const decodedTag = decodeURIComponent(tag);
  const [atom, assetsHtml] = await Promise.all([
    fetchText(`${REPO}/releases.atom`, "application/atom+xml"),
    fetchText(`${REPO}/releases/expanded_assets/${encodeURIComponent(decodedTag)}`,
      "text/html"),
  ]);
  const asset = parseAssets(assetsHtml, decodedTag);
  if (!asset) throw new Error("apk_missing");
  const version = normalizeVersion(decodedTag);
  const { notes, publishedAt } = parseAtomNotes(atom, decodedTag);
  return {
    version,
    tag: decodedTag,
    assetName: asset.assetName,
    size: await exactSize(asset.githubUrl),
    notes,
    publishedAt,
    githubUrl: asset.githubUrl,
    apkUrl: `https://frameapp.cv/api/update?download=1&v=${encodeURIComponent(version)}`,
  };
}

export async function onRequestGet({ request }) {
  const url = new URL(request.url);
  try {
    const release = await latestRelease();
    if (url.searchParams.get("download") !== "1") {
      return Response.json({ ok: true, ...release }, {
        headers: {
          "Cache-Control": "public, max-age=300, stale-while-revalidate=600",
          "Access-Control-Allow-Origin": "*",
        },
      });
    }
    const headers = {
      Accept: "application/octet-stream",
      "User-Agent": "Frame Update Gateway",
    };
    for (const name of ["range", "if-range"]) {
      const value = request.headers.get(name);
      if (value) headers[name] = value;
    }
    const upstream = await fetch(release.githubUrl, {
      headers,
      redirect: "follow",
      signal: AbortSignal.timeout(120000),
    });
    if (!upstream.ok && upstream.status !== 206) {
      return Response.json({ ok: false, error: "apk_unavailable" },
        { status: 502, headers: { "Cache-Control": "no-store" } });
    }
    const out = new Headers();
    for (const name of ["content-length", "content-range", "accept-ranges", "etag", "last-modified"]) {
      const value = upstream.headers.get(name);
      if (value) out.set(name, value);
    }
    if (!out.has("accept-ranges")) out.set("accept-ranges", "bytes");
    out.set("content-type", "application/vnd.android.package-archive");
    out.set("content-disposition", `attachment; filename="${release.assetName}"`);
    out.set("cache-control", "public, max-age=86400, immutable");
    return new Response(upstream.body, { status: upstream.status, headers: out });
  } catch (_) {
    return Response.json({ ok: false, error: "update_unavailable" },
      { status: 502, headers: { "Cache-Control": "no-store" } });
  }
}
