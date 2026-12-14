import { describe, expect, it } from "vitest";
import { formatDistance, formatMinutes, formatPaise, formatRelative, formatWeight, humanize, initials, rupeesToPaise } from "@/lib/format";

describe("money", () => {
  it("formats whole and fractional rupees from paise", () => {
    expect(formatPaise(12_000)).toBe("₹120");
    expect(formatPaise(12_050)).toBe("₹120.50");
    expect(formatPaise(1_00_000_00)).toBe("₹1,00,000");
  });
  it("parses rupees to paise", () => {
    expect(rupeesToPaise(" 49.99 ")).toBe(4999);
  });
});

describe("units", () => {
  it("formats distances, durations and weights", () => {
    expect(formatDistance(850)).toBe("850 m");
    expect(formatDistance(4_250)).toBe("4.3 km");
    expect(formatDistance(42_000)).toBe("42 km");
    expect(formatMinutes(45)).toBe("45 min");
    expect(formatMinutes(120)).toBe("2 h");
    expect(formatMinutes(135)).toBe("2 h 15 min");
    expect(formatWeight(750)).toBe("750 g");
    expect(formatWeight(2_500)).toBe("2.5 kg");
  });
});

describe("relative time", () => {
  const now = Date.parse("2026-12-10T10:00:00Z");
  it("speaks in minutes and hours", () => {
    expect(formatRelative("2026-12-10T09:59:40Z", now)).toBe("just now");
    expect(formatRelative("2026-12-10T09:30:00Z", now)).toBe("30 min ago");
    expect(formatRelative("2026-12-10T12:00:00Z", now)).toBe("in 2 h");
    expect(formatRelative(null, now)).toBe("—");
  });
});

describe("text", () => {
  it("humanizes codes and builds initials", () => {
    expect(humanize("OUT_FOR_DELIVERY")).toBe("Out for delivery");
    expect(initials("Arya Mohan Das")).toBe("AD");
    expect(initials("")).toBe("?");
  });
});
