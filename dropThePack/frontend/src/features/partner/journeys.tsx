"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { CalendarPlus, Flag, MapPin, Play, Plus, Route, Search, X } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import Link from "next/link";
import { useState } from "react";
import { toast } from "sonner";
import { MapView } from "@/components/map/map-view";
import { PlacePickerDialog } from "@/components/map/place-search";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Dialog } from "@/components/ui/dialog";
import { Field, Input, Select } from "@/components/ui/input";
import { CardSkeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { partnerApi } from "@/lib/api/endpoints/partner";
import { ApiError } from "@/lib/api/http";
import type { Journey, PickedPlace, VehicleInfo } from "@/lib/api/types";
import { formatDateTime, formatTime, humanize } from "@/lib/format";
import { cn } from "@/lib/utils";
import { vehicleEmoji } from "@/features/shipments/catalog";
import { qk } from "@/hooks/use-me";
import { PartnerGate } from "./partner-gate";

export function JourneysView() {
  return <PartnerGate>{(me) => <Journeys vehicles={me.vehicles.filter((v) => v.active)} />}</PartnerGate>;
}

const TONE = { PLANNED: "info", IN_PROGRESS: "brand", COMPLETED: "neutral", CANCELLED: "danger" } as const;

function Journeys({ vehicles }: { vehicles: VehicleInfo[] }) {
  const [planning, setPlanning] = useState(false);
  const q = useQuery({ queryKey: qk.journeys, queryFn: partnerApi.journeys });
  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="font-display text-3xl font-bold tracking-tight">My trips</h1>
          <p className="text-muted">Tell us where you&apos;re already going and we&apos;ll match parcels along the way.</p>
        </div>
        <Button onClick={() => setPlanning(true)}>
          <Plus className="size-4" /> Plan a trip
        </Button>
      </div>
      {q.isPending ? (
        <CardSkeleton rows={3} />
      ) : q.isError ? (
        <ErrorState error={q.error} onRetry={() => void q.refetch()} />
      ) : q.data.length === 0 ? (
        <EmptyState
          icon={<Route />}
          title="No trips yet"
          body="Commuting to work or visiting family? Add the trip and earn on the way."
          action={
            <Button onClick={() => setPlanning(true)}>
              <CalendarPlus className="size-4" /> Plan your first trip
            </Button>
          }
        />
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          <AnimatePresence initial={false}>
            {q.data.map((j) => (
              <JourneyCard key={j.id} j={j} />
            ))}
          </AnimatePresence>
        </div>
      )}
      <PlanDialog open={planning} onOpenChange={setPlanning} vehicles={vehicles} />
    </div>
  );
}

function JourneyCard({ j }: { j: Journey }) {
  const qc = useQueryClient();
  const change = useMutation({
    mutationFn: (a: "start" | "complete" | "cancel") => partnerApi.changeJourney(j.id, a),
    onSuccess: () => qc.invalidateQueries({ queryKey: qk.journeys }),
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  const open = j.status === "PLANNED" || j.status === "IN_PROGRESS";
  return (
    <motion.div layout initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, scale: 0.95 }} className={cn("glass overflow-hidden rounded-3xl", !open && "opacity-70")}>
      <MapView
        className="h-44"
        interactive={false}
        lines={j.route.length ? [{ id: "r", path: j.route, color: "#22d3ee", width: 4, dashed: j.status === "PLANNED" }] : []}
        markers={[
          { id: "o", point: j.origin, kind: "pickup" },
          { id: "d", point: j.destination, kind: "drop" },
        ]}
      />
      <div className="space-y-3 p-4">
        <div className="flex items-start justify-between gap-2">
          <p className="font-semibold">
            {j.originLabel} <span className="text-muted">→</span> {j.destinationLabel}
          </p>
          <Badge tone={TONE[j.status]} pulse={j.status === "IN_PROGRESS"}>
            {humanize(j.status)}
          </Badge>
        </div>
        <p className="text-xs text-muted">
          {humanize(j.travelMode)} · leaves {formatDateTime(j.departureAt)} · arrives {formatTime(j.arrivalAt)}
        </p>
        {open ? (
          <div className="flex flex-wrap gap-2">
            <Button size="sm" variant="secondary" asChild>
              <Link href={`/deliver/nearby?journey=${j.id}`}>
                <Search className="size-4" /> Parcels on this trip
              </Link>
            </Button>
            {j.status === "PLANNED" ? (
              <Button size="sm" variant="outline" onClick={() => change.mutate("start")} loading={change.isPending && change.variables === "start"}>
                <Play className="size-4" /> Start
              </Button>
            ) : (
              <Button size="sm" variant="outline" onClick={() => change.mutate("complete")} loading={change.isPending && change.variables === "complete"}>
                <Flag className="size-4" /> Arrived
              </Button>
            )}
            <Button size="sm" variant="ghost" onClick={() => change.mutate("cancel")} loading={change.isPending && change.variables === "cancel"}>
              <X className="size-4" /> Cancel
            </Button>
          </div>
        ) : null}
      </div>
    </motion.div>
  );
}

