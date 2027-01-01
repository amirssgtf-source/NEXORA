import { afterAll, beforeAll, describe, expect, it, vi } from "vitest";
import { applyD1Migrations } from "cloudflare:test";
import { env, exports } from "cloudflare:workers";

type TestEnv = typeof env & {
  TEST_MIGRATIONS: Parameters<typeof applyD1Migrations>[1];
};

const testEnv = env as TestEnv;
const worker = exports.default;

function base64Url(value: string | Uint8Array): string {
  const bytes = typeof value === "string" ? new TextEncoder().encode(value) : value;
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

async function sha256Hex(value: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, "0")).join("");
}

function newToken(): string {
  return base64Url(crypto.getRandomValues(new Uint8Array(32)));
}

async function seedUser(email: string): Promise<string> {
  const id = crypto.randomUUID();
  await env.DB.prepare(
    "INSERT INTO users (id, google_sub, email, email_verified, display_name, avatar_url) VALUES (?, ?, ?, 1, ?, NULL)"
  ).bind(id, `google-${id}`, email, email.split("@")[0]).run();
  await env.DB.prepare("INSERT INTO profiles (user_id) VALUES (?)").bind(id).run();
  return id;
}

async function seedSession(userId: string, options: { expiresAt?: string; revokedAt?: string | null } = {}): Promise<string> {
  const token = newToken();
  await env.DB.prepare(
    "INSERT INTO sessions (id, user_id, token_hash, expires_at, revoked_at) VALUES (?, ?, ?, ?, ?)"
  ).bind(
    crypto.randomUUID(),
    userId,
    await sha256Hex(token),
    options.expiresAt ?? new Date(Date.now() + 60 * 60 * 1000).toISOString(),
    options.revokedAt ?? null
  ).run();
  return token;
}

async function seedConversation(memberIds: string[]): Promise<string> {
  const id = crypto.randomUUID();
  const statements = [
    env.DB.prepare(
      "INSERT INTO conversations (id, kind, title, created_by) VALUES (?, 'direct', NULL, ?)"
    ).bind(id, memberIds[0]),
    ...memberIds.map((memberId, index) => env.DB.prepare(
      "INSERT INTO conversation_members (conversation_id, user_id, role) VALUES (?, ?, ?)"
    ).bind(id, memberId, index === 0 ? "owner" : "member"))
  ];
  await env.DB.batch(statements);
  return id;
}

async function apiRequest(token: string, path: string, init: RequestInit = {}): Promise<Response> {
  const headers = new Headers(init.headers);
  headers.set("Authorization", `Bearer ${token}`);
  return worker.fetch(new Request(`https://nexora.test${path}`, { ...init, headers }));
}

async function signedGoogleToken(
  privateKey: CryptoKey,
  audience: string,
  email: string,
  nonce: string
): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const header = base64Url(JSON.stringify({ alg: "RS256", kid: "nexora-test-key", typ: "JWT" }));
  const claims = base64Url(JSON.stringify({
    iss: "https://accounts.google.com",
    aud: audience,
    sub: `google-sub-${crypto.randomUUID()}`,
    email,
    email_verified: true,
    name: "NEXORA Test User",
    iat: now,
    exp: now + 3600,
    nonce
  }));
  const signingInput = `${header}.${claims}`;
  const signature = new Uint8Array(await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    privateKey,
    new TextEncoder().encode(signingInput)
  ));
  return `${signingInput}.${base64Url(signature)}`;
}

beforeAll(async () => {
  await applyD1Migrations(env.DB, testEnv.TEST_MIGRATIONS);
});

afterAll(() => {
  vi.unstubAllGlobals();
});

describe("NEXORA Worker health and sessions", () => {
  it("returns a staging-independent health response", async () => {
    const response = await worker.fetch(new Request("https://nexora.test/health"));
    expect(response.status).toBe(200);
    await expect(response.json()).resolves.toMatchObject({
      service: "NEXORA API",
      status: "ok",
      environment: "test"
    });
  });

  it("rejects missing, expired, and revoked sessions", async () => {
    const userId = await seedUser(`session-${crypto.randomUUID()}@example.com`);
    const expired = await seedSession(userId, {
      expiresAt: new Date(Date.now() - 60_000).toISOString()
    });
    const revoked = await seedSession(userId, {
      revokedAt: new Date().toISOString()
    });

    const missingResponse = await worker.fetch(new Request("https://nexora.test/v1/auth/me"));
    const expiredResponse = await apiRequest(expired, "/v1/auth/me");
    const revokedResponse = await apiRequest(revoked, "/v1/auth/me");

    expect(missingResponse.status).toBe(401);
    expect(expiredResponse.status).toBe(401);
    expect(revokedResponse.status).toBe(401);
  });

  it("allows a valid session to read only its own authenticated profile", async () => {
    const userId = await seedUser(`profile-${crypto.randomUUID()}@example.com`);
    const token = await seedSession(userId);

    const response = await apiRequest(token, "/v1/auth/me");
    expect(response.status).toBe(200);
    await expect(response.json()).resolves.toMatchObject({
      user: { id: userId, email_verified: 1 },
      verified: false
    });
  });
});

