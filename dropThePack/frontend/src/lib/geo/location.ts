import type { LatLng } from "./polyline";

export class LocationError extends Error {}

/** One position fix from the browser. Rejects with a readable message when the user blocks location. */
export function currentPosition(timeoutMs = 10_000): Promise<LatLng & { accuracy?: number }> {
  return new Promise((resolve, reject) => {
    if (typeof navigator === "undefined" || !navigator.geolocation) {
      reject(new LocationError("This browser cannot share your location."));
      return;
    }
    navigator.geolocation.getCurrentPosition(
      (p) => resolve({ lat: p.coords.latitude, lng: p.coords.longitude, accuracy: p.coords.accuracy }),
      (e) =>
        reject(
          new LocationError(
            e.code === e.PERMISSION_DENIED
              ? "Location is blocked. Allow it in your browser's site settings."
              : "Could not get your location. Try again.",
          ),
        ),
      { enableHighAccuracy: true, timeout: timeoutMs, maximumAge: 30_000 },
    );
  });
}
