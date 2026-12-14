import { config } from "@/lib/config";
import { session } from "@/lib/auth/session-store";
import { newRequestId, REQUEST_ID_HEADER, reportClientError } from "@/lib/logging/client-logger";
import type { SessionTokens } from "./types";

/** The backend's error body: `{code, message, details, requestId}`, plus NETWORK for transport failures. */
export class ApiError extends Error {
  constructor(
    readonly code: string,
    message: string,
    readonly status?: number,
    readonly details: Record<string, unknown> = {},
    /** The request's correlation id: quote it to find the request in the server logs. */
    readonly requestId?: string,
  ) {
    super(message);
    this.name = "ApiError";
  }

  get isNetwork() {
    return this.code === "NETWORK";
  }

  get isUnauthenticated() {
    return this.status === 401;
  }

  /** Field errors of a VALIDATION_FAILED response, keyed by field name. */
  get fieldErrors(): Record<string, string> {
    if (this.code !== "VALIDATION_FAILED") return {};
    return Object.fromEntries(Object.entries(this.details).map(([k, v]) => [k, String(v)]));
  }

  static from(error: unknown): ApiError {
    if (error instanceof ApiError) return error;
    if (error instanceof Error) return new ApiError("UNKNOWN", error.message);
    return new ApiError("UNKNOWN", "Something went wrong");
  }
}

export type Query = Record<string, string | number | boolean | null | undefined>;

export interface RequestOptions {
  method?: "GET" | "POST" | "PUT" | "PATCH" | "DELETE";
  body?: unknown;
  query?: Query;
  /** Send the bearer token (default true). */
  auth?: boolean;
  idempotencyKey?: string;
  signal?: AbortSignal;
}

type Listener = () => void;
const expiredListeners = new Set<Listener>();

/** Called when the session can no longer be refreshed (the user must sign in again). */
export function onSessionExpired(listener: Listener): () => void {
  expiredListeners.add(listener);
  return () => expiredListeners.delete(listener);
}

/** Refresh slightly before expiry so a request never leaves with a token that dies in flight. */
const REFRESH_SKEW_MS = 30_000;
let refreshing: Promise<string | null> | null = null;

export function buildUrl(path: string, query?: Query): string {
  const params = new URLSearchParams();
  for (const [k, v] of Object.entries(query ?? {})) {
    if (v !== undefined && v !== null && v !== "") params.set(k, String(v));
  }
  const qs = params.toString();
  return `${config.apiBase}${path}${qs ? `?${qs}` : ""}`;
}

async function parseError(res: Response, sentId?: string): Promise<ApiError> {
  let requestId = res.headers.get(REQUEST_ID_HEADER) ?? sentId;
  try {
    const body = (await res.json()) as { code?: string; message?: string; details?: Record<string, unknown>; requestId?: string };
    requestId = body?.requestId ?? requestId;
    if (body && typeof body.code === "string") {
      return new ApiError(body.code, body.message ?? "Something went wrong", res.status, body.details ?? {}, requestId);
    }
  } catch {
    // not JSON
  }
  if (res.status === 502 || res.status === 503 || res.status === 504) {
    return new ApiError("NETWORK", "The server is not reachable right now. Try again in a moment.", res.status, {}, requestId);
  }
  return new ApiError(`HTTP_${res.status}`, `The server returned an error (${res.status}).`, res.status, {}, requestId);
}

/**
 * Reports the failures the backend cannot log as its own: an unreachable server (NETWORK) and 5xx answers.
 * 4xx are not reported, because the backend already logs each one with its error code.
 */
function reportIfServerSide(e: ApiError, method: string, path: string) {
  if (!e.isNetwork && !(e.status !== undefined && e.status >= 500)) return;
  reportClientError({
    kind: "api",
    message: `${method} ${path.split("?")[0]} failed: ${e.message}`,
    requestId: e.requestId,
    status: e.status ?? 0,
    errorCode: e.code,
  });
}

/**
 * Exchanges the refresh token for a new access token. Concurrent callers share one request (single flight).
 * A refresh rejected with 400/401 ends the session; a network failure keeps it so the user can retry.
 */