describe("NEXORA authorization boundaries", () => {
  it("allows only the configured owner to grant verification and protects the owner's badge", async () => {
    const ownerId = await seedUser("amirssgtf1390@gmail.com");
    const memberId = await seedUser(`member-${crypto.randomUUID()}@example.com`);
    const nonOwnerId = await seedUser(`ordinary-${crypto.randomUUID()}@example.com`);
    const ownerToken = await seedSession(ownerId);
    const nonOwnerToken = await seedSession(nonOwnerId);

    const grant = await apiRequest(ownerToken, `/v1/admin/users/${memberId}/verification`, {
      method: "PUT",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ verified: true })
    });
    expect(grant.status).toBe(200);
    const record = await env.DB.prepare(
      "SELECT user_id, granted_by FROM verification_records WHERE user_id = ?"
    ).bind(memberId).first<{ user_id: string; granted_by: string }>();
    expect(record).toEqual({ user_id: memberId, granted_by: ownerId });

    const selfRevoke = await apiRequest(ownerToken, `/v1/admin/users/${ownerId}/verification`, {
      method: "PUT",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ verified: false })
    });
    expect(selfRevoke.status).toBe(403);

    const forbiddenGrant = await apiRequest(nonOwnerToken, `/v1/admin/users/${memberId}/verification`, {
      method: "PUT",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ verified: false })
    });
    expect(forbiddenGrant.status).toBe(403);
  });

  it("does not reveal a conversation to a non-member", async () => {
    const memberId = await seedUser(`chat-member-${crypto.randomUUID()}@example.com`);
    const outsiderId = await seedUser(`outsider-${crypto.randomUUID()}@example.com`);
    const conversationId = await seedConversation([memberId]);
    const outsiderToken = await seedSession(outsiderId);

    const history = await apiRequest(
      outsiderToken,
      `/v1/conversations/${conversationId}/messages`
    );
    const live = await apiRequest(
      outsiderToken,
      `/v1/conversations/${conversationId}/live`,
      { headers: { Upgrade: "websocket" } }
    );

    expect(history.status).toBe(404);
    expect(live.status).toBe(404);
  });
});

describe("NEXORA message persistence", () => {
  it("persists an encrypted message once and rejects a duplicate client nonce", async () => {
    const senderId = await seedUser(`sender-${crypto.randomUUID()}@example.com`);
    const recipientId = await seedUser(`recipient-${crypto.randomUUID()}@example.com`);
    const conversationId = await seedConversation([senderId, recipientId]);
    const token = await seedSession(senderId);
    const payload = {
      body_ciphertext: "NEXORA-ENC:v1:test-ciphertext",
      client_nonce: `nonce-${crypto.randomUUID()}`
    };
    const request = () => apiRequest(token, `/v1/conversations/${conversationId}/messages`, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify(payload)
    });

    const first = await request();
    const duplicate = await request();

    expect(first.status).toBe(201);
    expect(duplicate.status).toBe(409);
    const rows = await env.DB.prepare(
      "SELECT COUNT(*) AS count FROM messages WHERE conversation_id = ? AND sender_id = ?"
    ).bind(conversationId, senderId).first<{ count: number }>();
    expect(rows?.count).toBe(1);
  });
});

describe("Google sign-in nonce protection", () => {
  it("accepts a valid signed ID token once and rejects its replay", async () => {
    const keyPair = await crypto.subtle.generateKey(
      {
        name: "RSASSA-PKCS1-v1_5",
        modulusLength: 2048,
        publicExponent: new Uint8Array([1, 0, 1]),
        hash: "SHA-256"
      },
      true,
      ["sign", "verify"]
    );
    const exported = await crypto.subtle.exportKey("jwk", keyPair.publicKey);
    const jwk = { ...exported, kid: "nexora-test-key", alg: "RS256", use: "sig" };
    vi.stubGlobal("fetch", vi.fn(async () => new Response(JSON.stringify({ keys: [jwk] }), {
      status: 200,
      headers: { "content-type": "application/json", "cache-control": "public, max-age=300" }
    })));

    const nonce = `nexora-nonce-${crypto.randomUUID()}`;
    const email = `google-login-${crypto.randomUUID()}@example.com`;
    const idToken = await signedGoogleToken(keyPair.privateKey, "test-client-id", email, nonce);
    const signIn = () => worker.fetch(new Request("https://nexora.test/v1/auth/google", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ id_token: idToken, nonce })
    }));

    const first = await signIn();
    const replay = await signIn();

    expect(first.status).toBe(201);
    expect(replay.status).toBe(409);
    await expect(replay.json()).resolves.toMatchObject({ error: "sign_in_nonce_already_used" });
  });
});
