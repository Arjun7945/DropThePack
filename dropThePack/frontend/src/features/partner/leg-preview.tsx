"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, Check, Flag, MapPin, Package, Route, Scissors, ShieldCheck, Sparkles, Weight } from "lucide-react";
import { motion } from "motion/react";
import Link from "next/link";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { useMemo, useState } from "react";
import { toast } from "sonner";
import { MapView, type MapLine, type MapMarker } from "@/components/map/map-view";
import { PlacePickerDialog } from "@/components/map/place-search";
import { celebrate } from "@/components/motion/celebrate";
import { NumberTicker } from "@/components/motion/number-ticker";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Field, Input, Select } from "@/components/ui/input";
import { CardSkeleton, Skeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { TierBadge } from "@/components/ui/status";
import { partnerApi } from "@/lib/api/endpoints/partner";
import { ApiError } from "@/lib/api/http";
import type { PickedPlace } from "@/lib/api/types";
import { formatDateTime, formatDistance, formatMinutes, formatPaise, formatSize, formatTime, formatWeight, toLocalInput } from "@/lib/format";
import { decodePolyline } from "@/lib/geo/polyline";
import { cn, newIdempotencyKey } from "@/lib/utils";
import { vehicleEmoji } from "@/features/shipments/catalog";
import { ItemList, PhotoStrip } from "@/features/shipments/parts";
import { qk } from "@/hooks/use-me";
import { PartnerGate } from "./partner-gate";

type DropChoice = "whole" | "suggested" | "custom";

export function LegPreviewView() {
  return <PartnerGate>{(me) => <Preview vehicles={me.vehicles.filter((v) => v.active)} />}</PartnerGate>;
}

function Preview({ vehicles }: { vehicles: { id: string; type: string; name?: string | null; regNumber?: string | null }[] }) {
  const { segmentId } = useParams<{ segmentId: string }>();
  const search = useSearchParams();
  const router = useRouter();
  const qc = useQueryClient();
  const [journeyId, setJourneyId] = useState<string>(search.get("journey") ?? "");
  const [vehicleId, setVehicleId] = useState<string>(vehicles[0]?.id ?? "");
  const [choice, setChoice] = useState<DropChoice | null>(null);
  const [custom, setCustom] = useState<PickedPlace | null>(null);
  const [picking, setPicking] = useState(false);
  const [idemKey] = useState(newIdempotencyKey);
  const [typed, setTyped] = useState<{ key: string; value: string } | null>(null);

  const journeys = useQuery({ queryKey: qk.journeys, queryFn: partnerApi.journeys });
  const preview = useQuery({
    queryKey: ["leg-preview", segmentId, journeyId],
    queryFn: () => partnerApi.preview(segmentId, journeyId || null),
  });
  const p = preview.data;
  const effective: DropChoice = choice ?? (!p || p.wholeLeg || !p.suggestedDrop ? "whole" : "suggested");
  const path = useMemo(() => decodePolyline(p?.leg.legPolyline), [p?.leg.legPolyline]);

  const drop =
    effective === "suggested" && p ? { drop: p.suggestedDrop, dropLabel: p.suggestedDropLabel } : effective === "custom" && custom ? { drop: custom.point, dropLabel: custom.label } : { drop: null, dropLabel: null };
  const estimate = useQuery({
    queryKey: ["leg-estimate", segmentId, vehicleId, journeyId, drop.drop],
    queryFn: () => partnerApi.estimate(segmentId, { vehicleId, journeyId: journeyId || null, drop: drop.drop }),
    enabled: Boolean(p && vehicleId && (effective !== "custom" || custom)),
    staleTime: 5 * 60_000,
  });
  const road = useMemo(() => (estimate.data && !estimate.data.estimated ? decodePolyline(estimate.data.polyline) : null), [estimate.data]);
  // our estimate until the partner types their own time; a different vehicle or drop point starts over
  const choiceKey = JSON.stringify([vehicleId, journeyId, drop.drop]);
  const suggestedArrival = estimate.data ? toLocalInput(new Date(Date.parse(estimate.data.arrivalAt) + 59_999)) : "";
  const arrival = typed?.key === choiceKey ? typed.value : suggestedArrival;

  const accept = useMutation({
    mutationFn: () => partnerApi.accept(segmentId, { vehicleId, journeyId: journeyId || null, ...drop, expectedArrivalAt: new Date(arrival).toISOString() }, idemKey),
    onSuccess: async (r) => {
      void celebrate("fireworks");
      toast.success(r.chainComplete ? "Accepted! The whole route is now covered." : `Accepted. You'll earn ${formatPaise(r.earningPaise)}.`);
      await qc.invalidateQueries({ queryKey: ["my-legs"] });
      await qc.invalidateQueries({ queryKey: ["board"] });
      router.push(`/deliver/my-legs/${r.segmentId}`);
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });

  if (preview.isPending)
    return (
      <div className="space-y-4">
        <Skeleton className="h-10 w-1/2" />
        <Skeleton className="h-96 w-full rounded-xl3" />
        <CardSkeleton />
      </div>
    );
  if (preview.isError || !p) return <ErrorState error={preview.error} onRetry={() => void preview.refetch()} />;
  const leg = p.leg;

  const markers: MapMarker[] = [
    { id: "start", point: leg.start, kind: "pickup", label: leg.startLabel ?? "Pick up" },
    { id: "end", point: leg.end, kind: "drop", label: leg.endLabel ?? "Drop" },
  ];
  if (effective === "suggested" && p.suggestedDrop) markers.push({ id: "sdrop", point: p.suggestedDrop, kind: "handover", label: p.suggestedDropLabel ?? "Your drop" });
  if (effective === "custom" && custom) markers.push({ id: "cdrop", point: custom.point, kind: "handover", label: custom.label });
  // the road this vehicle takes to the chosen drop point, on top of the whole leg when that goes further
  const lines: MapLine[] = [
    ...(path.length && !(road && effective === "whole") ? [{ id: "leg", path, color: road ? "#94a3b8" : "#10b981", width: road ? 4 : 5, dashed: road != null }] : []),
    ...(road ? [{ id: "road", path: road, color: "#10b981", width: 5 }] : []),
  ];
  const canAccept = vehicleId && (effective !== "custom" || custom) && arrival;

  return (
    <div className="space-y-6">
      <Link href="/deliver/board" className="inline-flex items-center gap-1 text-sm text-muted hover:text-foreground">
        <ArrowLeft className="size-4" /> Open board
      </Link>
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <div className="mb-2 flex flex-wrap gap-2">
            <TierBadge tier={leg.speedTier} />
            {leg.urgent ? <Badge tone="warn" pulse>Urgent</Badge> : null}
            {leg.fragile ? <Badge tone="danger">Fragile</Badge> : null}
            <Badge tone="neutral">#{leg.publicCode}</Badge>
          </div>
          <h1 className="font-display text-3xl font-bold tracking-tight md:text-4xl">
            {leg.startLabel} <span className="text-gradient">→</span> {leg.endLabel}
          </h1>
          <p className="mt-1 text-muted">Ready {formatDateTime(leg.readyAt)}</p>
        </div>
        <motion.div initial={{ scale: 0.8, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} className="glass gradient-border rounded-3xl px-6 py-4 text-right">
          <p className="text-xs uppercase tracking-wider text-muted">You earn</p>
          <p className="font-display text-4xl font-bold text-brand-600 dark:text-brand-400">
            ₹<NumberTicker value={(p.estimatedEarningPaise + leg.bonusPaise) / 100} />
          </p>
          {leg.bonusPaise > 0 ? <p className="text-xs text-pack-600">incl. {formatPaise(leg.bonusPaise)} urgent bonus</p> : null}
        </motion.div>
      </div>

      <div className="grid gap-6 lg:grid-cols-[1.4fr_1fr]">
        <Card className="overflow-hidden p-0">
          <MapView className="h-[440px]" lines={lines} markers={markers} animateAlong={road ?? path} />
          <div className="grid grid-cols-3 gap-2 p-3 text-center text-xs">
            <Stat icon={<Route />} label="Leg" value={formatDistance(estimate.data?.distanceMeters ?? leg.legDistanceM)} />
            <Stat icon={<MapPin />} label="From you" value={formatDistance(leg.distanceToStartM)} />
            <Stat icon={<Weight />} label="Weight" value={formatWeight(leg.totalWeightG)} />
          </div>
        </Card>

        <div className="space-y-4">
          <Card>
            <CardHeader>
              <CardTitle>How far will you take it?</CardTitle>
            </CardHeader>
            <CardContent className="space-y-2">
              <Choice active={effective === "whole"} onClick={() => setChoice("whole")} icon={<Flag />} title="The whole leg" sub={`Drop at ${leg.endLabel ?? "the end point"}`} />
              {!leg.fixedEnd && p.suggestedDrop && !p.wholeLeg ? (
                <Choice
                  active={effective === "suggested"}
                  onClick={() => setChoice("suggested")}
                  icon={<Sparkles />}
                  title="Suggested drop on your way"
                  sub={`${p.suggestedDropLabel ?? "A point on your route"} · ${Math.round(p.suggestedFraction * 100)}% of the leg`}
                />
              ) : null}
              {!leg.fixedEnd ? (
                <Choice
                  active={effective === "custom"}
                  onClick={() => {
                    setChoice("custom");
                    setPicking(true);
                  }}
                  icon={<Scissors />}
                  title="Pick my own drop point"
                  sub={custom ? custom.label : "Hand over to the next partner wherever suits you"}
                />
              ) : (
                <p className="text-xs text-muted">This leg ends at the receiver, so it has to be carried all the way.</p>
              )}
            </CardContent>
          </Card>

          <Card>
            <CardContent className="space-y-4 pt-5">
              <Field label="Vehicle" htmlFor="veh">
                <Select id="veh" value={vehicleId} onChange={(e) => setVehicleId(e.target.value)}>
                  {vehicles.length === 0 ? <option value="">Add a vehicle in your garage first</option> : null}
                  {vehicles.map((v) => (
                    <option key={v.id} value={v.id}>
                      {vehicleEmoji(v.type)} {v.name ?? v.type} {v.regNumber ? `· ${v.regNumber}` : ""}
                    </option>
                  ))}
                </Select>
              </Field>
              <Field label="On a planned trip?" hint="Matching a trip gives a better drop suggestion." htmlFor="jr">
                <Select id="jr" value={journeyId} onChange={(e) => setJourneyId(e.target.value)}>
                  <option value="">No, from where I am</option>
                  {(journeys.data ?? [])
                    .filter((j) => j.status === "PLANNED" || j.status === "IN_PROGRESS")
                    .map((j) => (
                      <option key={j.id} value={j.id}>
                        {j.originLabel} → {j.destinationLabel}
                      </option>
                    ))}
                </Select>
              </Field>
              <Field
                label={`When will you reach ${drop.dropLabel ?? leg.endLabel ?? "the drop point"}?`}
                htmlFor="arrival"
                hint={
                  estimate.data
                    ? `The road takes about ${formatMinutes(estimate.data.travelSeconds / 60)}. Starting ${formatTime(estimate.data.startAt)}, we expect ${formatDateTime(estimate.data.arrivalAt)}. If the pickup moves, your time moves with it.`
                    : "We're working out the road and the time…"
                }
              >
                <Input id="arrival" type="datetime-local" required value={arrival} onChange={(e) => setTyped({ key: choiceKey, value: e.target.value })} />
              </Field>
              {estimate.isError ? <p className="text-xs font-medium text-rose-500">{ApiError.from(estimate.error).message}</p> : null}
              <Button size="lg" variant="primary" className="w-full" loading={accept.isPending} disabled={!canAccept} onClick={() => accept.mutate()}>
                <Check className="size-5" /> Accept this leg
              </Button>
              <p className="flex items-center gap-1.5 text-xs text-muted">
                <ShieldCheck className="size-3.5 text-brand-500" /> Codes and photos at every handover keep you covered.
              </p>
            </CardContent>
          </Card>
        </div>
      </div>

      <div className="grid gap-6 md:grid-cols-2">
        <Card>
          <CardHeader>
            <CardTitle className="flex items-center gap-2">
              <Package className="size-5 text-brand-500" /> What you&apos;re carrying
            </CardTitle>
          </CardHeader>
          <CardContent>
            <ItemList items={p.items} />
            <p className="mt-3 text-xs text-muted">Largest item {formatSize(leg.maxLengthMm, leg.maxWidthMm, leg.maxHeightMm)}</p>
          </CardContent>
        </Card>
        {p.photos.length ? (
          <Card>
            <CardHeader>
              <CardTitle>Photos</CardTitle>
            </CardHeader>
            <CardContent>
              <PhotoStrip photos={p.photos} />
            </CardContent>
          </Card>
        ) : null}
      </div>

      <PlacePickerDialog open={picking} onOpenChange={setPicking} title="Your drop point" route={lines} hint="Pick a point on or close to the green route, at least 2 km along it. The next partner meets you there." initial={custom} onPicked={setCustom} />
    </div>
  );
}

function Choice({ active, onClick, icon, title, sub }: { active: boolean; onClick: () => void; icon: React.ReactNode; title: string; sub: string }) {
  return (
    <button
      type="button"
      onClick={onClick}
      className={cn(
        "flex w-full items-center gap-3 rounded-2xl border p-3 text-left transition",
        active ? "border-brand-500 bg-brand-500/10 shadow-glow" : "border-border hover:border-brand-400/60",
      )}
    >
      <span className={cn("grid size-10 shrink-0 place-items-center rounded-xl [&>svg]:size-5", active ? "bg-brand-gradient text-white" : "bg-foreground/5 text-muted")}>{icon}</span>
      <span className="min-w-0 flex-1">
        <span className="block text-sm font-semibold">{title}</span>
        <span className="block truncate text-xs text-muted">{sub}</span>
      </span>
      <span className={cn("grid size-5 place-items-center rounded-full border-2", active ? "border-brand-500 bg-brand-500 text-white" : "border-border")}>
        {active ? <Check className="size-3" /> : null}
      </span>
    </button>
  );
}

function Stat({ icon, label, value }: { icon: React.ReactNode; label: string; value: string }) {
  return (
    <div className="rounded-xl bg-foreground/5 p-2">
      <div className="mx-auto mb-1 grid size-7 place-items-center text-brand-500 [&>svg]:size-4">{icon}</div>
      <p className="font-semibold">{value}</p>
      <p className="text-muted">{label}</p>
    </div>
  );
}
