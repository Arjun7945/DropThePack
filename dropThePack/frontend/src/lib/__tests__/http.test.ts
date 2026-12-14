import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError, buildUrl, http, refreshAccessToken } from "@/lib/api/http";
import { session, sessionStore } from "@/lib/auth/session-store";

const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
const tokens = (n: number) => ({
  accessToken: `access-${n}`,
  accessTokenExpiresAt: new Date(Date.now() + 15 * 60_000).toISOString(),
  refreshToken: `refresh-${n}`,
  userId: "u1",
});

describe("http client", () => {
  beforeEach(() => {
    localStorage.clear();
    session.signIn(tokens(1));
  });
  afterEach(() => vi.unstubAllGlobals());

  it("drops empty query values", () => {
    expect(buildUrl("/api/v1/x", { a: 1, b: undefined, c: "", d: null, e: false })).toBe("/api/v1/x?a=1&e=false");
  });

  it("sends the bearer token and parses JSON", async () => {
    const fetchMock = vi.fn().mockResolvedValue(json(200, { ok: true }));
    vi.stubGlobal("fetch", fetchMock);
    await expect(http.get("/api/v1/me")).resolves.toEqual({ ok: true });
    expect(fetchMock.mock.calls[0][1].headers.Authorization).toBe("Bearer access-1");
  });

  it("maps API errors with their code and details", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(422, { code: "VALIDATION_FAILED", message: "Bad", details: { fullName: "Too short" } })));
    const err = await http.post("/api/v1/me", {}).catch((e: unknown) => e);
    expect(err).toBeInstanceOf(ApiError);
    expect((err as ApiError).fieldErrors).toEqual({ fullName: "Too short" });
  });

  it("refreshes once after a 401 and retries", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(json(401, { code: "UNAUTHENTICATED", message: "expired" }))
      .mockResolvedValueOnce(json(200, tokens(2)))
      .mockResolvedValueOnce(json(200, { id: "u1" }));
    vi.stubGlobal("fetch", fetchMock);
    await expect(http.get("/api/v1/me")).resolves.toEqual({ id: "u1" });
    expect(fetchMock.mock.calls[2][1].headers.Authorization).toBe("Bearer access-2");
    expect(sessionStore.getState().refreshToken).toBe("refresh-2");
  });

  it("shares one refresh between concurrent callers", async () => {
    const fetchMock = vi.fn().mockResolvedValue(json(200, tokens(3)));
    vi.stubGlobal("fetch", fetchMock);
    const [a, b] = await Promise.all([refreshAccessToken(), refreshAccessToken()]);
    expect(a).toBe("access-3");
    expect(b).toBe("access-3");
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("signs out when the refresh token is rejected", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(401, { code: "INVALID_REFRESH", message: "no" })));
    await expect(refreshAccessToken()).resolves.toBeNull();
    expect(sessionStore.getState().status).toBe("signedOut");
    expect(localStorage.getItem("dtp.session.v1")).toBeNull();
  });

  it("turns a dead backend into a NETWORK error", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("fetch failed")));
    const err = (await http.get("/api/v1/me").catch((e: unknown) => e)) as ApiError;
    expect(err.isNetwork).toBe(true);
  });
});
