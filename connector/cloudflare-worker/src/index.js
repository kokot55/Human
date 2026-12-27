/**
 * HUMAN Bridge — Cloudflare Worker starter
 *
 * Deploys on a workers.dev subdomain; no custom domain or always-on server needed.
 * Configure secrets with Wrangler:
 *   npx wrangler secret put OPENAI_API_KEY
 *   npx wrangler secret put DEVICE_TOKEN
 *
 * DEVICE_TOKEN is a long random per-device bearer token for this initial private
 * single-owner prototype. Do not commit either secret. Add proper device pairing,
 * rotation/revocation and rate limiting before wider use.
 */
const json = (body, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "x-content-type-options": "nosniff",
    },
  });

function authorized(request, env) {
  const header = request.headers.get("authorization") || "";
  const expected = env.DEVICE_TOKEN || "";
  if (!expected || !header.startsWith("Bearer ")) return false;
  const supplied = header.slice(7);
  // Constant-time comparison for equal-length strings.
  if (supplied.length !== expected.length) return false;
  let diff = 0;
  for (let i = 0; i < supplied.length; i++) {
    diff |= supplied.charCodeAt(i) ^ expected.charCodeAt(i);
  }
  return diff === 0;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "GET" && url.pathname === "/health") {
      return json({ ok: true, service: "human-bridge", authRequired: true });
    }

    if (request.method !== "POST" || url.pathname !== "/v1/chat") {
      return json({ error: "not_found" }, 404);
    }
    if (!authorized(request, env)) return json({ error: "unauthorized" }, 401);
    if (!env.OPENAI_API_KEY) return json({ error: "upstream_not_configured" }, 503);

    let body;
    try {
      const raw = await request.text();
      if (raw.length > 16_000) return json({ error: "request_too_large" }, 413);
      body = JSON.parse(raw);
    } catch {
      return json({ error: "invalid_json" }, 400);
    }

    const message = typeof body?.message === "string" ? body.message.trim() : "";
    if (!message || message.length > 8_000) {
      return json({ error: "message_required_or_too_long" }, 400);
    }

    const requestedModel = typeof body.model === "string" && /^[a-zA-Z0-9._-]{1,80}$/.test(body.model)
      ? body.model
      : "";
    const model = requestedModel || env.OPENAI_MODEL;
    if (!model) return json({ error: "model_not_configured" }, 503);
    const upstream = await fetch("https://api.openai.com/v1/responses", {
      method: "POST",
      headers: {
        "authorization": `Bearer ${env.OPENAI_API_KEY}`,
        "content-type": "application/json",
      },
      body: JSON.stringify({
        model,
        input: message,
        store: false,
      }),
    });

    const data = await upstream.json().catch(() => ({}));
    if (!upstream.ok) {
      // Do not forward upstream headers or credentials.
      return json({ error: "upstream_error", status: upstream.status }, 502);
    }

    let responseText = typeof data.output_text === "string" ? data.output_text : "";
    if (!responseText && Array.isArray(data.output)) {
      for (const item of data.output) {
        if (Array.isArray(item.content)) {
          for (const part of item.content) {
            if (part.type === "output_text" && typeof part.text === "string") {
              responseText += part.text;
            }
          }
        }
      }
    }
    return json({ response: responseText, request_id: data.id || null });
  },
};