function defaultDeparture(): string {
  const d = new Date(Date.now() + 30 * 60_000);
  d.setSeconds(0, 0);
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

function PlanDialog({ open, onOpenChange, vehicles }: { open: boolean; onOpenChange: (o: boolean) => void; vehicles: VehicleInfo[] }) {
  const qc = useQueryClient();
  const [from, setFrom] = useState<PickedPlace | null>(null);
  const [to, setTo] = useState<PickedPlace | null>(null);
  const [picking, setPicking] = useState<"from" | "to" | null>(null);
  const [vehicleId, setVehicleId] = useState("");
  const [departure, setDeparture] = useState(defaultDeparture);
  const plan = useMutation({
    mutationFn: () =>
      partnerApi.planJourney({
        vehicleId: vehicleId || undefined,
        origin: from!.point,
        destination: to!.point,
        originLabel: from!.label,
        destinationLabel: to!.label,
        departureAt: new Date(departure).toISOString(),
      }),
    onSuccess: () => {
      toast.success("Trip planned. We'll show you parcels that fit.");
      void qc.invalidateQueries({ queryKey: qk.journeys });
      onOpenChange(false);
      setFrom(null);
      setTo(null);
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <>
      <Dialog open={open} onOpenChange={onOpenChange} title="Plan a trip" description="We'll route it and look for parcels heading the same way.">
        <div className="space-y-4">
          <PlaceButton label="From" place={from} onClick={() => setPicking("from")} />
          <PlaceButton label="To" place={to} onClick={() => setPicking("to")} />
          <Field label="Leaving at" htmlFor="dep">
            <Input id="dep" type="datetime-local" value={departure} onChange={(e) => setDeparture(e.target.value)} />
          </Field>
          <Field label="Going by" htmlFor="jv">
            <Select id="jv" value={vehicleId} onChange={(e) => setVehicleId(e.target.value)}>
              <option value="">My usual mode</option>
              {vehicles.map((v) => (
                <option key={v.id} value={v.id}>
                  {vehicleEmoji(v.type)} {v.name ?? v.type}
                </option>
              ))}
            </Select>
          </Field>
          <Button className="w-full" disabled={!from || !to} loading={plan.isPending} onClick={() => plan.mutate()}>
            <Route className="size-4" /> Plan trip
          </Button>
        </div>
      </Dialog>
      <PlacePickerDialog
        open={picking !== null}
        onOpenChange={(o) => !o && setPicking(null)}
        title={picking === "from" ? "Starting from" : "Going to"}
        initial={picking === "from" ? from : to}
        onPicked={(p) => (picking === "from" ? setFrom(p) : setTo(p))}
      />
    </>
  );
}

function PlaceButton({ label, place, onClick }: { label: string; place: PickedPlace | null; onClick: () => void }) {
  return (
    <button type="button" onClick={onClick} className="flex w-full items-center gap-3 rounded-2xl border border-border p-3 text-left transition hover:border-brand-400">
      <MapPin className={cn("size-5", label === "From" ? "text-brand-500" : "text-pack-500")} />
      <span className="min-w-0 flex-1">
        <span className="block text-xs text-muted">{label}</span>
        <span className="block truncate font-medium">{place?.label ?? "Choose a place"}</span>
      </span>
    </button>
  );
}
