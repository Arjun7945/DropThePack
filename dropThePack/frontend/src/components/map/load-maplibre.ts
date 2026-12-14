/**
 * Loads MapLibre on demand and points it at the worker served from /public
 * (copied there by scripts/copy-map-worker.mjs before dev and build).
 */
let loading: Promise<typeof import("maplibre-gl")> | null = null;

export function loadMapLibre() {
  loading ??= import("maplibre-gl").then((ml) => {
    ml.setWorkerUrl("/maplibre-gl-worker.mjs");
    return ml;
  });
  return loading;
}
