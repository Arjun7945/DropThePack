import type { Instrumentation } from "next";
import { maskPath, serverLog } from "@/lib/logging/server-log";

/**
 * Next.js server instrumentation: errors thrown while the Next.js server renders a page or runs a route handler
 * are written as JSON log lines. The digest is the same one `app/error.tsx` shows and reports from the browser.
 */
export const onRequestError: Instrumentation.onRequestError = async (err, request, context) => {
  const message = err instanceof Error ? `${err.name}: ${err.message}` : String(err);
  const digest = typeof err === "object" && err !== null && "digest" in err ? String(err.digest) : undefined;
  const requestId = request.headers["x-request-id"];
  serverLog("ERROR", "next.server", `Server error in ${context.routerKind} ${context.routeType} ${context.routePath}: ${message}`, {
    "http.method": request.method,
    "http.path": maskPath(request.path),
    digest,
    requestId: typeof requestId === "string" ? requestId : undefined,
    stack: err instanceof Error ? err.stack?.split("\n").slice(0, 6).join(" | ") : undefined,
  });
};