export function refreshAccessToken(): Promise<string | null> {
  if (refreshing) return refreshing;
  const refreshToken = session.get().refreshToken;
  if (!refreshToken) return Promise.resolve(null);
  refreshing = (async () => {
    try {
      const res = await fetch(buildUrl("/api/v1/auth/refresh"), {
        method: "POST",
        headers: { "Content-Type": "application/json", [REQUEST_ID_HEADER]: newRequestId() },
        body: JSON.stringify({ refreshToken }),
      });
      if (res.status === 400 || res.status === 401) {
        session.signOut();
        expiredListeners.forEach((l) => l());
        return null;
      }
      if (!res.ok) throw await parseError(res);
      const tokens = (await res.json()) as SessionTokens;
      session.signIn(tokens);
      return tokens.accessToken;
    } catch (e) {
      if (e instanceof ApiError) throw e;
      throw new ApiError("NETWORK", "Could not reach the server. Check your connection.");
    } finally {
      refreshing = null;
    }
  })();
  return refreshing;
}

/** A valid access token, refreshing first when it is about to expire. */
export async function freshAccessToken(): Promise<string | null> {
  const s = session.get();
  if (s.accessToken && s.accessExpiresAt - REFRESH_SKEW_MS > Date.now()) return s.accessToken;
  if (!s.refreshToken) return null;
  return refreshAccessToken();
}

/** Each attempt gets its own id, so a retry after a token refresh is a separate line in the logs. */
async function send(path: string, opts: RequestOptions, token: string | null): Promise<{ res: Response; requestId: string }> {
  const requestId = newRequestId();
  const headers: Record<string, string> = { Accept: "application/json", [REQUEST_ID_HEADER]: requestId };
  if (opts.body !== undefined) headers["Content-Type"] = "application/json";
  if (token) headers.Authorization = `Bearer ${token}`;
  if (opts.idempotencyKey) headers["Idempotency-Key"] = opts.idempotencyKey;
  try {
    const res = await fetch(buildUrl(path, opts.query), {
      method: opts.method ?? "GET",
      headers,
      body: opts.body === undefined ? undefined : JSON.stringify(opts.body),
      signal: opts.signal,
    });
    return { res, requestId };
  } catch (e) {
    if (e instanceof DOMException && e.name === "AbortError") throw e;
    throw new ApiError("NETWORK", "Could not reach the server. Check your connection.", undefined, {}, requestId);
  }
}

/** Calls the API and returns the parsed JSON body (or undefined for 204). Retries once after a 401. */
export async function request<T>(path: string, opts: RequestOptions = {}): Promise<T> {
  try {
    return await requestOnce<T>(path, opts);
  } catch (e) {
    if (e instanceof ApiError) reportIfServerSide(e, opts.method ?? "GET", path);
    throw e;
  }
}

async function requestOnce<T>(path: string, opts: RequestOptions): Promise<T> {
  const auth = opts.auth ?? true;
  let token = auth ? await freshAccessToken() : null;
  let { res, requestId } = await send(path, opts, token);
  if (res.status === 401 && auth && session.get().refreshToken) {
    token = await refreshAccessToken();
    if (token) ({ res, requestId } = await send(path, opts, token));
  }
  if (!res.ok) throw await parseError(res, requestId);
  if (res.status === 204) return undefined as T;
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export const http = {
  get: <T>(path: string, query?: Query, opts?: Omit<RequestOptions, "method" | "query">) =>
    request<T>(path, { ...opts, method: "GET", query }),
  post: <T>(path: string, body?: unknown, opts?: Omit<RequestOptions, "method" | "body">) =>
    request<T>(path, { ...opts, method: "POST", body }),
  put: <T>(path: string, body?: unknown, opts?: Omit<RequestOptions, "method" | "body">) =>
    request<T>(path, { ...opts, method: "PUT", body }),
  patch: <T>(path: string, body?: unknown, opts?: Omit<RequestOptions, "method" | "body">) =>
    request<T>(path, { ...opts, method: "PATCH", body }),
  del: <T>(path: string, body?: unknown, opts?: Omit<RequestOptions, "method" | "body">) =>
    request<T>(path, { ...opts, method: "DELETE", body }),
};
