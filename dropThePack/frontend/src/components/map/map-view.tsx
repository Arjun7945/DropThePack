"use client";

import dynamic from "next/dynamic";
import { Component, useSyncExternalStore, type ReactNode } from "react";
import { cn } from "@/lib/utils";
import { googleMapCrashed, googleMapsEnabled, googleMapsFailed, onGoogleMapsFailed } from "./load-google-maps";
import type { MapViewProps } from "./map-shared";

export type { MapLine, MapMarker, MarkerKind } from "./map-shared";

const loading = () => <div className="skeleton absolute inset-0" />;
const GoogleMap = dynamic(() => import("./google-map"), { ssr: false, loading });
const LibreMap = dynamic(() => import("./libre-map"), { ssr: false, loading });

/** Catches what Google's script throws, so a broken map becomes the other map instead of an error page. */
class GoogleMapBoundary extends Component<{ fallback: ReactNode; children: ReactNode }, { crashed: boolean }> {
  state = { crashed: false };

  static getDerivedStateFromError() {
    return { crashed: true };
  }

  componentDidCatch(error: unknown) {
    googleMapCrashed(error);
  }

  render() {
    return this.state.crashed ? this.props.fallback : this.props.children;
  }
}

/**
 * A map with routes, markers, live positions, an optional animated parcel and an optional tap-to-pick handler.
 * It is Google Maps when NEXT_PUBLIC_GOOGLE_MAPS_API_KEY is set; without a key, or when Google refuses it, it is the
 * keyless MapLibre map, so a map problem never blocks a delivery.
 */
export function MapView({ className, ...props }: MapViewProps) {
  const failed = useSyncExternalStore(onGoogleMapsFailed, googleMapsFailed, () => false);
  return (
    <div className={cn("relative isolate overflow-hidden rounded-xl3 border border-border bg-foreground/5", className)}>
      <GoogleMapBoundary fallback={<LibreMap {...props} />}>{googleMapsEnabled && !failed ? <GoogleMap {...props} /> : <LibreMap {...props} />}</GoogleMapBoundary>
    </div>
  );
}
