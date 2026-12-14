import { describe, expect, it } from "vitest";
import { notificationTarget } from "@/lib/notifications";
import { safeNext } from "@/features/auth/login-flow";

describe("notificationTarget", () => {
  it("routes by screen", () => {
    expect(notificationTarget({ data: { screen: "FEED" } })).toBe("/deliver/board");
    expect(notificationTarget({ data: { screen: "LEG", segmentId: "s1" } })).toBe("/deliver/my-legs/s1");
    expect(notificationTarget({ data: { screen: "WALLET" } })).toBe("/wallet");
    expect(notificationTarget({ data: { screen: "SHIPMENT" }, shipmentId: "x" })).toBe("/send/x");
  });
  it("falls back to the shipment, then the inbox", () => {
    expect(notificationTarget({ data: {}, shipmentId: "x" })).toBe("/send/x");
    expect(notificationTarget({ data: {} })).toBe("/inbox");
  });
});

describe("safeNext", () => {
  it("only allows same-site paths", () => {
    expect(safeNext("/send/new")).toBe("/send/new");
    expect(safeNext("//evil.example")).toBe("/dashboard");
    expect(safeNext("https://evil.example")).toBe("/dashboard");
    expect(safeNext("/login")).toBe("/dashboard");
    expect(safeNext(null)).toBe("/dashboard");
  });
});
