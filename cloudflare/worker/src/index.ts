import { DurableObject } from "cloudflare:workers";

export interface Env {
  DB: D1Database;
  CHAT_ROOMS: DurableObjectNamespace;
  ENVIRONMENT: string;
  GOOGLE_OAUTH_CLIENT_ID?: string;
}

type UserRow = {
  id: string;
  email: string;
  email_verified: number;
  display_name: string;
  avatar_url: string | null;
};

type AuthContext = { user: UserRow; sessionId: string };
type GoogleJwk = JsonWebKey & { kid?: string; alg?: string; use?: string };
type GoogleClaims = {
  iss?: string;
  aud?: string;
  azp?: string;
  sub?: string;
  email?: string;
  email_verified?: boolean | string;
  name?: string;
  picture?: string;
  exp?: number;
  iat?: number;
  nonce?: string;
};

const OWNER_EMAIL = "amirssgtf1390@gmail.com";
const SESSION_TTL_SECONDS = 60 * 60 * 24 * 30;
const MAX_BODY_BYTES = 64 * 1024;
const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store",
  "x-content-type-options": "nosniff",
  "referrer-policy": "no-referrer"
};

let googleKeysCache: { keys: GoogleJwk[]; expiresAt: number } | null = null;

const json = (value: unknown, status = 200) =>
  new Response(JSON.stringify(value), { status, headers: JSON_HEADERS });

const fail = (error: string, status: number) => json({ error }, status);
const nowIso = () => new Date().toISOString();
const uuid = () => crypto.randomUUID();

function base64UrlBytes(value: string): Uint8Array {
  const normalized = value.replace(/-/g, "+").replace(/_/g, "/");
  const padded = normalized + "=".repeat((4 - normalized.length % 4) % 4);
  const raw = atob(padded);
  return Uint8Array.from(raw, (char) => char.charCodeAt(0));
}

function base64UrlEncode(bytes: Uint8Array): string {
  let raw = "";
  for (const byte of bytes) raw += String.fromCharCode(byte);
  return btoa(raw).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

async function sha256Hex(value: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, "0")).join("");
}

async function readJson(request: Request): Promise<Record<string, unknown> | null> {
  const length = Number(request.headers.get("content-length") ?? "0");
  if (length > MAX_BODY_BYTES) return null;
  const text = await request.text();
  if (new TextEncoder().encode(text).byteLength > MAX_BODY_BYTES) return null;
  try {
    const value: unknown = JSON.parse(text);
    return value && typeof value === "object" && !Array.isArray(value)
      ? value as Record<string, unknown>
      : null;
  } catch {
    return null;
  }
}

async function getGoogleKeys(): Promise<GoogleJwk[]> {
  if (googleKeysCache && googleKeysCache.expiresAt > Date.now()) return googleKeysCache.keys;
  const response = await fetch("https://www.googleapis.com/oauth2/v3/certs", {
    headers: { "accept": "application/json" }
  });
  if (!response.ok) throw new Error("Google signing keys unavailable");
  const data = await response.json() as { keys?: GoogleJwk[] };
  if (!Array.isArray(data.keys) || data.keys.length === 0) throw new Error("Google signing keys invalid");
  const cacheControl = response.headers.get("cache-control") ?? "";
  const maxAge = Number(cacheControl.match(/max-age=(\d+)/)?.[1] ?? "300");
  googleKeysCache = { keys: data.keys, expiresAt: Date.now() + Math.min(Math.max(maxAge, 60), 3600) * 1000 };
  return data.keys;
}

