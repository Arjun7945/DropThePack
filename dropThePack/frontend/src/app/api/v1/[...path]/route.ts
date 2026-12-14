import type { NextRequest } from "next/server";
import { maskPath, serverLog } from "@/lib/logging/server-log";

/**
 * Same-origin proxy to the Spring Boot backend. BACKEND_URL is read at request time, so one built image works
 * against any backend. Only the headers the API needs are forwarded; the client IP goes along as X-Forwarded-For
 * (the backend records it with declarations and uses it for rate limits).
 *
 * Every request carries an `X-Request-Id` (the browser's, or a new one), forwarded to the backend and returned to
 * the browser, and is logged here as one JSON line: the hop the browser cannot see.
 */
const FORWARD_REQUEST_HEADERS = ["authorization", "content-type", "accept", "idempotency-key", "accept-language", "user-agent"];
const DROP_RESPONSE_HEADERS = new Set(["content-encoding", "content-length", "transfer-encoding", "connection"]);
const REQUEST_ID = "x-request-id";
const VALID_REQUEST_ID = /^[A-Za-z0-9-]{8,64}$/;

function backendUrl(): string {
  return (process.env.BACKEND_URL || "http://localhost:8080").replace(/\/$/, "");
}

async function proxy(req: NextRequest, ctx: RouteContext<"/api/v1/[...path]">): Promise<Response> {
  const started = performance.now();
  const { path } = await ctx.params;
  const apiPath = `/api/v1/${path.map(encodeURIComponent).join("/")}`;
  const target = `${backendUrl()}${apiPath}${req.nextUrl.search}`;
  const incomingId = req.headers.get(REQUEST_ID);
  const requestId = incomingId && VALID_REQUEST_ID.test(incomingId) ? incomingId : crypto.randomUUID();

  const headers = new Headers();
  for (const name of FORWARD_REQUEST_HEADERS) {
    const v = req.headers.get(name);
    if (v) headers.set(name, v);
  }
  headers.set(REQUEST_ID, requestId);
  const ip = req.headers.get("x-forwarded-for")?.split(",")[0]?.trim() || req.headers.get("x-real-ip");
  if (ip) headers.set("x-forwarded-for", ip);
  headers.set("x-forwarded-proto", req.nextUrl.protocol.replace(":", ""));

  const fields = { requestId, "http.method": req.method, "http.path": maskPath(apiPath) };
  const hasBody = req.method !== "GET" && req.method !== "HEAD";
  let upstream: Response;
  try {
    upstream = await fetch(target, {
      method: req.method,
      headers,
      body: hasBody ? await req.arrayBuffer() : undefined,
      redirect: "manual",
      cache: "no-store",
    });
  } catch (e) {
    const durationMs = Math.round(performance.now() - started);
    serverLog("ERROR", "proxy", `${req.method} ${fields["http.path"]} -> backend unreachable at ${backendUrl()} (${durationMs} ms)`, {
      ...fields,
      "http.status": 502,
      durationMs,
      backendUnreachable: true,
      error: String(e),
    });
    return Response.json(
      { code: "NETWORK", message: "The Drop the Pack server is not reachable right now. Try again in a moment.", requestId },
      { status: 502, headers: { [REQUEST_ID]: requestId } },
    );
  }

  // time until the backend's response headers; the body is streamed through afterwards
  const durationMs = Math.round(performance.now() - started);
  const level = upstream.status >= 500 ? "ERROR" : upstream.status >= 400 && upstream.status !== 401 && upstream.status !== 404 ? "WARN" : "INFO";
  serverLog(level, "proxy", `${req.method} ${fields["http.path"]} -> ${upstream.status} (${durationMs} ms)`, {
    ...fields,
    "http.status": upstream.status,
    durationMs,
  });

  const out = new Headers();
  upstream.headers.forEach((value, key) => {
    if (!DROP_RESPONSE_HEADERS.has(key.toLowerCase())) out.set(key, value);
  });
  if (!out.has(REQUEST_ID)) out.set(REQUEST_ID, requestId);
  return new Response(upstream.body, { status: upstream.status, statusText: upstream.statusText, headers: out });
}

export const GET = proxy;
export const POST = proxy;
export const PUT = proxy;
export const PATCH = proxy;
export const DELETE = proxy;
