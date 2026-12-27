# HUMAN × AI Brain Bridge — Private Hybrid Connector Specification

Status: implementation plan; not an implemented or deployed connector.

## Decision

- AI mode: hybrid.
- Access: private, paired devices only.
- Local-first: the app must continue to work offline with its imported GGUF model.
- Online mode: use the OpenAI API through a private HTTPS relay. Do not attempt to reuse a ChatGPT app session, scrape ChatGPT, or embed a secret in the APK.
- Optional ChatGPT MCP integration is a separate adapter, not the phone's direct chat transport.

## Important product distinction

A ChatGPT subscription and OpenAI API billing are separate. Calling the OpenAI API from the Android app requires an API account/key and API billing. The API does not automatically inherit this user's ChatGPT subscription, current ChatGPT conversation, or ChatGPT memory. A custom MCP server connected back into ChatGPT is a different direction of communication; current ChatGPT custom MCP availability depends on plan/workspace eligibility. Verify eligibility before promising in-app ChatGPT MCP pairing.

## Architecture

Android app (Redmi A5)
  -> local mode: Whisper.cpp ASR -> local llama.cpp GGUF -> Android offline TTS
  -> online mode: authenticated HTTPS -> private relay -> OpenAI Responses API
  -> automatic fallback to local mode on timeout, offline state, or relay/API error

The relay owns the OpenAI API key in server-side secret storage. Never put API keys, OAuth client secrets, private keys, or long-lived bearer tokens in the APK, repository, logs, or exported diagnostics.

## Private pairing and authentication

1. Deploy relay at a stable HTTPS origin.
2. First-run pairing uses a one-time short-lived pairing code, displayed by the relay owner and entered in the app.
3. Exchange pairing code for a revocable per-device credential. Store it in Android Keystore-backed encrypted storage.
4. Send credential in Authorization header. Rotate/revoke individual devices.
5. Apply rate limits, request size limits, TLS-only transport, replay protection, and server-side authorization on every endpoint.
6. Do not expose a public unauthenticated relay or unrestricted proxy to OpenAI.

If using OAuth for a ChatGPT MCP plugin, implement the applicable MCP OAuth 2.1 discovery/authorization contract rather than inventing a static-token scheme. Keep the MCP endpoint separate from the Android app API.

## Proposed app-facing API

- GET /v1/device/status — authenticated; returns paired device and service status, no secrets.
- POST /v1/chat — authenticated; accepts {message, conversation_id?, model?}; returns response text and request id.
- POST /v1/device/revoke — owner-only; revoke a paired device.
- GET /health — non-sensitive health status only.

Do not expose an endpoint that returns the server's OpenAI API key or arbitrary upstream URL forwarding.

## Android changes required

- Add INTERNET permission only for the explicit online connector feature. Keep cleartext traffic disabled.
- Settings: Hybrid / Local only / Online preferred; private relay URL; Pair device; Revoke device; connection status.
- Local-first routing: local mode remains default; online use must be explicit or controlled by a clearly visible preference.
- Fallback to local model when there is no network, relay auth fails, rate limit occurs, or upstream request fails.
- Show a clear indicator when a message is sent off-device. Ask for confirmation before first online use and before sending attachments/audio.
- Never send raw microphone audio to the relay by default. Run ASR locally and send transcript text only.
- Do not silently upload local conversation history. Send only the current user message and the minimum context needed; allow history sharing to be disabled.
- Redact credentials and message content from logs.

## Proposed tool contract for optional MCP adapter

Read-only:
- get_device_status
- get_local_ai_status

User-data tools (must be scoped to paired user):
- send_message_to_device
- get_recent_conversation (opt-in; limited window)

No arbitrary shell, filesystem, microphone activation, camera activation, or unrestricted device-control tools. Any action that triggers audio recording or changes settings requires an explicit user action in the Android app.

## Deployment and release gates

- No production endpoint or credentials are currently configured.
- Verify the current Android manifest/build before changing permissions.
- Unit and integration tests for pairing, token expiry/revocation, unauthorized access, rate limiting, offline fallback, and redaction.
- Verify local-only mode makes no network requests.
- Verify online requests use HTTPS and never include the API key in client traffic.
- Do not claim hardware validation without testing on the Redmi A5.
- Publish a new APK only after a successful build and tests.

## Required owner inputs before production deployment

- A domain/hosting target for the private relay.
- An OpenAI API account and explicit acceptance of separate API billing, or a decision to keep online mode disabled.
- Confirmation of which devices may pair.


## New finding: Sign in with ChatGPT (SIWC) for open-source clients

Official OpenAI documentation now describes an open-source-client flow that can let eligible users authorize Responses API requests using their ChatGPT plan, without a user-supplied API key or a partner API key. It uses OAuth/PKCE, dynamic client registration, a persisted opaque host ID, and a loopback callback for the open-source flow.

Official references:
- https://developers.openai.com/siwc/quickstart
- https://developers.openai.com/siwc/token-sharing-open-source
- https://developers.openai.com/siwc/native-mobile

Important eligibility constraint: the current quickstart specifically names eligible ChatGPT Plus and Pro users for ChatGPT-plan inference. The user currently has ChatGPT Go, so do not promise that this entitlement is available to their account. Identity-only Sign in with ChatGPT does not grant inference, ChatGPT conversations, or account context. The open-source plan-usage flow is not the same as connecting this ChatGPT conversation or importing its memory/history.

### Preferred no-domain path, subject to eligibility and review

Because HUMAN is an open-source app, investigate the official open-source SIWC client flow before deploying a relay:
- use the system browser (Chrome Custom Tabs), never an embedded WebView;
- use OAuth PKCE, fresh state and nonce, validate ID token and granted scopes;
- persist the stable opaque ext_agent_host_id before first sign-in;
- store tokens in Android Keystore-backed encrypted storage;
- request only documented identity and Responses API scopes;
- call Responses API only when the granted token actually includes the required inference permission;
- send store:false where supported and do not assume this gives access to ChatGPT conversation history;
- support revocation, expiry, logout, and local-only fallback.

Native mobile documentation describes direct app callbacks and public clients, but also notes OpenAI has no dedicated Android SDK/sample for this flow and standard OAuth app review applies. Implement only against the published open-source client contract and validate the app registration/flow in a real test account.

### Routing decision

1. First choice: official SIWC open-source ChatGPT-plan inference if account eligibility and app registration permit it.
2. If the account is not eligible (currently Go is not listed in the quickstart's Plus/Pro eligibility statement), keep local Qwen as default and offer an optional server-side OpenAI API relay. API billing is separate from ChatGPT Go.
3. Do not put an OpenAI API key in the APK. OpenAI explicitly prohibits embedding API keys in mobile apps.
4. The Cloudflare Worker remains an optional API-key relay, not a prerequisite for the SIWC open-source flow.
