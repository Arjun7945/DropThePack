"use client";

import { useEffect, useRef, useState } from "react";
import { partnerApi, type PingInput } from "@/lib/api/endpoints/partner";
import type { LatLng } from "@/lib/geo/polyline";

const FLUSH_MS = 15_000;
const MIN_GAP_MS = 5_000;

export type ReporterState = "off" | "starting" | "on" | "blocked" | "unsupported";

/**
 * Shares the partner's live location while they carry parcels: positions are buffered and sent every 15 s.
 * Stops by itself when the server says no legs are active. Works while this tab is open (web limitation).
 */
export function useLocationReporter(enabled: boolean): { state: ReporterState; lastSentAt: number | null; activeLegs: number | null; position: LatLng | null } {
  const [state, setState] = useState<ReporterState>("off");
  const [lastSentAt, setLastSentAt] = useState<number | null>(null);
  const [activeLegs, setActiveLegs] = useState<number | null>(null);
  const [position, setPosition] = useState<LatLng | null>(null);
  const buffer = useRef<PingInput[]>([]);
  const lastAt = useRef(0);

  useEffect(() => {
    if (!enabled) return;
    if (typeof navigator === "undefined" || !navigator.geolocation) {
      const t = setTimeout(() => setState("unsupported"), 0);
      return () => clearTimeout(t);
    }
    let stopped = false;
    const t0 = setTimeout(() => setState("starting"), 0);
    const watch = navigator.geolocation.watchPosition(
      (p) => {
        if (stopped) return;
        setState("on");
        const now = Date.now();
        if (now - lastAt.current < MIN_GAP_MS) return;
        lastAt.current = now;
        setPosition({ lat: p.coords.latitude, lng: p.coords.longitude });
        buffer.current.push({
          point: { lat: p.coords.latitude, lng: p.coords.longitude },
          accuracyM: p.coords.accuracy ?? undefined,
          speedMps: p.coords.speed ?? undefined,
          headingDeg: p.coords.heading != null && !Number.isNaN(p.coords.heading) ? Math.round(p.coords.heading) % 360 : undefined,
          recordedAt: new Date(p.timestamp).toISOString(),
        });
        if (buffer.current.length > 60) buffer.current = buffer.current.slice(-60);
      },
      (e) => {
        if (e.code === e.PERMISSION_DENIED) setState("blocked");
      },
      { enableHighAccuracy: true, maximumAge: 5_000, timeout: 20_000 },
    );
    const flush = setInterval(async () => {
      if (buffer.current.length === 0) return;
      const batch = buffer.current;
      buffer.current = [];
      try {
        const r = await partnerApi.sendPings(batch);
        setLastSentAt(Date.now());
        setActiveLegs(r.activeLegs);
      } catch {
        buffer.current = [...batch, ...buffer.current].slice(-60);
      }
    }, FLUSH_MS);
    return () => {
      stopped = true;
      clearTimeout(t0);
      navigator.geolocation.clearWatch(watch);
      clearInterval(flush);
      setState("off");
    };
  }, [enabled]);

  return { state, lastSentAt, activeLegs, position };
}
