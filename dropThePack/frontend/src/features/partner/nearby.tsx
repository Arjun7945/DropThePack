"use client";

import { useQuery } from "@tanstack/react-query";
import { Compass, LocateFixed, MapPinned } from "lucide-react";
import { useRouter, useSearchParams } from "next/navigation";
import { useState } from "react";
import { MapView } from "@/components/map/map-view";
import { PlacePickerDialog } from "@/components/map/place-search";
import { Stagger, StaggerItem } from "@/components/motion/reveal";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Select } from "@/components/ui/input";
import { CardSkeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { partnerApi } from "@/lib/api/endpoints/partner";
import { currentPosition } from "@/lib/geo/location";
import type { LatLng } from "@/lib/geo/polyline";
import { qk } from "@/hooks/use-me";
import { FeedRow } from "./board-card";
import { PartnerGate } from "./partner-gate";

export function NearbyFeed() {
  return <PartnerGate>{() => <Feed />}</PartnerGate>;
}

function Feed() {
  const [here, setHere] = useState<LatLng | null>(null);
  const [placeName, setPlaceName] = useState<string | null>(null);
  const [picking, setPicking] = useState(false);
  const router = useRouter();
  const [locating, setLocating] = useState(false);
  const [locError, setLocError] = useState<string | null>(null);
  const [journeyId, setJourneyId] = useState(useSearchParams().get("journey") ?? "");
  const journeys = useQuery({ queryKey: qk.journeys, queryFn: partnerApi.journeys });
  const active = (journeys.data ?? []).filter((j) => j.status === "PLANNED" || j.status === "IN_PROGRESS");
  const enabled = Boolean(journeyId || here);
  const feed = useQuery({
    queryKey: ["feed", here, journeyId],
    queryFn: () => partnerApi.feed(journeyId ? null : here, journeyId || null),
    enabled,
    refetchInterval: 60_000,
  });

  async function locate() {
    setLocating(true);
    setLocError(null);
    try {
      const p = await currentPosition();
      setHere({ lat: p.lat, lng: p.lng });
      setPlaceName(null);
    } catch {
      setLocError("We couldn't get your location. Allow location access, or pick one of your trips.");
    } finally {
      setLocating(false);
    }
  }

  const items = feed.data ?? [];
  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="font-display text-3xl font-bold tracking-tight">Near me</h1>
          <p className="text-muted">Legs that start close to you, or fit a trip you&apos;ve planned.</p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Select value={journeyId} onChange={(e) => setJourneyId(e.target.value)} className="w-60">
            <option value="">Around my location</option>
            {active.map((j) => (
              <option key={j.id} value={j.id}>
                Trip: {j.originLabel} → {j.destinationLabel}
              </option>
            ))}
          </Select>
          {!journeyId ? (
            <Button variant="secondary" onClick={() => setPicking(true)}>
              <MapPinned className="size-4" /> Choose a place
            </Button>
          ) : null}
          {!journeyId ? (
            <Button variant="secondary" onClick={() => void locate()} loading={locating}>
              <LocateFixed className="size-4" /> {here ? "Refresh location" : "Use my location"}
            </Button>
          ) : null}
        </div>
      </div>

      {!enabled ? (
        <EmptyState
          icon={<Compass />}
          title="Where are you?"
          body={locError ?? "Share your location or choose a planned trip to see legs that fit."}
          action={
            <div className="flex flex-wrap justify-center gap-2">
              <Button onClick={() => void locate()} loading={locating}>
                <LocateFixed className="size-4" /> Use my location
              </Button>
              <Button variant="secondary" onClick={() => setPicking(true)}>
                <MapPinned className="size-4" /> Choose a place
              </Button>
            </div>
          }
        />
      ) : feed.isPending ? (
        <CardSkeleton rows={4} />
      ) : feed.isError ? (
        <ErrorState error={feed.error} onRetry={() => void feed.refetch()} />
      ) : items.length === 0 ? (
        <EmptyState icon={<MapPinned />} title="Nothing close by right now" body="New parcels appear on the open board the moment they're posted." />
      ) : (
        <div className="grid gap-6 lg:grid-cols-[1fr_1.1fr]">
          <Stagger className="space-y-3">
            {items.map((i) => (
              <StaggerItem key={i.segmentId}>
                <FeedRow item={i} />
              </StaggerItem>
            ))}
          </Stagger>
          <Card className="sticky top-24 h-[520px] overflow-hidden p-0">
            <MapView
              className="h-full"
              markers={[
                ...(here && !journeyId ? [{ id: "me", point: here, kind: "me" as const, label: placeName ?? "You" }] : []),
                ...items.map((i) => ({ id: i.segmentId, point: i.start, kind: "pickup" as const, label: i.startLabel ?? "" })),
              ]}
              onMarkerClick={(id) => id !== "me" && router.push(`/deliver/legs/${id}`)}
            />
          </Card>
        </div>
      )}
      <PlacePickerDialog
        open={picking}
        onOpenChange={setPicking}
        title="Find parcels around"
        initial={here ? { point: here, label: placeName ?? "You", address: placeName ?? "You" } : null}
        onPicked={(p) => {
          setHere(p.point);
          setPlaceName(p.label);
          setLocError(null);
        }}
      />
    </div>
  );
}
