import { describe, expect, it } from "vitest";
import { GSTIN, IFSC, normalizePhone, UPI_ID, VEHICLE_REG } from "@/lib/validators";

describe("normalizePhone", () => {
  it.each([
    ["98470 12345", "+919847012345"],
    ["+91 98470-12345", "+919847012345"],
    ["09847012345", "+919847012345"],
    ["919847012345", "+919847012345"],
  ])("accepts %s", (input, out) => expect(normalizePhone(input)).toBe(out));

  it.each(["12345", "5847012345", "+1 415 555 0100", ""])("rejects %s", (input) => expect(normalizePhone(input)).toBeNull());
});

describe("patterns", () => {
  it("checks Indian identifiers", () => {
    expect(VEHICLE_REG.test("KL 07 AB 1234")).toBe(true);
    expect(VEHICLE_REG.test("")).toBe(true);
    expect(VEHICLE_REG.test("not a plate!")).toBe(false);
    expect(GSTIN.test("29ABCDE1234F1Z5")).toBe(true);
    expect(GSTIN.test("29ABCDE1234F1X5")).toBe(false);
    expect(UPI_ID.test("arya@okhdfc")).toBe(true);
    expect(UPI_ID.test("arya")).toBe(false);
    expect(IFSC.test("HDFC0001234")).toBe(true);
    expect(IFSC.test("HDFC1001234")).toBe(false);
  });
});