async function verifyGoogleIdToken(
  token: string,
  expectedAudience: string,
  expectedNonce: string
): Promise<GoogleClaims | null> {
  const parts = token.split(".");
  if (parts.length !== 3 || token.length > 12000) return null;
  try {
    const header = JSON.parse(new TextDecoder().decode(base64UrlBytes(parts[0]))) as { alg?: string; kid?: string };
    const claims = JSON.parse(new TextDecoder().decode(base64UrlBytes(parts[1]))) as GoogleClaims;
    if (header.alg !== "RS256" || !header.kid) return null;
    const key = (await getGoogleKeys()).find((candidate) => candidate.kid === header.kid);
    if (!key) return null;
    const cryptoKey = await crypto.subtle.importKey(
      "jwk",
      key,
      { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
      false,
      ["verify"]
    );
    const validSignature = await crypto.subtle.verify(
      "RSASSA-PKCS1-v1_5",
      cryptoKey,
      base64UrlBytes(parts[2]),
      new TextEncoder().encode(parts[0] + "." + parts[1])
    );
    const now = Math.floor(Date.now() / 1000);
    const issuerValid = claims.iss === "https://accounts.google.com" || claims.iss === "accounts.google.com";
    const emailVerified = claims.email_verified === true || claims.email_verified === "true";
    if (
      !validSignature ||
      !issuerValid ||
      claims.aud !== expectedAudience ||
      (claims.azp !== undefined && claims.azp !== expectedAudience) ||
      !claims.sub ||
      !claims.email ||
      !emailVerified ||
      !claims.exp ||
      claims.exp <= now ||
      !claims.iat ||
      claims.iat > now + 60 ||
      claims.iat < now - 86400 ||
      claims.nonce !== expectedNonce
    ) return null;
    return claims;
  } catch {
    return null;
  }
}

async function authenticate(request: Request, env: Env): Promise<AuthContext | null> {
  const authorization = request.headers.get("authorization") ?? "";
  const match = authorization.match(/^Bearer ([A-Za-z0-9_-]{40,100})$/);
  if (!match) return null;
  const tokenHash = await sha256Hex(match[1]);
  const row = await env.DB.prepare(
    `SELECT s.id AS session_id, u.id, u.email, u.email_verified, u.display_name, u.avatar_url
     FROM sessions s JOIN users u ON u.id = s.user_id
     WHERE s.token_hash = ? AND s.revoked_at IS NULL AND s.expires_at > ? AND u.email_verified = 1
     LIMIT 1`
  ).bind(tokenHash, nowIso()).first<UserRow & { session_id: string }>();
  if (!row) return null;
  return {
    user: {
      id: row.id,
      email: row.email,
      email_verified: row.email_verified,
      display_name: row.display_name,
      avatar_url: row.avatar_url
    },
    sessionId: row.session_id
  };
}

async function isConversationMember(db: D1Database, conversationId: string, userId: string): Promise<boolean> {
  const row = await db.prepare(
    "SELECT 1 AS allowed FROM conversation_members WHERE conversation_id = ? AND user_id = ? LIMIT 1"
  ).bind(conversationId, userId).first<{ allowed: number }>();
  return !!row;
}

async function audit(
  db: D1Database,
  actorId: string | null,
  eventType: string,
  targetType: string | null,
  targetId: string | null
): Promise<void> {
  await db.prepare(
    "INSERT INTO audit_events (id, actor_user_id, event_type, target_type, target_id) VALUES (?, ?, ?, ?, ?)"
  ).bind(uuid(), actorId, eventType, targetType, targetId).run();
}

async function handleRequest(request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url);
  const path = url.pathname;

  if (request.method === "GET" && path === "/health") {
    return json({ service: "NEXORA API", status: "ok", environment: env.ENVIRONMENT ?? "unknown" });
  }

  if (path === "/v1/auth/google" && request.method === "POST") {
    if (!env.GOOGLE_OAUTH_CLIENT_ID) return fail("google_sign_in_not_configured", 503);
    const body = await readJson(request);
    const idToken = typeof body?.id_token === "string" ? body.id_token : "";
    const nonce = typeof body?.nonce === "string" ? body.nonce : "";
    if (!idToken || nonce.length < 16 || nonce.length > 256) return fail("invalid_sign_in_request", 400);
    const claims = await verifyGoogleIdToken(idToken, env.GOOGLE_OAUTH_CLIENT_ID, nonce);
    if (!claims || !claims.sub || !claims.email) return fail("invalid_google_id_token", 401);

    const nonceHash = await sha256Hex(nonce);
    await env.DB.prepare("DELETE FROM google_auth_nonces WHERE expires_at <= ?").bind(nowIso()).run();
    try {
      await env.DB.prepare("INSERT INTO google_auth_nonces (nonce_hash, expires_at) VALUES (?, ?)")
        .bind(nonceHash, new Date(Date.now() + 10 * 60 * 1000).toISOString()).run();
    } catch {
      return fail("sign_in_nonce_already_used", 409);
    }

    const email = claims.email.trim().toLowerCase();
    const owner = email === OWNER_EMAIL;
    const displayName = owner ? "NEXORA" : (claims.name?.trim().slice(0, 80) || email.split("@")[0]);
    const userId = uuid();
    const user = await env.DB.prepare(
      `INSERT INTO users (id, google_sub, email, email_verified, display_name, avatar_url)
       VALUES (?, ?, ?, 1, ?, ?)
       ON CONFLICT(google_sub) DO UPDATE SET
         email = excluded.email,
         email_verified = 1,
         display_name = excluded.display_name,
         avatar_url = excluded.avatar_url,
         updated_at = ?
       RETURNING id, email, email_verified, display_name, avatar_url`
    ).bind(userId, claims.sub, email, displayName, claims.picture ?? null, nowIso()).first<UserRow>();
    if (!user) return fail("account_creation_failed", 500);

    await env.DB.prepare("INSERT OR IGNORE INTO profiles (user_id) VALUES (?)").bind(user.id).run();
    if (owner) {
      await env.DB.prepare(
        "INSERT OR IGNORE INTO verification_records (user_id, granted_by) VALUES (?, ?)"
      ).bind(user.id, user.id).run();
    }

    const sessionToken = base64UrlEncode(crypto.getRandomValues(new Uint8Array(32)));
    const expiresAt = new Date(Date.now() + SESSION_TTL_SECONDS * 1000).toISOString();
    await env.DB.prepare(
      "INSERT INTO sessions (id, user_id, token_hash, expires_at) VALUES (?, ?, ?, ?)"
    ).bind(uuid(), user.id, await sha256Hex(sessionToken), expiresAt).run();
    await audit(env.DB, user.id, "auth.google.sign_in", "user", user.id);
    return json({
      access_token: sessionToken,
      token_type: "Bearer",
      expires_at: expiresAt,
      user: { ...user, verified: owner || !!(await env.DB.prepare(
        "SELECT 1 FROM verification_records WHERE user_id = ?"
      ).bind(user.id).first()) }
    }, 201);
  }

  if (!path.startsWith("/v1/")) return fail("not_found", 404);
  const auth = await authenticate(request, env);
  if (!auth) return fail("unauthorized", 401);

  const liveMatch = path.match(/^\/v1\/conversations\/([a-f0-9-]{36})\/live$/i);
  if (liveMatch && request.method === "GET") {
    const conversationId = liveMatch[1];
    if (request.headers.get("Upgrade")?.toLowerCase() !== "websocket") return fail("websocket_upgrade_required", 426);
    if (!(await isConversationMember(env.DB, conversationId, auth.user.id))) return fail("conversation_not_found", 404);
    const roomId = env.CHAT_ROOMS.idFromName(conversationId);
    const room = env.CHAT_ROOMS.get(roomId);
    const headers = new Headers(request.headers);
    headers.set("x-nexora-user-id", auth.user.id);
    headers.set("x-nexora-conversation-id", conversationId);
    return room.fetch(new Request(request, { headers }));
  }

  if (path === "/v1/auth/me" && request.method === "GET") {
    const profile = await env.DB.prepare(
      "SELECT username, bio, updated_at FROM profiles WHERE user_id = ?"
    ).bind(auth.user.id).first();
    const verified = !!(await env.DB.prepare(
      "SELECT 1 FROM verification_records WHERE user_id = ?"
    ).bind(auth.user.id).first());
    return json({ user: auth.user, profile, verified });
  }

  if (path === "/v1/auth/logout" && request.method === "POST") {
    await env.DB.prepare("UPDATE sessions SET revoked_at = ? WHERE id = ?")
      .bind(nowIso(), auth.sessionId).run();
    await audit(env.DB, auth.user.id, "auth.logout", "session", auth.sessionId);
    return json({ success: true });
  }

  if (path === "/v1/devices/register" && request.method === "POST") {
    const body = await readJson(request);
    const deviceId = typeof body?.device_id === "string" ? body.device_id : "";
    const publicKey = typeof body?.public_key === "string" ? body.public_key : "";
    if (!/^[a-f0-9-]{36}$/i.test(deviceId) || publicKey.length < 80 || publicKey.length > 2048) {
      return fail("invalid_device_key", 400);
    }
    try {
      await crypto.subtle.importKey("spki", base64UrlBytes(publicKey), { name: "ECDH", namedCurve: "P-256" }, false, []);
    } catch {
      return fail("invalid_device_public_key", 400);
    }
    const existing = await env.DB.prepare("SELECT user_id FROM device_keys WHERE device_id = ?")
      .bind(deviceId).first<{ user_id: string }>();
    if (existing && existing.user_id !== auth.user.id) return fail("device_id_conflict", 409);
    await env.DB.prepare(
      `INSERT INTO device_keys (device_id, user_id, public_key, key_algorithm)
       VALUES (?, ?, ?, 'ECDH-P256')
       ON CONFLICT(device_id) DO UPDATE SET public_key = excluded.public_key,
         updated_at = ?, revoked_at = NULL WHERE device_keys.user_id = excluded.user_id`
    ).bind(deviceId, auth.user.id, publicKey, nowIso()).run();
    return json({ success: true, device_id: deviceId, algorithm: "ECDH-P256" });
  }

  const deviceListMatch = path.match(/^\/v1\/conversations\/([a-f0-9-]{36})\/devices$/i);
  if (deviceListMatch && request.method === "GET") {
    const conversationId = deviceListMatch[1];
    if (!(await isConversationMember(env.DB, conversationId, auth.user.id))) return fail("conversation_not_found", 404);
    const rows = await env.DB.prepare(
      `SELECT m.user_id, d.device_id, d.public_key, d.key_algorithm
       FROM conversation_members m
       LEFT JOIN device_keys d ON d.user_id = m.user_id AND d.revoked_at IS NULL
       WHERE m.conversation_id = ?
       ORDER BY m.user_id, d.created_at`
    ).bind(conversationId).all();
    return json({ devices: rows.results ?? [] });
  }

  if (path === "/v1/profile" && request.method === "GET") {
    const profile = await env.DB.prepare(
      "SELECT username, bio, updated_at FROM profiles WHERE user_id = ?"
    ).bind(auth.user.id).first();
    return json({ profile });
  }

  if (path === "/v1/profile" && request.method === "PUT") {
    const body = await readJson(request);
    if (!body) return fail("invalid_json", 400);
    const username = typeof body.username === "string" ? body.username.trim().toLowerCase() : null;
    const bio = typeof body.bio === "string" ? body.bio.trim() : "";
    if (username !== null && !/^[a-z0-9_]{3,24}$/.test(username)) return fail("invalid_username", 400);
    if (bio.length > 280) return fail("bio_too_long", 400);
    try {
      await env.DB.prepare(
        "UPDATE profiles SET username = ?, bio = ?, updated_at = ? WHERE user_id = ?"
      ).bind(username, bio, nowIso(), auth.user.id).run();
    } catch {
      return fail("username_unavailable", 409);
    }
    return json({ success: true });
  }


  if (path === "/v1/users/search" && request.method === "GET") {
    const query = (url.searchParams.get("q") ?? "").trim().toLowerCase();
    if (query.length < 5 || query.length > 254 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(query)) {
      return fail("exact_email_required", 400);
    }
    const rows = await env.DB.prepare(
      `SELECT id, email, display_name, avatar_url FROM users
       WHERE email = ? AND email_verified = 1 AND id <> ? LIMIT 5`
    ).bind(query, auth.user.id).all();
    return json({ users: rows.results ?? [] });
  }

  if (path === "/v1/saved-messages" && request.method === "GET") {
    const rows = await env.DB.prepare(
      "SELECT id, title, content, created_at, updated_at FROM saved_messages WHERE user_id = ? ORDER BY updated_at DESC LIMIT 200"
    ).bind(auth.user.id).all();
    return json({ saved_messages: rows.results ?? [] });
  }

  if (path === "/v1/saved-messages" && request.method === "POST") {
    const body = await readJson(request);
    const content = typeof body?.content === "string" ? body.content.trim() : "";
    const title = typeof body?.title === "string" ? body.title.trim().slice(0, 100) : "";
    if (!content || content.length > 10000) return fail("invalid_saved_message", 400);
    const id = uuid();
    await env.DB.prepare(
      "INSERT INTO saved_messages (id, user_id, title, content) VALUES (?, ?, ?, ?)"
    ).bind(id, auth.user.id, title || "یادداشت", content).run();
    return json({ id, success: true }, 201);
  }

  const savedMatch = path.match(/^\/v1\/saved-messages\/([a-f0-9-]{36})$/i);
  if (savedMatch && request.method === "DELETE") {
    const result = await env.DB.prepare(
      "DELETE FROM saved_messages WHERE id = ? AND user_id = ?"
    ).bind(savedMatch[1], auth.user.id).run();
    if (!result.meta.changes) return fail("saved_message_not_found", 404);
    return json({ success: true });
  }

  if (path === "/v1/conversations" && request.method === "GET") {
    const rows = await env.DB.prepare(
      `SELECT c.id, c.kind, c.title, c.created_by, c.created_at, c.updated_at,
              m.role AS my_role,
              (SELECT GROUP_CONCAT(u.display_name, '، ') FROM conversation_members cm
               JOIN users u ON u.id = cm.user_id
               WHERE cm.conversation_id = c.id AND cm.user_id <> ?) AS participants
       FROM conversations c JOIN conversation_members m ON m.conversation_id = c.id
       WHERE m.user_id = ? ORDER BY c.updated_at DESC LIMIT 100`
    ).bind(auth.user.id, auth.user.id).all();
    return json({ conversations: rows.results ?? [] });
  }

  if (path === "/v1/conversations" && request.method === "POST") {
    const body = await readJson(request);
    if (!body) return fail("invalid_json", 400);
    const kind = body.kind === "direct" || body.kind === "group" ? body.kind : null;
    const title = typeof body.title === "string" ? body.title.trim().slice(0, 100) : null;
    const requested = Array.isArray(body.member_ids)
      ? body.member_ids.filter((value): value is string => typeof value === "string" && value.length <= 64)
      : [];
    const memberIds = [...new Set([auth.user.id, ...requested])];
    if (!kind || memberIds.length < 2 || memberIds.length > 51 || (kind === "direct" && memberIds.length !== 2)) return fail("invalid_conversation", 400);
    const placeholders = memberIds.map(() => "?").join(",");
    const found = await env.DB.prepare(
      `SELECT COUNT(*) AS count FROM users WHERE id IN (${placeholders}) AND email_verified = 1`
    ).bind(...memberIds).first<{ count: number }>();
    if ((found?.count ?? 0) !== memberIds.length) return fail("member_not_found", 404);

    const conversationId = uuid();
    const statements = [
      env.DB.prepare(
        "INSERT INTO conversations (id, kind, title, created_by) VALUES (?, ?, ?, ?)"
      ).bind(conversationId, kind, title, auth.user.id),
      ...memberIds.map((memberId) => env.DB.prepare(
        "INSERT INTO conversation_members (conversation_id, user_id, role) VALUES (?, ?, ?)"
      ).bind(conversationId, memberId, memberId === auth.user.id ? "owner" : "member"))
    ];
    await env.DB.batch(statements);
    await audit(env.DB, auth.user.id, "conversation.created", "conversation", conversationId);
    return json({ id: conversationId, kind, title, member_ids: memberIds }, 201);
  }

  const messageMatch = path.match(/^\/v1\/conversations\/([a-f0-9-]{36})\/messages$/i);
  if (messageMatch) {
    const conversationId = messageMatch[1];
    if (!(await isConversationMember(env.DB, conversationId, auth.user.id))) return fail("conversation_not_found", 404);

    if (request.method === "GET") {
      const before = url.searchParams.get("before");
      const limitValue = Number(url.searchParams.get("limit") ?? "50");
      const limit = Number.isInteger(limitValue) ? Math.min(Math.max(limitValue, 1), 100) : 50;
      const rows = before
        ? await env.DB.prepare(
          `SELECT id, sender_id, client_nonce, body_ciphertext, created_at, edited_at, deleted_at
           FROM messages WHERE conversation_id = ? AND created_at < ?
           ORDER BY created_at DESC, id DESC LIMIT ?`
        ).bind(conversationId, before, limit).all()
        : await env.DB.prepare(
          `SELECT id, sender_id, client_nonce, body_ciphertext, created_at, edited_at, deleted_at
           FROM messages WHERE conversation_id = ?
           ORDER BY created_at DESC, id DESC LIMIT ?`
        ).bind(conversationId, limit).all();
      return json({ messages: rows.results ?? [] });
    }

    if (request.method === "POST") {
      const body = await readJson(request);
      const ciphertext = typeof body?.body_ciphertext === "string" ? body.body_ciphertext : "";
      const clientNonce = typeof body?.client_nonce === "string" ? body.client_nonce : "";
      if (!ciphertext || ciphertext.length > 48000 || !/^[A-Za-z0-9_-]{8,128}$/.test(clientNonce)) {
        return fail("invalid_message", 400);
      }
      if (ciphertext.startsWith("{")) {
        let envelope: { version?: unknown; algorithm?: unknown; envelopes?: Record<string, unknown> };
        try { envelope = JSON.parse(ciphertext) as typeof envelope; }
        catch { return fail("invalid_encrypted_envelope", 400); }
        if (envelope.version !== 1 ||
            envelope.algorithm !== "ECDH-P256-HKDF-SHA256+A256GCM" ||
            !envelope.envelopes || typeof envelope.envelopes !== "object" || Array.isArray(envelope.envelopes)) {
          return fail("unsupported_encrypted_envelope", 400);
        }
        const registered = await env.DB.prepare(
          `SELECT d.device_id
           FROM conversation_members m
           LEFT JOIN device_keys d ON d.user_id = m.user_id AND d.revoked_at IS NULL
           WHERE m.conversation_id = ?`
        ).bind(conversationId).all<{ device_id: string | null }>();
        const deviceRows = registered.results ?? [];
        if (deviceRows.some((row) => !row.device_id)) return fail("member_device_key_missing", 409);
        const expected = deviceRows.map((row) => row.device_id as string).sort();
        const supplied = Object.keys(envelope.envelopes).sort();
        if (expected.length === 0 || expected.length !== supplied.length ||
            expected.some((deviceId, index) => deviceId !== supplied[index])) {
          return fail("recipient_device_set_mismatch", 409);
        }
      } else if (!ciphertext.startsWith("NEXORA-ENC:v1:")) {
        return fail("encrypted_payload_required", 400);
      }
      const messageId = uuid();
      try {
        await env.DB.prepare(
          "INSERT INTO messages (id, conversation_id, sender_id, client_nonce, body_ciphertext) VALUES (?, ?, ?, ?, ?)"
        ).bind(messageId, conversationId, auth.user.id, clientNonce, ciphertext).run();
        await env.DB.prepare("UPDATE conversations SET updated_at = ? WHERE id = ?")
          .bind(nowIso(), conversationId).run();
      } catch {
        return fail("duplicate_or_invalid_message", 409);
      }
      const createdAt = nowIso();
      try {
        const room = env.CHAT_ROOMS.get(env.CHAT_ROOMS.idFromName(conversationId));
        await room.fetch("https://chat-room/broadcast", {
          method: "POST",
          headers: { "content-type": "application/json" },
          body: JSON.stringify({
            type: "message_created",
            conversation_id: conversationId,
            message_id: messageId,
            sender_id: auth.user.id,
            created_at: createdAt
          })
        });
      } catch {
        // The persisted message remains available through the history endpoint.
      }
      return json({ id: messageId, conversation_id: conversationId, sender_id: auth.user.id, created_at: createdAt }, 201);
    }
  }

  const verificationMatch = path.match(/^\/v1\/admin\/users\/([a-f0-9-]{36})\/verification$/i);
  if (verificationMatch && request.method === "PUT") {
    if (auth.user.email.toLowerCase() !== OWNER_EMAIL || auth.user.email_verified !== 1) {
      return fail("forbidden", 403);
    }
    const targetId = verificationMatch[1];
    if (targetId === auth.user.id) return fail("owner_verification_is_reserved", 403);
    const body = await readJson(request);
    if (typeof body?.verified !== "boolean") return fail("invalid_request", 400);
    const target = await env.DB.prepare("SELECT id FROM users WHERE id = ?").bind(targetId).first();
    if (!target) return fail("user_not_found", 404);
    if (body.verified) {
      await env.DB.prepare(
        "INSERT INTO verification_records (user_id, granted_by) VALUES (?, ?) ON CONFLICT(user_id) DO NOTHING"
      ).bind(targetId, auth.user.id).run();
      await audit(env.DB, auth.user.id, "verification.granted", "user", targetId);
    } else {
      await env.DB.prepare("DELETE FROM verification_records WHERE user_id = ?").bind(targetId).run();
      await audit(env.DB, auth.user.id, "verification.revoked", "user", targetId);
    }
    return json({ success: true, verified: body.verified });
  }

  return fail("not_found", 404);
}

