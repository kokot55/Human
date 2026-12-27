import { OAuthResourceServer, insufficientScope } from "@cloudflare/workers-oauth-provider";
import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { createMcpHandler, getMcpAuthContext } from "agents/mcp";
import { env } from "cloudflare:workers";
import { z } from "zod";

function createServer() {
  const server = new McpServer({ name: "HUMAN Brain Bridge", version: "1.0.0" });
  const auth = getMcpAuthContext();
  const userId = auth?.props?.userId;
  server.registerTool("get_device_status", { description: "Check whether the paired HUMAN Android app is online and its local AI status.", inputSchema: {} }, async () => {
    if (!userId) return { isError: true, content: [{ type: "text", text: "Not authorized" }] };
    const r = await env.BRIDGE_STORE.get(env.BRIDGE_STORE.idFromName(userId)).fetch("https://store/status");
    return { content: [{ type: "text", text: await r.text() }] };
  });
  server.registerTool("send_message_to_device", { description: "Send text to the paired HUMAN Android app, where local Qwen processes it. Does not activate the microphone.", inputSchema: { message: z.string().min(1).max(4000) } }, async ({ message }) => {
    if (!userId || !auth?.scope?.includes("mcp:write")) return { isError: true, content: [{ type: "text", text: "Permission denied: mcp:write scope required" }] };
    const r = await env.BRIDGE_STORE.get(env.BRIDGE_STORE.idFromName(userId)).fetch("https://store/queue", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ message }) });
    return { content: [{ type: "text", text: await r.text() }] };
  });
  server.registerTool("get_recent_conversation", { description: "Read recent text exchanges explicitly shared by the paired HUMAN app. Audio is never exposed.", inputSchema: { limit: z.number().int().min(1).max(20).optional() } }, async ({ limit = 10 }) => {
    if (!userId) return { isError: true, content: [{ type: "text", text: "Not authorized" }] };
    const r = await env.BRIDGE_STORE.get(env.BRIDGE_STORE.idFromName(userId)).fetch("https://store/history?limit=" + Math.min(20, Math.max(1, Number(limit) || 10)));
    return { content: [{ type: "text", text: await r.text() }] };
  });
  return server;
}
const mcpHandler = createMcpHandler(createServer);
const oauthResource = new OAuthResourceServer({
  resourceMetadata: { resource: "https://human-brain-bridge.ferigulykas.workers.dev/mcp", authorization_servers: ["https://human-bridge-auth.ferigulykas.workers.dev"], scopes_supported: ["mcp:read", "mcp:write"] },
  requiredScopes: ["mcp:read"],
  validateToken: (env) => (resource, token) => env.AUTH_SERVER.validateToken(resource, token),
  handler: { async fetch(request, env, ctx) {
    if (!ctx.auth.scope.includes("mcp:read")) return insufficientScope(ctx.auth, ["mcp:read"]);
    return mcpHandler(request, env, ctx);
  } }
});
const bearer = (request) => (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, "");
function equal(a, b) { if (!a || !b || a.length !== b.length) return false; let d = 0; for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i); return d === 0; }
export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    if (url.pathname.startsWith("/v1/device/")) {
      if (!equal(bearer(request), env.DEVICE_TOKEN || "")) return Response.json({ error: "unauthorized" }, { status: 401 });
      const stub = env.BRIDGE_STORE.get(env.BRIDGE_STORE.idFromName("owner"));
      return stub.fetch(new Request("https://store" + url.pathname + url.search, request));
    }
    return oauthResource.fetch(request, env, ctx);
  }
};
export class BridgeStore {
  constructor(state) { this.state = state; }
  async fetch(request) {
    const u = new URL(request.url);
    if (u.pathname === "/status") {
      const s = await this.state.storage.get("status") || { online: false, lastSeen: null, ai: "unknown" };
      return Response.json({ ...s, online: !!s.lastSeen && (Date.now() - Date.parse(s.lastSeen) < 30000) });
    }
    if (u.pathname === "/queue" && request.method === "POST") {
      const body = await request.json(); const message = String(body.message || "").trim();
      if (!message || message.length > 4000) return Response.json({ error: "invalid_message" }, { status: 400 });
      const q = await this.state.storage.get("queue") || []; const id = crypto.randomUUID();
      q.push({ id, message, createdAt: new Date().toISOString() }); await this.state.storage.put("queue", q.slice(-30));
      return Response.json({ queued: true, request_id: id, detail: "Phone must be online with HUMAN open." });
    }
    if (u.pathname === "/history") return Response.json((await this.state.storage.get("history") || []).slice(0, Math.min(20, Math.max(1, Number(u.searchParams.get("limit")) || 10))));
    if (u.pathname === "/v1/device/poll" && request.method === "GET") {
      const status = { online: true, lastSeen: new Date().toISOString(), ai: "local" }; await this.state.storage.put("status", status);
      const q = await this.state.storage.get("queue") || []; const task = q.shift() || null; await this.state.storage.put("queue", q);
      return Response.json({ status, task });
    }
    if (u.pathname === "/v1/device/complete" && request.method === "POST") {
      const b = await request.json(); if (typeof b.request_id !== "string" || typeof b.reply !== "string") return Response.json({ error: "invalid_payload" }, { status: 400 });
      const h = await this.state.storage.get("history") || []; h.unshift({ request_id: b.request_id, user: String(b.message || "").slice(0, 4000), assistant: b.reply.slice(0, 8000), at: new Date().toISOString() }); await this.state.storage.put("history", h.slice(0, 100)); return Response.json({ ok: true });
    }
    return Response.json({ error: "not_found" }, { status: 404 });
  }
}
