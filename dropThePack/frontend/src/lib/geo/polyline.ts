export type LatLng = { lat: number; lng: number };

/** Decodes a Google encoded polyline (precision 5), the format the backend uses for routes. */
export function decodePolyline(encoded?: string | null): LatLng[] {
  if (!encoded) return [];
  const points: LatLng[] = [];
  let index = 0;
  let lat = 0;
  let lng = 0;
  while (index < encoded.length) {
    for (const axis of [0, 1] as const) {
      let result = 0;
      let shift = 0;
      let byte: number;
      do {
        if (index >= encoded.length) return points;
        byte = encoded.charCodeAt(index++) - 63;
        result |= (byte & 0x1f) << shift;
        shift += 5;
      } while (byte >= 0x20);
      const delta = result & 1 ? ~(result >> 1) : result >> 1;
      if (axis === 0) lat += delta;
      else lng += delta;
    }
    points.push({ lat: lat / 1e5, lng: lng / 1e5 });
  }
  return points;
}

/** Great-circle distance in meters. */
export function haversine(a: LatLng, b: LatLng): number {
  const R = 6_371_000;
  const toRad = (d: number) => (d * Math.PI) / 180;
  const dLat = toRad(b.lat - a.lat);
  const dLng = toRad(b.lng - a.lng);
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(toRad(a.lat)) * Math.cos(toRad(b.lat)) * Math.sin(dLng / 2) ** 2;
  return 2 * R * Math.asin(Math.sqrt(h));
}

/** Bounding box [[west, south], [east, north]] of some points, or null when empty. */
export function bounds(points: LatLng[]): [[number, number], [number, number]] | null {
  if (points.length === 0) return null;
  let w = Infinity, s = Infinity, e = -Infinity, n = -Infinity;
  for (const p of points) {
    w = Math.min(w, p.lng);
    e = Math.max(e, p.lng);
    s = Math.min(s, p.lat);
    n = Math.max(n, p.lat);
  }
  return [[w, s], [e, n]];
}

/** The point at a fraction (0..1) of the way along a path. */
export function pointAlong(path: LatLng[], fraction: number): LatLng | null {
  if (path.length === 0) return null;
  if (path.length === 1 || fraction <= 0) return path[0];
  const segs: number[] = [];
  let total = 0;
  for (let i = 1; i < path.length; i++) {
    const d = haversine(path[i - 1], path[i]);
    segs.push(d);
    total += d;
  }
  let target = Math.min(1, fraction) * total;
  for (let i = 0; i < segs.length; i++) {
    if (target <= segs[i] || i === segs.length - 1) {
      const t = segs[i] === 0 ? 0 : Math.min(1, target / segs[i]);
      return {
        lat: path[i].lat + (path[i + 1].lat - path[i].lat) * t,
        lng: path[i].lng + (path[i + 1].lng - path[i].lng) * t,
      };
    }
    target -= segs[i];
  }
  return path[path.length - 1];
}

/** The part of a path between two fractions (0..1) of its length. */
export function slicePath(path: LatLng[], from: number, to: number): LatLng[] {
  if (path.length < 2) return path;
  const total = pathLength(path);
  const a = Math.max(0, from) * total;
  const b = Math.min(1, to) * total;
  const inner: LatLng[] = [];
  let done = 0;
  for (let i = 1; i < path.length; i++) {
    if (done > a && done < b) inner.push(path[i - 1]);
    done += haversine(path[i - 1], path[i]);
  }
  return [pointAlong(path, from)!, ...inner, pointAlong(path, to)!];
}

export function pathLength(path: LatLng[]): number {
  let total = 0;
  for (let i = 1; i < path.length; i++) total += haversine(path[i - 1], path[i]);
  return total;
}

/** Where someone is on a path: the road still ahead of them, its share of the whole, and how far off it they are. */
export function progressOn(path: LatLng[], p: LatLng): { remaining: number; offPathM: number; ahead: LatLng[] } {
  if (path.length < 2) return { remaining: path.length ? 1 : 0, offPathM: path.length ? haversine(path[0], p) : 0, ahead: path };
  const scale = Math.cos((p.lat * Math.PI) / 180);
  let best = { off: Infinity, done: 0, index: 1, at: path[0] };
  let done = 0;
  for (let i = 1; i < path.length; i++) {
    const a = path[i - 1];
    const b = path[i];
    const bx = (b.lng - a.lng) * scale;
    const by = b.lat - a.lat;
    const len2 = bx * bx + by * by;
    const t = len2 === 0 ? 0 : Math.max(0, Math.min(1, ((p.lng - a.lng) * scale * bx + (p.lat - a.lat) * by) / len2));
    const at = { lat: a.lat + (b.lat - a.lat) * t, lng: a.lng + (b.lng - a.lng) * t };
    const off = haversine(at, p);
    const length = haversine(a, b);
    if (off < best.off) best = { off, done: done + t * length, index: i, at };
    done += length;
  }
  return { remaining: done === 0 ? 0 : 1 - best.done / done, offPathM: best.off, ahead: [best.at, ...path.slice(best.index)] };
}
