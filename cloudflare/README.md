# NEXORA Cloudflare backend (staging)

This directory contains the first backend foundation for NEXORA.

## Included
- Worker health endpoint.
- D1 schema for users, sessions, conversations, memberships, messages, receipts, attachments, blocks, verification and audit events.
- Durable Object WebSocket placeholder.
- Staging-only Wrangler configuration using D1 and Durable Objects only.

## Cost-conscious configuration
- R2 is intentionally disabled. No R2 subscription, bucket, or paid storage feature is required for this stage.
- Keep media uploads disabled until a no-cost storage approach is selected and its limits are verified.
- Monitor Cloudflare plan limits before enabling traffic or adding services.

## Safety status
This is not a production-ready messenger. Google OIDC verification, NEXORA sessions, authorization, message APIs and WebSocket fanout are not implemented. The API deliberately returns 501 for /v1 routes until secure authentication exists; WebSockets fail closed.

No Firebase project or data is accessed. No production deployment, DNS change, data import or user cutover is included. Do not copy Firebase configuration or Google client secrets into this directory.

## Staging setup
1. Use the existing staging D1 database.
2. Configure least-privilege staging credentials as GitHub Actions secrets; never commit tokens.
3. Deploy only the staging Worker and test /health.
4. Implement and test Google OIDC verification and NEXORA sessions before exposing authenticated API routes.
5. Keep media uploads disabled until storage is explicitly approved.

