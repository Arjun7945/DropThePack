import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError, http } from "@/lib/api/http";
import { session } from "@/lib/auth/session-store";
import { newRequestId, reportClientError, resetClientLogger } from "@/lib/logging/client-logger";
import { maskPath } from "@/lib/logging/server-log";

const json = (status: number, body: unknown, headers: Record<string, string> = {}) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json", ...headers } });

const reportCalls = (fetchMock: ReturnType<typeof vi.fn>) =>
  fetchMock.mock.calls.filter(([url]) => url === "/api/v1/client-logs");

describe("request ids and error reporting", () => {
  beforeEach(() => {
    localStorage.clear();
    resetClientLogger();
    session.signIn({
      accessToken: "access-1",
      accessTokenExpiresAt: new Date(Date.now() + 15 * 60_000).toISOString(),
      refreshToken: "refresh-1",
      userId: "u1",
    });
  });
  afterEach(() => vi.unstubAllGlobals());

  it("creates well-formed ids", () => {
    expect(newRequestId()).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
    expect(newRequestId()).not.toBe(newRequestId());
  });

  it("sends a fresh X-Request-Id on every call", async () => {
    const fetchMock = vi.fn().mockImplementation(() => Promise.resolve(json(200, {})));
    vi.stubGlobal("fetch", fetchMock);
    await http.get("/api/v1/me");
    await http.get("/api/v1/me");
    const ids = fetchMock.mock.calls.map(([, init]) => init.headers["X-Request-Id"]);
    expect(ids[0]).toBeTruthy();
    expect(ids[0]).not.toBe(ids[1]);
  });

  it("reports a 5xx with the server's request id, and keeps it on the error", async () => {
    const fetchMock = vi.fn().mockImplementation((url: string) =>
      Promise.resolve(url === "/api/v1/client-logs" ? new Response(null, { status: 204 })
        : json(500, { code: "INTERNAL", message: "boom", details: {}, requestId: "srv-req-0001" })),
    );
    vi.stubGlobal("fetch", fetchMock);
    const err = await http.get("/api/v1/shipments").catch((e: unknown) => e);
    expect(err).toBeInstanceOf(ApiError);
    expect((err as ApiError).requestId).toBe("srv-req-0001");
    const reports = reportCalls(fetchMock);
    expect(reports).toHaveLength(1);
    const body = JSON.parse(reports[0][1].body);
    expect(body).toMatchObject({ kind: "api", status: 500, errorCode: "INTERNAL", requestId: "srv-req-0001" });
    expect(reports[0][1].keepalive).toBe(true);
  });

  it("reports an unreachable server with the id it sent", async () => {
    const fetchMock = vi.fn().mockImplementation((url: string) =>
      url === "/api/v1/client-logs" ? Promise.resolve(new Response(null, { status: 204 })) : Promise.reject(new TypeError("Failed to fetch")),
    );
    vi.stubGlobal("fetch", fetchMock);
    const err = (await http.get("/api/v1/me").catch((e: unknown) => e)) as ApiError;
    expect(err.isNetwork).toBe(true);
    const sentId = fetchMock.mock.calls[0][1].headers["X-Request-Id"];
    expect(err.requestId).toBe(sentId);
    expect(JSON.parse(reportCalls(fetchMock)[0][1].body)).toMatchObject({ status: 0, errorCode: "NETWORK", requestId: sentId });
  });

  it("does not report 4xx answers (the backend logs those)", async () => {
    const fetchMock = vi.fn().mockResolvedValue(json(422, { code: "PHOTO_REQUIRED", message: "x", details: {} }));
    vi.stubGlobal("fetch", fetchMock);
    await expect(http.post("/api/v1/shipments", {})).rejects.toBeInstanceOf(ApiError);
    expect(reportCalls(fetchMock)).toHaveLength(0);
  });

  it("drops duplicates and caps reports at 10 a minute", () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", fetchMock);
    expect(reportClientError({ kind: "crash", message: "same" })).toBe(true);
    expect(reportClientError({ kind: "crash", message: "same" })).toBe(false);
    for (let i = 0; i < 20; i++) reportClientError({ kind: "crash", message: `m${i}` });
    expect(fetchMock).toHaveBeenCalledTimes(10);
  });
});

describe("server log path masking", () => {
  it("hides tokens and query strings", () => {
    expect(maskPath("/api/v1/media/local/abc.sig")).toBe("/api/v1/media/local/***");
    expect(maskPath("/api/v1/track/tok/rating")).toBe("/api/v1/track/***/rating");
    expect(maskPath("/api/v1/geo/places?q=home&key=x")).toBe("/api/v1/geo/places");
  });
});
