import { describe, expect, it } from "vitest";
import { fitKeyOf, markerElement, popupElement, type MapMarker } from "@/components/map/map-shared";

const at = (id: string, kind: MapMarker["kind"], lat: number): MapMarker => ({ id, kind, point: { lat, lng: 76 } });

describe("map camera and markers", () => {
  it("does not move the camera when a live position changes", () => {
    const fixed = at("a", "pickup", 10);
    expect(fitKeyOf([], [fixed, at("p", "partner", 10.1)])).toBe(fitKeyOf([], [fixed, at("p", "partner", 10.2)]));
  });
  it("moves the camera for a new pin, and follows a live position that is alone on the map", () => {
    expect(fitKeyOf([], [at("a", "point", 10)])).not.toBe(fitKeyOf([], [at("a", "point", 11)]));
    expect(fitKeyOf([], [at("p", "partner", 10)])).not.toBe(fitKeyOf([], [at("p", "partner", 11)]));
  });
  it("leaves positioning to the map library and never renders a label as markup", () => {
    expect(markerElement("pickup", "x").style.position).toBe("");
    expect(popupElement("<img src=x onerror=alert(1)>").children).toHaveLength(0);
  });
});
