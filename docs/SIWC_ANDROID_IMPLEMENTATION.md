# HUMAN × AI Brain Bridge — Android Sign in with ChatGPT implementation

Status: implementation blueprint only. No OAuth flow, account connection, or new APK has been implemented or tested yet.

## Why this is the simplest no-domain option

HUMAN is an open-source Android client. OpenAI documents an open-source client flow that can let eligible ChatGPT users authorize Responses API requests using their ChatGPT plan. It does not require our own website, custom domain, API key, or relay server for the direct open-source flow.

This is not a connection to a particular ChatGPT conversation. It does not expose ChatGPT chat history, memory, or the ChatGPT app session. HUMAN sends its own Responses API requests with the user-authorized token.

Official documentation:
- https://developers.openai.com/siwc/quickstart
- https://developers.openai.com/siwc/token-sharing-open-source/sign-in
- https://developers.openai.com/siwc/native-mobile
- https://openai.com/policies/sign-in-with-chatgpt-terms/

## Critical eligibility

The current OpenAI quickstart says ChatGPT-plan inference is for eligible ChatGPT Plus and Pro users. The owner's known plan is ChatGPT Go. Therefore do not promise the Go plan can authorize inference. The app should show a clear message if chatgpt.tokens.use.direct is not present in the granted scopes, and leave the local Qwen mode fully usable.

Identity-only sign-in is not sufficient for inference.

## Android public-client flow

Use the system browser (Chrome Custom Tabs), never an embedded WebView.

1. Generate and persist a random installation ext_agent_host_id (UUID URI form) before first sign-in. Reuse it for this app installation.
2. Start a loopback HTTP listener on 127.0.0.1 using a free local port, with exact callback path /auth/callback. Start the listener before opening the browser. Do not use localhost.
3. Generate fresh high-entropy state, OIDC nonce, and PKCE verifier for every attempt; use S256 challenge. Keep pending values only for the current attempt.
4. For first registration open https://auth.openai.com/api/accounts/authorize with URL-encoded parameters: client_id=dynamic_agent_client; agent_name_hint=HUMAN × AI Brain Bridge; stable ext_agent_host_id; response_type=code; exact loopback redirect_uri=http://127.0.0.1:<port>/auth/callback; scopes openid profile email offline_access resource.invoke chatgpt.tokens.use.direct; resource=https://api.openai.com/v1; fresh state, nonce, code_challenge_method=S256, and code_challenge.
5. Validate callback state; handle OAuth errors without exchanging a code. New registration must return an issued client ID (for example oaiapp_...). Persist that ID and never use dynamic_agent_client for token exchange.
6. Exchange authorization code at https://auth.openai.com/api/accounts/oauth/token with form fields grant_type=authorization_code, issued client_id, code, code_verifier, exact same redirect_uri, and resource. No client secret is used for this public open-source flow.
7. Validate ID token signature against OpenAI JWKS, issuer, audience (issued client ID), expiry, and nonce. Use validated sub as account identity.
8. Enable ChatGPT inference only if returned granted scopes include chatgpt.tokens.use.direct and required resource permission. Otherwise mark identity-only/not entitled and do not call Responses API.
9. Store credentials locally under Android app-private storage, encrypted with Android Keystore-backed key. Never send SIWC refresh/access tokens to a remote server; OpenAI SIWC terms require persistent token storage to be local and under user control. Never log tokens.
10. Refresh tokens according to the returned OAuth contract, atomically replacing rotated refresh token and expiry. Support logout, local credential deletion, and revocation where documented.

For returning registrations, retain the issued client ID per validated account and reuse it; keep account profiles separate. Do not trust email as unique account/workspace identity.

## Inference

Use the authorized access token only after scope validation. Discover models using the documented open-source client contract and select a model returned for this profile; do not hardcode a model slug. Send transcript text only by default (ASR stays on device). Do not send local conversation history unless the user opts in. Keep store:false where supported and explain data handling accurately.

## Hybrid routing and UI

Settings:
- Lokální AI (offline) — always available when local GGUF is loaded.
- ChatGPT účet připojen — shown only after verified sign-in.
- Použití tarifu ChatGPT povoleno — shown only if inference scope is granted.
- Pokračovat přes ChatGPT / Pokračovat lokálně.
- Odpojit účet and Smazat místní přihlašovací údaje.
- Visible indicator whenever a message leaves the phone.

Routing:
- Default to local Qwen.
- Online requests require an explicit user selection or clearly enabled preference.
- If not eligible, offline, unauthorized, expired, rate-limited, or over quota, fall back to local Qwen with a visible notice.
- Never silently send microphone audio or conversation history off-device.

## Project integration checklist

- Implement Android ChatGPTAuthManager (PKCE, loopback listener, Custom Tabs, callback state machine).
- Implement strict ID-token/JWKS validation using a maintained OIDC/JWT library; pin versions and validate Android compatibility.
- Implement ChatGPTCredentialStore using Android Keystore + authenticated encryption, per-profile records, atomic updates.
- Implement ChatGPTResponsesClient with HTTPS, timeouts, cancellation, safe error mapping, and scope gate.
- Add Settings UI and hybrid router.
- Add tests for state mismatch, nonce mismatch, bad signature, wrong audience/issuer, missing inference scope, expired/rotated token, cancellation, offline fallback, and redaction.
- Verify INTERNET permission is added only for online mode; cleartext remains disabled.
- Confirm no SIWC tokens are written to cloud, GitHub, backups, logs, or diagnostics.
- Build and install on Redmi A5. Hardware test required; CI compilation alone is not device validation.

## Legal/product gate

Review OpenAI SIWC Terms and any current app-review/branding requirements before distributing. Use HUMAN's real app name; never impersonate OpenAI. Do not ask for ChatGPT password or session cookies.

## Optional fallback

If the user's Go account does not receive chatgpt.tokens.use.direct, retain offline Qwen or offer a separate optional OpenAI API-key relay. API usage is billed separately from ChatGPT Go. Never embed an API key in the APK.