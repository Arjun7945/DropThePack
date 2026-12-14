"use client";

import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { geoApi, type RouteMode } from "@/lib/api/endpoints/geo";
import { decodePolyline, haversine, progressOn, type LatLng } from "@/lib/geo/polyline";

/** Further from the road than this, the partner has taken another one. */
const OFF_ROUTE_M = 150;
/** A new route is not worth asking for after less movement than this. */
const MIN_MOVE_M = 100;

export interface Guidance {
  /** The road still ahead. */
  path: LatLng[];
  distanceM: number;
  durationS: number;
  /** Straight line, because no maps provider answered. */
  estimated: boolean;
}

/**
 * The road and the time from where the partner is now to their next stop. The route is asked for once and then
 * shortened as they move; a new one is fetched only when they leave it, because every request counts against the maps
 * provider's quota.
 */
export function useGuidance(position: LatLng | null, target: LatLng, mode?: RouteMode | null): Guidance | null {
  const [origin, setOrigin] = useState<LatLng | null>(null);
  const q = useQuery({
    queryKey: ["guidance", origin, target, mode],
    queryFn: async () => {
      const r = await geoApi.route(origin!, target, mode ?? "TWO_WHEELER");
      return { path: decodePolyline(r.polyline), distanceM: r.distanceMeters, durationS: r.durationSeconds, estimated: r.estimated };
    },
    enabled: origin != null,
    staleTime: 30 * 60_000,
    placeholderData: (previous) => previous,
  });

  const progress = position && q.data ? progressOn(q.data.path, position) : null;
  if (position && !origin) {
    setOrigin(position);
  } else if (position && origin && progress && q.data && !q.isFetching) {
    const limit = q.data.estimated ? 2_000 : OFF_ROUTE_M;
    if (progress.offPathM > limit && haversine(origin, position) > MIN_MOVE_M) setOrigin(position);
  }

  if (!position || !q.data || !progress) return null;
  return {
    path: [position, ...progress.ahead],
    distanceM: q.data.distanceM * progress.remaining + progress.offPathM,
    durationS: q.data.durationS * progress.remaining,
    estimated: q.data.estimated,
  };
}
