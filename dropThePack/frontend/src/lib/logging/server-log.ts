/**
 * Server-side (Next.js) logging: one JSON object per line on stdout, in the same nested Elastic Common Schema shape
 * as the backend's (`{"log":{"level":…},"http":{"status":…},"requestId":…}`), so one log query covers both.
 * Never log bodies, tokens or full URLs with query strings.
 */

type Level = "DEBUG" | "INFO" | "WARN" | "ERROR";

/** `{"http.status": 200}` → `{"http": {"status": 200}}`; undefined values are left out. */
function nest(flat: Record<string, unknown>): Record<string, unknown> {
  const out: Record<string, unknown> = {};
  for (const [key, value] of Object.entries(flat)) {
    if (value === undefined) continue;
    const parts = key.split(".");
    let node = out;
    for (const part of parts.slice(0, -1)) {
      if (typeof node[part] !== "object" || node[part] === null) node[part] = {};
      node = node[part] as Record<string, unknown>;
    }
    node[parts[parts.length - 1]] = value;
  }
  return out;
}

export function serverLog(level: Level, logger: string, message: string, fields: Record<string, unknown> = {}): void {
  const line = JSON.stringify(
    nest({
      "@timestamp": new Date().toISOString(),
      "log.level": level,
      "log.logger": logger,
      "service.name": "dropthepack-web",
      message,
      ...fields,
    }),
  );
  if (level === "ERROR" || level === "WARN") console.error(line);
  else console.log(line);
}

/** Same masking as the backend: token path segments become `***`, the query string is dropped. */
export function maskPath(path: string): string {
  const noQuery = path.split("?")[0];
  return noQuery.replace(/^(\/api\/v1\/(?:media\/local|track|kyc\/digilocker\/callback))\/[^/]+/, "$1/***");
}
