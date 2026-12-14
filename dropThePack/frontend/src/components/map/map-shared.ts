import { haversine, pointAlong, type LatLng } from "@/lib/geo/polyline";

export type MarkerKind = "pickup" | "drop" | "handover" | "partner" | "me" | "point";

export interface MapMarker {
  id: string;
  point: LatLng;
  kind: MarkerKind;
  label?: string;
}

export interface MapLine {
  id: string;
  path: LatLng[];
  /** CSS colour. */
  color?: string;
  dashed?: boolean;
  width?: number;
}

export interface MapViewProps {
  lines?: MapLine[];
  markers?: MapMarker[];
  /** Animate a parcel along this path: an illustration of a planned route, never of a live shipment. */
  animateAlong?: LatLng[];
  onPick?: (p: LatLng) => void;
  onMarkerClick?: (id: string) => void;
  className?: string;
  interactive?: boolean;
  fitPadding?: number;
  center?: LatLng;
  zoom?: number;
}

export const DEFAULT_CENTER: LatLng = { lat: 10.79, lng: 76.65 };
export const DEFAULT_LINE_COLOR = "#10b981";
export const DEFAULT_LINE_WIDTH = 5;

const KIND_STYLE: Record<MarkerKind, { bg: string; glyph: string; ring: string }> = {
  pickup: { bg: "#10b981", glyph: "↑", ring: "rgba(16,185,129,.35)" },
  drop: { bg: "#f59e0b", glyph: "★", ring: "rgba(245,158,11,.35)" },
  handover: { bg: "#8b5cf6", glyph: "⇄", ring: "rgba(139,92,246,.35)" },
  partner: { bg: "#0ea5e9", glyph: "🛵", ring: "rgba(14,165,233,.4)" },
  me: { bg: "#2563eb", glyph: "•", ring: "rgba(37,99,235,.4)" },
  point: { bg: "#ef4444", glyph: "📍", ring: "rgba(239,68,68,.35)" },
};

/**
 * A round pin, centred on its point. The returned element carries no positioning of its own: both map libraries
 * position it themselves, and an inline `position` here would break that.
 */
export function markerElement(kind: MarkerKind, label?: string): HTMLElement {
  const s = KIND_STYLE[kind];
  const el = document.createElement("div");
  el.dataset.marker = kind;
  el.innerHTML = `
    <div style="position:relative;width:34px;height:34px;cursor:pointer">
      <span style="position:absolute;inset:0;border-radius:999px;background:${s.ring};animation:pulse-ring 2s cubic-bezier(.2,.6,.4,1) infinite"></span>
      <span style="position:absolute;inset:3px;display:grid;place-items:center;border-radius:999px;background:${s.bg};color:#fff;font:700 14px/1 system-ui;border:3px solid #fff;box-shadow:0 8px 20px -6px ${s.bg}">${s.glyph}</span>
    </div>`;
  if (label) el.title = label;
  return el;
}

export function parcelElement(): HTMLElement {
  const el = document.createElement("div");
  el.innerHTML = `<div style="width:22px;height:22px;border-radius:6px;background:linear-gradient(#fcd34d,#f59e0b);border:2px solid #fff;box-shadow:0 0 0 6px rgba(245,158,11,.25),0 8px 18px -4px rgba(245,158,11,.8)"></div>`;
  return el;
}

/** Text for a marker's popup, as a node so labels typed by users can never inject markup. */
export function popupElement(label: string): HTMLElement {
  const el = document.createElement("div");
  el.style.cssText = "color:#0b1512;font:600 13px/1.4 system-ui;max-width:240px";
  el.textContent = label;
  return el;
}

/** Moves a marker smoothly between two live positions. Jumps when the gap is too big to be a ride. Returns a stop function. */
export function glide(from: LatLng, to: LatLng, set: (p: LatLng) => void, ms = 1_200): () => void {
  const d = haversine(from, to);
  if (d < 1 || d > 5_000) {
    set(to);
    return () => undefined;
  }
  let raf = 0;
  const t0 = performance.now();
  const step = (now: number) => {
    const t = Math.min(1, Math.max(0, (now - t0) / ms));
    set({ lat: from.lat + (to.lat - from.lat) * t, lng: from.lng + (to.lng - from.lng) * t });
    if (t < 1) raf = requestAnimationFrame(step);
  };
  raf = requestAnimationFrame(step);
  return () => cancelAnimationFrame(raf);
}

/** Loops a position along a path until stopped. */
export function travel(path: LatLng[], set: (p: LatLng) => void, loopMs = 9_000): () => void {
  let raf = 0;
  const t0 = performance.now();
  const loop = (now: number) => {
    const p = pointAlong(path, (Math.max(0, now - t0) / loopMs) % 1);
    if (p) set(p);
    raf = requestAnimationFrame(loop);
  };
  raf = requestAnimationFrame(loop);
  return () => cancelAnimationFrame(raf);
}

/** Changes when a line's content does. */
export function linesKeyOf(lines: MapLine[]): string {
  return JSON.stringify(lines.map((l) => [l.id, l.color, l.dashed, l.width, l.path.length, l.path[0], l.path[Math.floor(l.path.length / 2)], l.path[l.path.length - 1]]));
}

/**
 * What the camera follows. Live positions (a partner, or you) count only by presence: the map frames them once and
 * then stays where the viewer put it, instead of jumping back on every location update.
 */
export function fitKeyOf(lines: MapLine[], markers: MapMarker[]): string {
  const fixed = lines.length > 0 || markers.some((m) => m.kind !== "partner" && m.kind !== "me");
  // a line is told by its end: the road ahead of a moving partner gets shorter at the start all the time
  return JSON.stringify(lines.map((l) => [l.id, l.path.at(-1)])) + JSON.stringify(markers.map((m) => (fixed && (m.kind === "partner" || m.kind === "me") ? m.kind : [m.id, m.point])));
}

export function pathKeyOf(path?: LatLng[]): string {
  return path && path.length > 1 ? JSON.stringify([path.length, path[0], path[path.length - 1]]) : "";
}
