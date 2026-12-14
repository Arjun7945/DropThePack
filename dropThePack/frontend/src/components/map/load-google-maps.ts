import { config } from "@/lib/config";
import { reportClientError } from "@/lib/logging/client-logger";

/**
 * Loads the Google Maps JavaScript API once, on the first map. When Google refuses the key (wrong key, API not
 * enabled, this site not in the key's allowed referrers, billing off, or a demo key's daily limit used up) or the
 * script cannot load, `googleMapsFailed` turns true, the reason goes to the log, and every map falls back to the
 * keyless one. This tab then tries Google again after 15 minutes.
 */

declare global {
  interface Window {
    gm_authFailure?: () => void;
    __dtpGoogleMapsReady?: () => void;
  }
}

export const googleMapsEnabled = Boolean(config.googleMapsKey);

let loading: Promise<typeof google.maps> | null = null;
const RETRY_MS = 15 * 60_000;
const FAILED_AT = "dtp.google-maps-failed-at";
let failed = failedRecently();

function failedRecently(): boolean {
  try {
    return Date.now() - Number(sessionStorage.getItem(FAILED_AT) ?? 0) < RETRY_MS;
  } catch {
    return false; // no storage (server, private window): just try
  }
}

const listeners = new Set<() => void>();

export function googleMapsFailed(): boolean {
  return failed;
}

export function onGoogleMapsFailed(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** For errors Google's script throws while drawing, e.g. when the daily limit runs out just as a map opens. */
export function googleMapCrashed(error: unknown) {
  fail(`the map stopped working (${error instanceof Error ? error.message : String(error)})`);
}

function fail(reason: string) {
  if (failed) return;
  failed = true;
  try {
    sessionStorage.setItem(FAILED_AT, String(Date.now()));
  } catch {
    // only a saved retry is lost
  }
  reportClientError({ kind: "crash", message: `Google Maps is unavailable, using the fallback map: ${reason}` });
  listeners.forEach((l) => l());
}

export function loadGoogleMaps(): Promise<typeof google.maps> {
  loading ??= new Promise<typeof google.maps>((resolve, reject) => {
    // Google calls this when it rejects the key; the script itself still loads fine
    window.gm_authFailure = () =>
      fail("Google refused NEXT_PUBLIC_GOOGLE_MAPS_API_KEY. A demo key allows a limited number of maps a day; otherwise check that the Maps JavaScript API is enabled, billing is on, and this site is an allowed referrer.");
    window.__dtpGoogleMapsReady = () => {
      Promise.all([google.maps.importLibrary("maps"), google.maps.importLibrary("marker")]).then(
        () => resolve(google.maps),
        (e: unknown) => {
          fail(String(e));
          reject(e instanceof Error ? e : new Error(String(e)));
        },
      );
    };
    const params = new URLSearchParams({
      key: config.googleMapsKey,
      v: "quarterly",
      loading: "async",
      callback: "__dtpGoogleMapsReady",
      language: "en",
      region: "IN",
    });
    const script = document.createElement("script");
    script.src = `https://maps.googleapis.com/maps/api/js?${params}`;
    script.async = true;
    script.onerror = () => {
      fail("the Maps script could not be loaded (offline or blocked)");
      reject(new Error("Google Maps script failed to load"));
    };
    document.head.appendChild(script);
  });
  return loading;
}
