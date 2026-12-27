# HUMAN × AI — ChatGPT MCP connector

This is the connector between ChatGPT-compatible MCP clients and the HUMAN Android app. It is separate from the optional OpenAI API relay.

## MCP tools

- `get_device_status`: online state and local AI status.
- `send_message_to_device`: queue text for the paired phone; it never starts the microphone.
- `get_recent_conversation`: read only the text explicitly returned by the phone.

The Android app must be open and online to poll and process queued requests. The connector does not wake a sleeping/offline phone and does not expose shell, files, camera, microphone, or arbitrary device control.

## Deploy

1. Create a Cloudflare account and install Wrangler in a trusted development environment.
2. From this directory run `npx wrangler deploy`.
3. Set two independent secrets:
   - `npx wrangler secret put MCP_TOKEN` — bearer token configured in the MCP client.
   - `npx wrangler secret put DEVICE_TOKEN` — separate bearer token stored in HUMAN's Android connector settings.
4. Use the Worker URL ending in `/mcp` as the remote MCP endpoint.

No secrets belong in Git, the APK source, or chat messages. The current prototype uses static bearer tokens; before public distribution, replace MCP_TOKEN with a reviewed OAuth 2.1 authorization flow and add owner-managed device pairing, token rotation, revocation, and rate limits.

## ChatGPT availability

A reachable MCP endpoint does not itself grant ChatGPT account access. ChatGPT plan/workspace settings determine whether a custom MCP app can be added. If the account does not support custom MCP connections, the same endpoint remains usable by other MCP clients and API-based agents.

## Data handling

- Only text is sent; raw audio is never uploaded.
- Messages are queued until the phone polls.
- Conversation text is stored in the Durable Object and limited to the latest 100 exchanges.
- Do not use real credentials until deployment, authentication, and access controls have been reviewed.
