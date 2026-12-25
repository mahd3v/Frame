// Frame shared lists: a user may explicitly publish their favorites or
// watch list and share a frameapp.cv link. Nothing is published unless the
// app sends it after the user's own tap; the owner secret (kept only on the
// phone) is required to update or revoke. Storage is the shared_lists
// table behind security-definer RPCs (frame-shared-lists.sql); this route
// only validates and forwards, so it also works on Iranian internet.

const SB_URL = "https://scnqbiytlodrsazuyuih.supabase.co";
// Publishable key: already public in the app and on the account page.
const SB_KEY = "sb_publishable_5z79A8cu1kj4vDxoa9rXVw_Sx5kpIlu";

function json(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
    },
  });
}

async function rpc(name, payload) {
  const response = await fetch(`${SB_URL}/rest/v1/rpc/${name}`, {
    method: "POST",
    headers: {
      apikey: SB_KEY,
      Authorization: `Bearer ${SB_KEY}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify(payload),
    signal: AbortSignal.timeout(15000),
  });
  const text = await response.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch (_) { /* keep null */ }
  return { ok: response.ok, status: response.status, data };
}

function cleanItems(items) {
  if (!Array.isArray(items)) return null;
  return items.slice(0, 300).map((item) => {
    if (!item || typeof item !== "object") return null;
    const title = String(item.title || "").trim().slice(0, 160);
    if (!title) return null;
    const poster = String(item.poster || "");
    return {
      id: String(item.id || "").slice(0, 40),
      title,
      year: Math.max(0, Math.min(2100, Number(item.year) || 0)),
      rating: Math.max(0, Math.min(10, Number(item.rating) || 0)),
      poster: /^https:\/\//.test(poster) ? poster.slice(0, 500) : "",
      isTv: !!item.isTv,
      epLabel: String(item.epLabel || "").slice(0, 60),
      progress: Math.max(0, Math.min(1, Number(item.progress) || 0)),
    };
  }).filter(Boolean);
}

export async function onRequestGet({ request }) {
  const id = new URL(request.url).searchParams.get("id") || "";
  if (!/^[a-z0-9]{12,32}$/.test(id)) return json({ ok: false, error: "bad_id" }, 400);
  try {
    const result = await rpc("shared_list_get", { p_id: id });
    if (!result.ok) return json({ ok: false, error: "not_ready" }, 503);
    const row = Array.isArray(result.data) ? result.data[0] : null;
    if (!row) return json({ ok: false, error: "not_found" }, 404);
    return json({
      ok: true,
      kind: row.kind,
      ownerName: row.owner_name || "",
      items: Array.isArray(row.items) ? row.items : [],
      updatedAt: row.updated_at || "",
    });
  } catch (_) {
    return json({ ok: false, error: "network" }, 502);
  }
}

export async function onRequestPost({ request }) {
  let body;
  try { body = await request.json(); } catch (_) {
    return json({ ok: false, error: "bad_json" }, 400);
  }
  const id = String(body.id || "");
  const secret = String(body.secret || "");
  if (!/^[a-z0-9]{12,32}$/.test(id) || secret.length < 24 || secret.length > 128) {
    return json({ ok: false, error: "bad_request" }, 400);
  }
  try {
    if (body.action === "revoke") {
      const result = await rpc("shared_list_revoke", { p_id: id, p_secret: secret });
      if (!result.ok) return json({ ok: false, error: "not_ready" }, 503);
      return json({ ok: true, revoked: result.data === true });
    }
    if (body.action !== "publish") return json({ ok: false, error: "bad_action" }, 400);
    const kind = body.kind === "watch" ? "watch" : body.kind === "favorites" ? "favorites" : "";
    const items = cleanItems(body.items);
    if (!kind || !items) return json({ ok: false, error: "bad_list" }, 400);
    const result = await rpc("shared_list_publish", {
      p_id: id,
      p_secret: secret,
      p_kind: kind,
      p_owner_name: String(body.ownerName || "").trim().slice(0, 60),
      p_items: items,
    });
    if (!result.ok) return json({ ok: false, error: "not_ready" }, 503);
    if (result.data === "forbidden") return json({ ok: false, error: "forbidden" }, 403);
    if (result.data !== "created" && result.data !== "updated") {
      return json({ ok: false, error: "invalid" }, 400);
    }
    return json({ ok: true, state: result.data, url: `https://frameapp.cv/list.html?id=${id}` });
  } catch (_) {
    return json({ ok: false, error: "network" }, 502);
  }
}
