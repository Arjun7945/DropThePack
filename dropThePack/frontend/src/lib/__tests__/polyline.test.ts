import { describe, expect, it } from "vitest";
import { bounds, decodePolyline, haversine, pointAlong, progressOn, slicePath } from "@/lib/geo/polyline";

describe("decodePolyline", () => {
  it("decodes Google's reference example", () => {
    const pts = decodePolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@");
    expect(pts).toHaveLength(3);
    expect(pts[0].lat).toBeCloseTo(38.5, 5);
    expect(pts[0].lng).toBeCloseTo(-120.2, 5);
    expect(pts[2].lat).toBeCloseTo(43.252, 5);
    expect(pts[2].lng).toBeCloseTo(-126.453, 5);
  });

  it("returns nothing for an empty or missing polyline", () => {
    expect(decodePolyline("")).toEqual([]);
    expect(decodePolyline(null)).toEqual([]);
  });
});

describe("geometry", () => {
  const kochi = { lat: 9.9312, lng: 76.2673 };
  const thrissur = { lat: 10.5276, lng: 76.2144 };

  it("measures Kochi to Thrissur at about 66 km", () => {
    const d = haversine(kochi, thrissur);
    expect(d).toBeGreaterThan(64_000);
    expect(d).toBeLessThan(68_000);
  });

  it("finds a point halfway along a path", () => {
    const mid = pointAlong([kochi, thrissur], 0.5)!;
    expect(mid.lat).toBeCloseTo((kochi.lat + thrissur.lat) / 2, 2);
  });

  it("boxes the points", () => {
    expect(bounds([kochi, thrissur])).toEqual([
      [76.2144, 9.9312],
      [76.2673, 10.5276],
    ]);
    expect(bounds([])).toBeNull();
  });
});

describe("following a road", () => {
  // east, then back west a little further north
  const road = [{ lat: 10, lng: 76 }, { lat: 10, lng: 76.1 }, { lat: 10.01, lng: 76.1 }, { lat: 10.01, lng: 76 }];

  it("cuts by distance, not by number of points", () => {
    const uneven = [{ lat: 10, lng: 76 }, { lat: 10, lng: 76.001 }, { lat: 10, lng: 76.002 }, { lat: 10, lng: 76.1 }];
    const half = slicePath(uneven, 0, 0.5);
    expect(half.at(-1)!.lng).toBeCloseTo(76.05, 3);
    expect(slicePath(uneven, 0.5, 1)).toHaveLength(2);
  });

  it("drops the part already behind a moving partner", () => {
    const p = progressOn(road, { lat: 10.005, lng: 76.1005 });
    expect(p.remaining).toBeCloseTo(0.5, 2);
    expect(p.offPathM).toBeLessThan(60);
    expect(p.ahead.at(-1)).toEqual(road.at(-1));
    expect(p.ahead).toHaveLength(3);
  });

  it("notices when someone left the road", () => {
    expect(progressOn(road, { lat: 9.99, lng: 76.05 }).offPathM).toBeGreaterThan(1000);
  });
});
