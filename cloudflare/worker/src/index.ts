export interface Env { DB: D1Database; MEDIA: R2Bucket; CHAT_ROOMS: DurableObjectNamespace; ENVIRONMENT: string; }
const json = (value: unknown, status = 200) => new Response(JSON.stringify(value), { status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" } });
export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/health") return json({ service: "NEXORA API", status: "ok", environment: env.ENVIRONMENT ?? "unknown" });
    if (url.pathname === "/v1" || url.pathname.startsWith("/v1/")) return json({ error: "not_implemented", message: "Authentication and API routes are not configured yet." }, 501);
    return json({ error: "not_found" }, 404);
  }
};
export class ChatRoom {
  constructor(private readonly state: DurableObjectState) {}
  async fetch(request: Request): Promise<Response> {
    if (request.headers.get("Upgrade") !== "websocket") return new Response("WebSocket upgrade required", { status: 426 });
    return new Response("Authentication middleware is not configured", { status: 503 });
  }
}