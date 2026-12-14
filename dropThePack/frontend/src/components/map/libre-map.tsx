"use client";

import "maplibre-gl/dist/maplibre-gl.css";
import type { GeoJSONSource, Map as MlMap, Marker } from "maplibre-gl";
import { useEffect, useRef, useState } from "react";
import { config } from "@/lib/config";
import { bounds } from "@/lib/geo/polyline";
import { useIsDark } from "@/lib/theme/theme";
import { loadMapLibre } from "./load-maplibre";
import {
  DEFAULT_CENTER,
  DEFAULT_LINE_COLOR,
  DEFAULT_LINE_WIDTH,
  fitKeyOf,
  glide,
  linesKeyOf,
  markerElement,
  parcelElement,
  pathKeyOf,
  popupElement,
  travel,
  type MapViewProps,
} from "./map-shared";

type Lib = typeof import("maplibre-gl");
type PinMarker = { pin: Marker; stop?: () => void };

/** The keyless map (MapLibre): used until a Google key is configured, and whenever Google refuses it. Use it through `MapView`. */
export default function LibreMap({
  lines = [],
  markers = [],
  animateAlong,
  onPick,
  onMarkerClick,
  interactive = true,
  fitPadding = 56,
  center,
  zoom = 11,
}: MapViewProps) {
  const container = useRef<HTMLDivElement>(null);
  const pins = useRef<Map<string, PinMarker>>(new Map());
  const [ready, setReady] = useState<{ map: MlMap; ml: Lib } | null>(null);
  const [failed, setFailed] = useState(false);
  const dark = useIsDark();
  const handlers = useRef({ onPick, onMarkerClick });
  useEffect(() => {
    handlers.current = { onPick, onMarkerClick };
  });

  // create the map once per theme (style switch = rebuild, simplest reliable path)
  useEffect(() => {
    let disposed = false;
    let map: MlMap | null = null;
    const pinsNow = pins.current;
    (async () => {
      try {
        const ml = await loadMapLibre();
        if (disposed || !container.current) return;
        const created = new ml.Map({
          container: container.current,
          style: dark ? config.mapStyleDark : config.mapStyle,
          center: center ? [center.lng, center.lat] : [DEFAULT_CENTER.lng, DEFAULT_CENTER.lat],
          zoom,
          attributionControl: { compact: true },
          interactive,
        });
        map = created;
        if (interactive) created.addControl(new ml.NavigationControl({ showCompass: false }), "top-right");
        created.on("click", (e) => handlers.current.onPick?.({ lat: e.lngLat.lat, lng: e.lngLat.lng }));
        created.on("load", () => {
          if (!disposed) setReady({ map: created, ml });
        });
        created.on("error", () => undefined);
      } catch {
        if (!disposed) setFailed(true);
      }
    })();
    return () => {
      disposed = true;
      setReady(null);
      pinsNow.forEach((p) => {
        p.stop?.();
        p.pin.remove();
      });
      pinsNow.clear();
      map?.remove();
    };
    // center/zoom are initial values only
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [dark, interactive]);

  const linesKey = linesKeyOf(lines);
  useEffect(() => {
    if (!ready) return;
    const { map } = ready;
    const ids: string[] = [];
    for (const line of lines) {
      const src = `line-${line.id}`;
      ids.push(src);
      const data = {
        type: "Feature" as const,
        properties: {},
        geometry: { type: "LineString" as const, coordinates: line.path.map((p) => [p.lng, p.lat]) },
      };
      const existing = map.getSource(src) as GeoJSONSource | undefined;
      if (existing) {
        existing.setData(data);
        continue;
      }
      map.addSource(src, { type: "geojson", data });
      const color = line.color ?? DEFAULT_LINE_COLOR;
      const width = line.width ?? DEFAULT_LINE_WIDTH;
      map.addLayer({
        id: `${src}-glow`,
        type: "line",
        source: src,
        layout: { "line-cap": "round", "line-join": "round" },
        paint: { "line-color": color, "line-width": width + 8, "line-opacity": 0.18, "line-blur": 4 },
      });
      map.addLayer({
        id: src,
        type: "line",
        source: src,
        layout: { "line-cap": "round", "line-join": "round" },
        paint: { "line-color": color, "line-width": width, ...(line.dashed ? { "line-dasharray": [1.5, 1.5] } : {}) },
      });
    }
    return () => {
      // a removed map (unmount, theme change) has no style left to clean
      if (!map.style) return;
      for (const src of ids) {
        for (const layer of [src, `${src}-glow`]) if (map.getLayer(layer)) map.removeLayer(layer);
        if (map.getSource(src)) map.removeSource(src);
      }
    };
    // linesKey captures the content that matters
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ready, linesKey]);

  const markersKey = JSON.stringify(markers);
  useEffect(() => {
    if (!ready) return;
    const { map, ml } = ready;
    const keep = new Set(markers.map((m) => m.id));
    for (const [id, p] of pins.current) {
      if (keep.has(id)) continue;
      p.stop?.();
      p.pin.remove();
      pins.current.delete(id);
    }
    for (const m of markers) {
      const existing = pins.current.get(m.id);
      if (existing) {
        existing.stop?.();
        const at = existing.pin.getLngLat();
        existing.stop = glide({ lat: at.lat, lng: at.lng }, m.point, (p) => existing.pin.setLngLat([p.lng, p.lat]));
        existing.pin.getElement().title = m.label ?? "";
        if (m.label) existing.pin.getPopup()?.setDOMContent(popupElement(m.label));
        continue;
      }
      const el = markerElement(m.kind, m.label);
      const pin = new ml.Marker({ element: el }).setLngLat([m.point.lng, m.point.lat]);
      if (m.label) pin.setPopup(new ml.Popup({ offset: 22, closeButton: false }).setDOMContent(popupElement(m.label)));
      el.addEventListener("click", () => handlers.current.onMarkerClick?.(m.id));
      pin.addTo(map);
      pins.current.set(m.id, { pin });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ready, markersKey]);

  const fitKey = fitKeyOf(lines, markers);
  useEffect(() => {
    if (!ready) return;
    const { map } = ready;
    const pts = [...lines.flatMap((l) => l.path), ...markers.map((m) => m.point)];
    const b = bounds(pts);
    if (!b) return;
    if (b[0][0] === b[1][0] && b[0][1] === b[1][1]) map.flyTo({ center: [pts[0].lng, pts[0].lat], zoom: Math.max(map.getZoom(), 14), duration: 900 });
    else map.fitBounds(b, { padding: fitPadding, duration: 1100, maxZoom: 15 });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ready, fitKey]);

  const alongKey = pathKeyOf(animateAlong);
  useEffect(() => {
    if (!ready || !alongKey || !animateAlong) return;
    const start = animateAlong[0];
    const parcel = new ready.ml.Marker({ element: parcelElement() }).setLngLat([start.lng, start.lat]).addTo(ready.map);
    const stop = travel(animateAlong, (p) => parcel.setLngLat([p.lng, p.lat]));
    return () => {
      stop();
      parcel.remove();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ready, alongKey]);

  return (
    <>
      {/* MapLibre's stylesheet sets `position: relative` on its container, which beats a Tailwind `absolute` and
          collapsed the map to a strip. The wrapper holds the size; the container only fills it. */}
      <div className="absolute inset-0">
        <div ref={container} className="size-full" data-map="libre" data-ready={ready ? "true" : "false"} />
      </div>
      {!ready && !failed ? <div className="skeleton absolute inset-0" /> : null}
      {failed ? (
        <div className="absolute inset-0 grid place-items-center p-6 text-center text-sm text-muted">
          The map could not load. Check your connection.
        </div>
      ) : null}
    </>
  );
}
