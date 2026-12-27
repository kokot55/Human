import { AuthorizationError, OAuthAuthorizationServer } from "@cloudflare/workers-oauth-provider";
import { WorkerEntrypoint } from "cloudflare:workers";
import { html } from "hono/html";

const SCOPES = ["mcp:read", "mcp:write"];
const oauthServer = new OAuthAuthorizationServer({
  issuer: "https://human-bridge-auth.ferigulykas.workers.dev",
  resources: ["https://human-brain-bridge.ferigulykas.workers.dev/mcp"],
  scopesSupported: SCOPES,
  clientIdMetadataDocumentEnabled: true,
});

const enc = new TextEncoder();
const b64u = (bytes) => btoa(String.fromCharCode(...new Uint8Array(bytes))).replace(/=/g, "").replaceAll("+", "-").replaceAll("/", "_");
const unb64u = (s) => { const raw = s.replaceAll("-", "+").replaceAll("_", "/"); return Uint8Array.from(atob(raw.padEnd(Math.ceil(raw.length / 4) * 4, "=")), c => c.charCodeAt(0)); };
async function signature(value, secret) {
  const key = await crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return b64u(await crypto.subtle.sign("HMAC", key, enc.encode(value)));
}
async function sessionUser(request, env) {
  const cookie = request.headers.get("Cookie") || "";
  const token = cookie.split(";").map(x => x.trim()).find(x => x.startsWith("__Host-human_session="))?.split("=").slice(1).join("=");
  if (!token || !env.SESSION_SECRET) return null;
  const [payload, sig] = token.split(".");
  if (!payload || !sig || !crypto.subtle) return null;
  const expected = await signature(payload, env.SESSION_SECRET);
  if (expected !== sig) return null;
  try {
    const data = JSON.parse(new TextDecoder().decode(unb64u(payload)));
    return data.exp > Date.now() ? { id: data.sub, name: "HUMAN owner" } : null;
  } catch { return null; }
}
const esc = (s) => String(s).replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;").replaceAll('"', "&quot;").replaceAll("'", "&#39;");
const page = (title, body) => new Response("<!doctype html><html lang='cs'><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><title>"+title+"</title><style>body{font:16px system-ui;background:#10131b;color:#f5f7fb;max-width:560px;margin:10vh auto;padding:24px}input,button{font:inherit;padding:12px;width:100%;margin:8px 0;border-radius:8px}button{background:#45aef5;border:0;color:#06111b;font-weight:700}section{background:#202633;padding:22px;border-radius:14px}small{color:#aab4c3}</style><section><h2>"+title+"</h2>"+body+"</section></html>", { headers: { "content-type":"text/html; charset=utf-8", "cache-control":"no-store", "x-frame-options":"DENY", "content-security-policy":"default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'" }});
async function login(request, env) {
  if (request.method === "GET") return page("Přihlášení HUMAN", "<p>Přihlášení vlastníka před udělením přístupu MCP klientovi.</p><form method='post'><label>Vlastnické heslo</label><input type='password' name='password' required autocomplete='current-password'><input type='hidden' name='return' value='"+esc(new URL(request.url).searchParams.get("return") || "/")+"'><button>Přihlásit</button></form><small>Heslo se ověřuje pouze na tomto Workeru.</small>");
  const form = await request.formData();
  const supplied = String(form.get("password") || "");
  if (!env.OWNER_PASSWORD || supplied.length < 1 || supplied !== env.OWNER_PASSWORD) return page("Přihlášení odmítnuto", "<p>Nesprávné heslo.</p><a href='/login'>Zkusit znovu</a>");
  const payload = b64u(enc.encode(JSON.stringify({ sub:"owner", exp:Date.now()+8*60*60*1000 })));
  const sig = await signature(payload, env.SESSION_SECRET);
  const target = String(form.get("return") || "/");
  const safeTarget = target.startsWith("/") && !target.startsWith("//") ? target : "/";
  return new Response(null,{status:303,headers:{Location:new URL(safeTarget,request.url).toString(),"Set-Cookie":"__Host-human_session="+payload+"."+sig+"; Path=/; Secure; HttpOnly; SameSite=Lax; Max-Age=28800","Cache-Control":"no-store"}});
}
async function authorize(request, env) {
  const oauth = oauthServer.getOAuthApi(env);
  const user = await sessionUser(request, env);
  if (!user) return Response.redirect(new URL("/login?return="+encodeURIComponent(new URL(request.url).pathname+new URL(request.url).search),request.url),303);
  if (request.method === "GET") {
    const authRequest = await oauth.parseAuthRequest(request);
    const details = await oauth.describeConsent(authRequest);
    const consent = await oauth.beginConsent(authRequest);
    consent.headers.set("Content-Type","text/html; charset=utf-8");
    consent.headers.set("Cache-Control","no-store");
    return new Response(await page("Povolit přístup HUMAN", "<p>Aplikace <b>"+esc(details.clientName)+"</b> žádá o přístup.</p><p>Přístup bude předán hostiteli: <b>"+esc(details.redirectHost)+"</b></p><form method='post'><input type='hidden' name='handle' value='"+consent.handle+"'>"+details.scope.map(s=>"<label><input style='width:auto' type='checkbox' name='scope' value='"+s+"' checked> "+s+"</label>").join("<br>")+"<button name='decision' value='approve'>Povolit</button><button name='decision' value='deny'>Odmítnout</button></form>"),{headers:consent.headers});
  }
  const form = await request.formData();
  const handle = String(form.get("handle") || "");
  if (form.get("decision") !== "approve") {
    const denied = await oauth.denyConsent(request, handle);
    return new Response(null,{status:302,headers:denied.headers});
  }
  const approved = await oauth.approveConsent(request, handle,{scope:form.getAll("scope").map(String).filter(s=>SCOPES.includes(s))});
  const result = await oauth.completeAuthorization({request:approved.request,userId:user.id,metadata:{},scope:approved.request.scope,props:{userId:user.id}});
  approved.headers.set("Location",result.redirectTo);
  return new Response(null,{status:302,headers:approved.headers});
}
export default class AuthServer extends WorkerEntrypoint {
  async fetch(request) {
    const path = new URL(request.url).pathname;
    if (path === "/login") return login(request,this.env);
    if (path === "/authorize") {
      try { return await authorize(request,this.env); }
      catch (e) { if (e instanceof AuthorizationError) return e.redirectTo ? Response.redirect(e.redirectTo,302) : new Response(e.description,{status:400}); throw e; }
    }
    return oauthServer.fetch(request,this.env,this.ctx);
  }
  validateToken(resource, token) { return oauthServer.validateToken(resource,token,this.env); }
}
