import { session } from "@/lib/auth/session-store";

/**
 * Browser-side error reporting. Problems only the browser can see (a blocked upload, an unreachable server, a page
 * crash, a failing live connection) are sent to `POST /api/v1/client-logs`, so they land in the same log stream as
 * the server side, joined by the request id. Reporting never throws and never blocks the UI.
 */

export const REQUEST_ID_HEADER = "X-Request-Id";

export type ClientLogKind = "api" | "upload" | "realtime" | "crash";

export interface ClientReport {
  kind: ClientLogKind;
  message: string;
  level?: "error" | "warn";
  /** The id of the failed API call, to find its server-side lines. */
  requestId?: string;
  /** HTTP status of the failed call; 0 when the browser blocked or lost it (CORS, offline). */
  status?: number;
  errorCode?: string;
}

/** A new correlation id; falls back to getRandomValues where randomUUID is missing (plain-http LAN addresses). */
export function newRequestId(): string {
  const c = globalThis.crypto;
  if (c?.randomUUID) return c.randomUUID();
  const b = new Uint8Array(16);
  c.getRandomValues(b);
  b[6] = (b[6] & 0x0f) | 0x40;
  b[8] = (b[8] & 0x3f) | 0x80;
  const h = Array.from(b, (x) => x.toString(16).padStart(2, "0")).join("");
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12, 16)}-${h.slice(16, 20)}-${h.slice(20)}`;
}

const WINDOW_MS = 60_000;
const MAX_PER_WINDOW = 10;
const DUPLICATE_MS = 30_000;

/** Leaving a page cancels its running requests, which look exactly like an unreachable server. Not a problem to report. */
let leaving = false;
if (typeof window !== "undefined") {
  window.addEventListener("beforeunload", () => {
    leaving = true;
    // the user may stay (a download link, a cancelled prompt)
    setTimeout(() => (leaving = false), 3_000);
  });
  window.addEventListener("pagehide", () => (leaving = true));
  window.addEventListener("pageshow", () => (leaving = false));
}

let sentAt: number[] = [];
const lastSeen = new Map<string, number>();

/** For tests. */
export function resetClientLogger() {
  sentAt = [];
  lastSeen.clear();
}

/**
 * Sends one report, at most 10 a minute, and drops repeats of the same problem within 30 s.
 * Returns whether it was sent (for tests).
 */
export function reportClientError(report: ClientReport): boolean {
  if (typeof window === "undefined") return false;
  if (leaving && report.status === 0) return false;
  const now = Date.now();
  const key = `${report.kind}|${report.status ?? ""}|${report.errorCode ?? ""}|${report.message}`;
  const seen = lastSeen.get(key);
  if (seen !== undefined && now - seen < DUPLICATE_MS) return false;
  sentAt = sentAt.filter((t) => now - t < WINDOW_MS);
  if (sentAt.length >= MAX_PER_WINDOW) return false;
  sentAt.push(now);
  lastSeen.set(key, now);
  if (lastSeen.size > 200) lastSeen.clear();

  const headers: Record<string, string> = { "Content-Type": "application/json", [REQUEST_ID_HEADER]: newRequestId() };
  // Only a token that is still valid: an expired one would get the report itself rejected with 401.
  const s = session.get();
  if (s.accessToken && s.accessExpiresAt > now) headers.Authorization = `Bearer ${s.accessToken}`;

  const body = {
    level: report.level ?? "error",
    kind: report.kind,
    message: report.message.slice(0, 2000) || "(no message)",
    requestId: report.requestId,
    page: window.location.pathname,
    status: report.status,
    errorCode: report.errorCode,
  };
  try {
    // Plain fetch, not the API client, so a failing report can never report itself.
    void fetch("/api/v1/client-logs", { method: "POST", headers, body: JSON.stringify(body), keepalive: true }).catch(() => {});
  } catch {
    // never let reporting break the page
  }
  return true;
}
