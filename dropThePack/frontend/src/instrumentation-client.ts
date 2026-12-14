import { ApiError } from "@/lib/api/http";
import { reportClientError } from "@/lib/logging/client-logger";

/**
 * Runs once in the browser before hydration (Next.js `instrumentation-client` convention): reports uncaught errors
 * and unhandled promise rejections to the backend log. Errors caught by an error boundary are reported by
 * `app/error.tsx`; failed API calls by the API client.
 */

/** Browser noise that says nothing about the app. */
const IGNORED = [/ResizeObserver loop/i, /^Script error\.?$/i];

function describe(value: unknown): string {
  if (value instanceof Error) {
    const top = value.stack?.split("\n").slice(0, 4).join(" | ");
    return top && top.includes(value.message) ? top : `${value.name}: ${value.message}${top ? ` | ${top}` : ""}`;
  }
  try {
    return typeof value === "string" ? value : JSON.stringify(value);
  } catch {
    return String(value);
  }
}

try {
  window.addEventListener("error", (event) => {
    const message = event.error ? describe(event.error) : event.message;
    if (!message || IGNORED.some((p) => p.test(message))) return;
    const where = event.filename ? ` at ${event.filename.split("?")[0]}:${event.lineno}:${event.colno}` : "";
    reportClientError({ kind: "crash", message: `Uncaught ${message}${where}` });
  });

  window.addEventListener("unhandledrejection", (event) => {
    const reason: unknown = event.reason;
    // API errors were already handled where they happened (logged by the backend, or reported by the API client).
    if (reason instanceof ApiError) return;
    if (reason instanceof DOMException && reason.name === "AbortError") return;
    const message = describe(reason);
    if (IGNORED.some((p) => p.test(message))) return;
    reportClientError({ kind: "crash", message: `Unhandled promise rejection: ${message}` });
  });
} catch {
  // instrumentation must never break the page
}
