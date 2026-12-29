# NEXORA Cloudflare backend (staging)

This directory contains the first backend foundation for NEXORA.

## Included
- Worker health endpoint.
- D1 schema for users, sessions, conversations, memberships, messages, receipts, attachments, blocks, verification and audit events.
- Durable Object WebSocket placeholder.
- Private R2 binding placeholder.
- Staging-only Wrangler configuration template.

## Safety status
This is not a production-ready messenger. Google OIDC verification, NEXORA sessions, authorization, message APIs, WebSocket fanout and media flows are not implemented. The API deliberately returns 501 for /v1 routes until secure authentication exists; WebSockets fail closed.

No Firebase project or data is accessed. No production deployment, DNS change, data import or user cutover is included. Do not copy Firebase configuration or Google client secrets into this directory.

## Staging prerequisites
1. Enable R2 for the Cloudflare account.
2. Create a staging D1 database and private R2 bucket.
3. Replace the D1 database_id placeholder with the staging database ID.
4. Configure scoped staging credentials as GitHub Actions secrets; never commit tokens.
5. Run migrations against staging, deploy the Worker to staging, then test /health.
6. Implement and test Google OIDC verification and NEXORA sessions before exposing authenticated API routes.

The Cloudflare inventory showed no existing Worker, D1 database or Durable Object namespace for this project. R2 was not enabled at inspection time.