function withCors(response: Response, request: Request): Response {
  const origin = request.headers.get("Origin") ?? "";
  const allowedOrigin = /^http:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/.test(origin);
  const headers = new Headers(response.headers);
  headers.set("Vary", "Origin");
  if (allowedOrigin) {
    headers.set("Access-Control-Allow-Origin", origin);
    headers.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
    headers.set("Access-Control-Allow-Headers", "Content-Type, Authorization");
    headers.set("Access-Control-Max-Age", "86400");
  }
  return new Response(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers
  });
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const origin = request.headers.get("Origin") ?? "";
    const allowedOrigin = /^http:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/.test(origin);
    if (request.method === "OPTIONS") {
      const headers = new Headers();
      if (allowedOrigin) {
        headers.set("Access-Control-Allow-Origin", origin);
        headers.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        headers.set("Access-Control-Allow-Headers", "Content-Type, Authorization");
        headers.set("Access-Control-Max-Age", "86400");
        headers.set("Vary", "Origin");
      }
      return new Response(null, { status: 204, headers });
    }
    try {
      return withCors(await handleRequest(request, env), request);
    } catch {
      return withCors(fail("internal_error", 500), request);
    }
  }
};

export class ChatRoom extends DurableObject<Env> {
  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);
    if (url.pathname === "/broadcast" && request.method === "POST") {
      let event: Record<string, unknown>;
      try { event = await request.json() as Record<string, unknown>; }
      catch { return new Response("invalid event", { status: 400 }); }
      const payload = JSON.stringify(event);
      for (const socket of this.ctx.getWebSockets()) {
        try { socket.send(payload); } catch { /* stale socket */ }
      }
      return new Response("ok");
    }

    if (request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
      return new Response("WebSocket upgrade required", { status: 426 });
    }
    const userId = request.headers.get("x-nexora-user-id");
    const conversationId = request.headers.get("x-nexora-conversation-id");
    if (!userId || !conversationId) return new Response("unauthorized", { status: 401 });

    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    this.ctx.acceptWebSocket(server, [`user:${userId}`]);
    server.serializeAttachment({ userId, conversationId, connectedAt: Date.now() });
    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(socket: WebSocket, message: string | ArrayBuffer): Promise<void> {
    if (typeof message === "string" && message === "ping") socket.send("pong");
  }

  async webSocketClose(socket: WebSocket, code: number, reason: string): Promise<void> {
    if (code >= 1000 && code < 5000 && ![1004, 1005, 1006, 1015].includes(code)) {
      socket.close(code, reason);
    } else {
      socket.close();
    }
  }

  async webSocketError(socket: WebSocket): Promise<void> {
    try { socket.close(1011, "socket error"); } catch { /* already closed */ }
  }
}