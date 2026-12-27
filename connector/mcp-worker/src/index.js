const json = (body, status = 200, headers = {}) => new Response(JSON.stringify(body), {
  status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", ...headers }
});
const bearer = (request) => (request.headers.get("authorization") || "").replace(/^Bearer\\s+/i, "");
const same = (a, b) => {
  if (!a || !b || a.length !== b.length) return false;
  let d = 0; for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return d === 0;
};
const tools = [
  { name: "get_device_status", description: "Read whether the HUMAN Android app is online and its local AI status.", inputSchema: { type: "object", properties: {}, additionalProperties: false } },
  { name: "send_message_to_device", description: "Queue a text message for the paired HUMAN Android app. The app processes it locally and returns a reply. Does not activate the microphone.", inputSchema: { type: "object", properties: { message: { type: "string", minLength: 1, maxLength: 4000 } }, required: ["message"], additionalProperties: false } },
  { name: "get_recent_conversation", description: "Read the recent conversation explicitly shared by the paired HUMAN app. Returns text only, never audio.", inputSchema: { type: "object", properties: { limit: { type: "integer", minimum: 1, maximum: 20 } }, additionalProperties: false } }
];
export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const id = env.BRIDGE_STORE.idFromName("primary");
    const stub = env.BRIDGE_STORE.get(id);
    if (url.pathname === "/health" && request.method === "GET") return json({ ok: true, service: "human-mcp-bridge" });
    if (url.pathname === "/mcp" && request.method === "POST") {
      if (!same(bearer(request), env.MCP_TOKEN || "")) return json({ error: "unauthorized" }, 401);
      let rpc; try { rpc = await request.json(); } catch { return json({ error: "invalid_json" }, 400); }
      const result = await stub.fetch("https://store/mcp", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(rpc) });
      return new Response(result.body, { status: result.status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" } });
    }
    if (url.pathname.startsWith("/v1/device/")) {
      if (!same(bearer(request), env.DEVICE_TOKEN || "")) return json({ error: "unauthorized" }, 401);
      return stub.fetch(new Request("https://store" + url.pathname + url.search, request));
    }
    return json({ error: "not_found" }, 404);
  }
};
export class BridgeStore {
  constructor(state) { this.state = state; }
  async fetch(request) {
    const url = new URL(request.url);
    if (url.pathname === "/mcp") {
      const rpc = await request.json();
      const id = rpc.id ?? null;
      const ok = (result) => json({ jsonrpc: "2.0", id, result });
      const err = (code, message) => json({ jsonrpc: "2.0", id, error: { code, message } });
      if (rpc.method === "initialize") return ok({ protocolVersion: "2025-03-26", capabilities: { tools: { listChanged: false } }, serverInfo: { name: "human-brain-bridge", version: "0.1.0" } });
      if (rpc.method === "notifications/initialized" || rpc.method === "ping") return ok({});
      if (rpc.method === "tools/list") return ok({ tools });
      if (rpc.method !== "tools/call") return err(-32601, "Method not found");
      const name = rpc.params?.name, args = rpc.params?.arguments || {};
      if (name === "get_device_status") {
        const status = await this.state.storage.get("status") || { online: false, lastSeen: null, ai: "unknown" };
        const online = !!status.lastSeen && (Date.now() - Date.parse(status.lastSeen) < 30000);
        return ok({ content: [{ type: "text", text: JSON.stringify({ ...status, online }) }] });
      }
      if (name === "send_message_to_device") {
        const message = typeof args.message === "string" ? args.message.trim() : "";
        if (!message || message.length > 4000) return err(-32602, "message must contain 1–4000 characters");
        const queue = await this.state.storage.get("queue") || [];
        const requestId = crypto.randomUUID();
        queue.push({ id: requestId, message, createdAt: new Date().toISOString() });
        await this.state.storage.put("queue", queue.slice(-30));
        return ok({ content: [{ type: "text", text: JSON.stringify({ queued: true, request_id: requestId, note: "The phone must be online with HUMAN open to receive the message." }) }] });
      }
      if (name === "get_recent_conversation") {
        const limit = Math.min(20, Math.max(1, Number(args.limit) || 10));
        const history = (await this.state.storage.get("history") || []).slice(0, limit);
        return ok({ content: [{ type: "text", text: JSON.stringify(history) }] });
      }
      return err(-32602, "Unknown tool");
    }
    if (url.pathname === "/v1/device/poll" && request.method === "GET") {
      const status = { online: true, lastSeen: new Date().toISOString(), ai: "local" };
      await this.state.storage.put("status", status);
      const queue = await this.state.storage.get("queue") || [];
      const next = queue.shift() || null;
      await this.state.storage.put("queue", queue);
      return json({ status, task: next });
    }
    if (url.pathname === "/v1/device/complete" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      if (typeof body.request_id !== "string" || typeof body.reply !== "string") return json({ error: "invalid_payload" }, 400);
      const history = await this.state.storage.get("history") || [];
      history.unshift({ request_id: body.request_id, user: String(body.message || "").slice(0, 4000), assistant: body.reply.slice(0, 8000), at: new Date().toISOString() });
      await this.state.storage.put("history", history.slice(0, 100));
      return json({ ok: true });
    }
    if (url.pathname === "/v1/device/status" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      await this.state.storage.put("status", { online: true, lastSeen: new Date().toISOString(), ai: String(body.ai || "local").slice(0, 40) });
      return json({ ok: true });
    }
    return json({ error: "not_found" }, 404);
  }
}
