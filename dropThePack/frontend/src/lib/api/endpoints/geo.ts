import type { LatLng } from "@/lib/geo/polyline";
import { http } from "../http";
import type { PickedPlace, PlaceDetails, PlaceSuggestion } from "../types";

export type RouteMode = "DRIVE" | "TWO_WHEELER" | "BICYCLE" | "WALK" | "TRANSIT";

/** `/api/v1/geo`: place search goes through the backend so the Places key never reaches the browser. */
export const geoApi = {
  autocomplete: (q: string, near?: LatLng | null, sessionToken?: string) =>
    http.get<PlaceSuggestion[]>("/api/v1/geo/autocomplete", { q, lat: near?.lat, lng: near?.lng, session: sessionToken }),
  async details(placeId: string, sessionToken?: string): Promise<PickedPlace> {
    const d = await http.get<PlaceDetails>(`/api/v1/geo/places/${encodeURIComponent(placeId)}`, { session: sessionToken });
    const name = d.name ?? "Selected place";
    return { point: d.location, label: name, address: d.address ?? name };
  },
  /** Names a pin: a short label for lists and the full address for the partner at the door. */
  async reverse(point: LatLng): Promise<PickedPlace> {
    const r = await http.get<{ label?: string; address?: string }>("/api/v1/geo/reverse", { lat: point.lat, lng: point.lng });
    const label = r.label ?? `${point.lat.toFixed(5)}, ${point.lng.toFixed(5)}`;
    return { point, label, address: r.address ?? label };
  },
  route: (from: LatLng, to: LatLng, mode: RouteMode = "TWO_WHEELER") =>
    http.get<{ polyline: string; distanceMeters: number; durationSeconds: number; estimated: boolean }>("/api/v1/geo/route", {
      fromLat: from.lat,
      fromLng: from.lng,
      toLat: to.lat,
      toLng: to.lng,
      mode,
    }),
};
