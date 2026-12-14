"use client";

import { useEffect, useRef, useState } from "react";
import { config } from "@/lib/config";
import { bounds } from "@/lib/geo/polyline";
import { useIsDark } from "@/lib/theme/theme";
import { loadGoogleMaps } from "./load-google-maps";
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

type PinMarker = { pin: google.maps.marker.AdvancedMarkerElement; label?: string; stop?: () => void };

/** Google stands a marker's content on the point; ours are round and belong centred on it. */
function centred(el: HTMLElement): HTMLElement {
  el.style.transform = "translateY(50%)";
  return el;
}

function detach(p: PinMarker) {
  p.stop?.();
  try {
    p.pin.map = null;
  } catch {
    // a map Google has shut down (key refused) throws here; the pin goes with it
  }
}

/** The map on Google Maps: routes, pins, live positions and tap-to-pick. Use it through `MapView`. */
export default function GoogleMap({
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
  const info = useRef<google.maps.InfoWindow | null>(null);
  const [map, setMap] = useState<google.maps.Map | null>(null);
  const dark = useIsDark();
  const handlers = useRef({ onPick, onMarkerClick });
  useEffect(() => {
    handlers.current = { onPick, onMarkerClick };
  });

  // Google fixes the colour scheme when a map is created, so a theme change builds a new one.
  useEffect(() => {
    let disposed = false;
    let created: google.maps.Map | null = null;
    const host = container.current;
    const pinsNow = pins.current;
    loadGoogleMaps()
      .then((maps) => {
        if (disposed || !host) return;
        const node = document.createElement("div");
        node.style.cssText = "width:100%;height:100%";
        host.replaceChildren(node);
        created = new maps.Map(node, {
          center: center ?? DEFAULT_CENTER,
          zoom,
          mapId: config.googleMapId,
          colorScheme: dark ? "DARK" : "LIGHT",
          gestureHandling: interactive ? "greedy" : "none",
          keyboardShortcuts: interactive,
          disableDefaultUI: true,
          zoomControl: interactive,
          fullscreenControl: interactive,
          clickableIcons: false,
        });
        info.current = new maps.InfoWindow({ headerDisabled: true });
        created.addListener("click", (e: google.maps.MapMouseEvent) => {
          info.current?.close();
          if (e.latLng) handlers.current.onPick?.({ lat: e.latLng.lat(), lng: e.latLng.lng() });
        });
        setMap(created);
      })
      .catch(() => undefined); // load-google-maps switches MapView to the fallback
    return () => {
      disposed = true;
      pinsNow.forEach(detach);
      pinsNow.clear();
      info.current?.close();
      if (created) google.maps.event.clearInstanceListeners(created);
      host?.replaceChildren();
      setMap(null);
    };
    // center/zoom are initial values only
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [dark, interactive]);

  const linesKey = linesKeyOf(lines);
  useEffect(() => {
    if (!map) return;
    const drawn = lines.flatMap((line) => {
      const color = line.color ?? DEFAULT_LINE_COLOR;
      const width = line.width ?? DEFAULT_LINE_WIDTH;
      const glow = new google.maps.Polyline({ map, path: line.path, clickable: false, strokeColor: color, strokeOpacity: 0.18, strokeWeight: width + 8, zIndex: 1 });
      const stroke = new google.maps.Polyline({
        map,
        path: line.path,
        clickable: false,
        strokeColor: color,
        strokeOpacity: line.dashed ? 0 : 1,
        strokeWeight: width,
        zIndex: 2,
        // Google has no dash style: a dashed line is an invisible one with short strokes repeated along it
        icons: line.dashed ? [{ icon: { path: "M 0,-1 0,1", strokeColor: color, strokeOpacity: 1, strokeWeight: width, scale: 2 }, offset: "0", repeat: "14px" }] : undefined,
      });
      return [glow, stroke];
    });
    return () => drawn.forEach((p) => p.setMap(null));
    // linesKey captures the content that matters
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [map, linesKey]);

  const markersKey = JSON.stringify(markers);
  useEffect(() => {
    if (!map) return;
    const keep = new Set(markers.map((m) => m.id));
    for (const [id, p] of pins.current) {
      if (keep.has(id)) continue;
      detach(p);
      pins.current.delete(id);
    }
    for (const m of markers) {
      const existing = pins.current.get(m.id);
      if (existing) {
        existing.label = m.label;
        existing.pin.title = m.label ?? "";
        existing.stop?.();
        const at = existing.pin.position as google.maps.LatLngLiteral;
        existing.stop = glide({ lat: at.lat, lng: at.lng }, m.point, (p) => (existing.pin.position = p));
        continue;
      }
      const pin = new google.maps.marker.AdvancedMarkerElement({
        map,
        position: m.point,
        content: centred(markerElement(m.kind, m.label)),
        title: m.label ?? "",
        gmpClickable: true,
        zIndex: m.kind === "partner" || m.kind === "me" ? 20 : 10,
      });
      const entry: PinMarker = { pin, label: m.label };
      pin.addEventListener("gmp-click", () => {
        if (entry.label && info.current) {
          info.current.setContent(popupElement(entry.label));
          info.current.open({ map, anchor: pin });
        }
        handlers.current.onMarkerClick?.(m.id);
      });
      pins.current.set(m.id, entry);
    }
    // markersKey captures the content that matters
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [map, markersKey]);

  const fitKey = fitKeyOf(lines, markers);
  useEffect(() => {
    if (!map) return;
    const pts = [...lines.flatMap((l) => l.path), ...markers.map((m) => m.point)];
    const b = bounds(pts);
    if (!b) return;
    const [[west, south], [east, north]] = b;
    if (west === east && south === north) {
      map.panTo(pts[0]);
      map.setZoom(Math.max(map.getZoom() ?? 0, 14));
    } else {
      map.fitBounds({ west, south, east, north }, fitPadding);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [map, fitKey]);

  const alongKey = pathKeyOf(animateAlong);
  useEffect(() => {
    if (!map || !alongKey || !animateAlong) return;
    const parcel = new google.maps.marker.AdvancedMarkerElement({ map, position: animateAlong[0], content: centred(parcelElement()), zIndex: 15 });
    const stop = travel(animateAlong, (p) => (parcel.position = p));
    return () => {
      stop();
      detach({ pin: parcel });
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [map, alongKey]);

  return (
    <>
      <div ref={container} className="absolute inset-0" data-map="google" data-ready={map ? "true" : "false"} />
      {!map ? <div className="skeleton absolute inset-0" /> : null}
    </>
  );
}
