"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, Ban, CalendarClock, Flag, KeyRound, RotateCcw, Route, Star, Timer } from "lucide-react";
import { motion } from "motion/react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { useMemo, useState } from "react";
import { MapView, type MapLine, type MapMarker } from "@/components/map/map-view";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { CardSkeleton, Skeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { StatusBadge, TierBadge } from "@/components/ui/status";
import { adminApi } from "@/lib/api/endpoints/admin";
import { trackingApi, type LivePosition } from "@/lib/api/endpoints/misc";
import { shipmentsApi } from "@/lib/api/endpoints/shipments";
import type { Leg, ShipmentDetail } from "@/lib/api/types";
import { formatDateTime, formatDistance, formatMinutes, formatPaise, formatRelative } from "@/lib/format";
import { decodePolyline, slicePath } from "@/lib/geo/polyline";
import { useRealtime } from "@/lib/realtime/hooks";
import { qk } from "@/hooks/use-me";
import { useNow } from "@/hooks/use-now";
import { CancelDialog, ChangePartnerDialog, PayButton, RateDialog, ReportDialog, ReturnDialog } from "./dialogs";
import { DeliveryTimeCard } from "./delivery-time";
import { HandoverList } from "./handover-list";
import { InfoRow, ItemList, LegChain, MoneyRows, PhotoStrip, PlaceLine, TimelineView } from "./parts";

const LEG_COLORS = ["#10b981", "#22d3ee", "#a78bfa", "#f59e0b", "#f472b6", "#60a5fa"];

export function ShipmentDetailView({ admin = false, extra }: { admin?: boolean; extra?: React.ReactNode }) {
  const { id } = useParams<{ id: string }>();
  const qc = useQueryClient();
  const now = useNow(30_000);
  const shipment = useQuery({ queryKey: qk.shipment(id), queryFn: () => (admin ? adminApi.shipment(id) : shipmentsApi.get(id)), refetchInterval: 60_000 });
  const timeline = useQuery({ queryKey: qk.timeline(id), queryFn: () => (admin ? adminApi.timeline(id) : shipmentsApi.timeline(id)) });
  const [moved, setMoved] = useState<Record<string, LivePosition>>({});
  const [dialog, setDialog] = useState<"cancel" | "return" | "rate" | "report" | null>(null);
  const [changeLeg, setChangeLeg] = useState<Leg | null>(null);

  useRealtime(admin ? null : `/topic/shipments/${id}`, (m) => {
    if (m.type === "LOCATION") {
      const at: LivePosition = { partnerId: String(m.partnerId), lat: Number(m.lat), lng: Number(m.lng), at: String(m.at), carrying: m.carrying === true };
      setMoved((all) => ({ ...all, [at.partnerId]: at }));
      return;
    }
    void qc.invalidateQueries({ queryKey: ["shipment", id] });
  });

  const s = shipment.data;
  const isLive = Boolean(s && ["ACTIVE", "IN_TRANSIT", "OUT_FOR_DELIVERY", "DELIVERY_FAILED"].includes(s.status));
  const positions = useQuery({ queryKey: ["shipment", id, "positions"], queryFn: () => trackingApi.positions(id), enabled: isLive && !admin });
  const route = useMemo(() => decodePolyline(s?.routePolyline), [s?.routePolyline]);

  if (shipment.isPending) {
    return (
      <div className="space-y-4">
        <Skeleton className="h-10 w-1/2" />
        <Skeleton className="h-80 w-full rounded-xl3" />
        <CardSkeleton />
      </div>
    );
  }
  if (shipment.isError || !s) return <ErrorState error={shipment.error} onRetry={() => void shipment.refetch()} />;

  const lines: MapLine[] = s.legs.length
    ? s.legs.map((leg, i) => {
        // the road this leg's partner takes; until it is known, that part of the overall route
        const slice = leg.routePolyline ? decodePolyline(leg.routePolyline) : slicePath(route, leg.startFraction, leg.endFraction);
        return { id: leg.segmentId, path: slice, color: leg.status === "OPEN" ? "#94a3b8" : LEG_COLORS[i % LEG_COLORS.length], dashed: leg.status === "OPEN" };
      })
    : [{ id: "route", path: route }];
  // The last known positions, replaced by newer live ones as they arrive. The legs decide who still counts: a partner
  // who has handed over leaves the map.
  const partnersNow = isLive
    ? Object.values({ ...Object.fromEntries((positions.data ?? []).map((p) => [p.partnerId, p])), ...moved }).flatMap((p) => {
        const leg = s.legs.find((l) => l.partner?.partnerId === p.partnerId && ["CONFIRMED", "IN_CUSTODY", "HANDOFF_PENDING"].includes(l.status));
        return leg ? [{ ...p, carrying: leg.status !== "CONFIRMED" }] : [];
      })
    : [];
  const live = partnersNow.find((p) => p.carrying) ?? null;
  const partnerName = (pid: string) => s.legs.find((l) => l.partner?.partnerId === pid)?.partner?.fullName ?? "Your partner";
  const markers: MapMarker[] = [
    { id: "pickup", point: s.pickup.location, kind: "pickup", label: s.pickup.label ?? "Pickup" },
    { id: "drop", point: s.drop.location, kind: "drop", label: s.drop.label ?? "Drop" },
    ...s.legs.slice(1).map((l) => ({ id: `h-${l.segmentId}`, point: l.start, kind: "handover" as const, label: l.startLabel ?? "Handover" })),
    ...partnersNow.map((p) => ({
      id: `live-${p.partnerId}`,
      point: { lat: p.lat, lng: p.lng },
      kind: "partner" as const,
      label: p.carrying ? `${partnerName(p.partnerId)} has your parcel` : `${partnerName(p.partnerId)} is on the way`,
    })),
  ];
  const pickupHandover = s.handovers.find((h) => h.type === "PICKUP");
  const finished = ["DELIVERED", "RETURNED"].includes(s.status);

  return (
    <div className="space-y-6">
      <Link href={admin ? "/admin/shipments" : "/send"} className="inline-flex items-center gap-1.5 text-sm font-semibold text-muted hover:text-foreground">
        <ArrowLeft className="size-4" /> {admin ? "All shipments" : "Your parcels"}
      </Link>

      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <p className="font-mono text-sm font-semibold tracking-widest text-muted">{s.publicCode}</p>
          <h1 className="mt-1 font-display text-3xl font-bold tracking-tight sm:text-4xl">
            {s.pickup.label ?? "Pickup"} <span className="text-gradient">→</span> {s.drop.label ?? "Drop"}
          </h1>
          <div className="mt-3 flex flex-wrap items-center gap-2">
            <StatusBadge status={s.status} />
            <TierBadge tier={s.speedTier} />
            {s.type === "RETURN" ? <span className="text-xs font-semibold text-pack-600">Return shipment</span> : null}
          </div>
        </div>
        {!admin ? (
          <div className="flex flex-wrap gap-2">
            {s.status === "AWAITING_PAYMENT" ? <PayButton shipment={s} /> : null}
            {finished ? (
              <Button variant="secondary" onClick={() => setDialog("rate")}>
                <Star /> Rate partners
              </Button>
            ) : null}
            {s.returnable ? (
              <Button variant="secondary" onClick={() => setDialog("return")}>
                <RotateCcw /> Send back
              </Button>
            ) : null}
            {s.status !== "DRAFT" ? (
              <Button variant="ghost" onClick={() => setDialog("report")}>
                <Flag /> Report
              </Button>
            ) : null}
            {s.cancellable ? (
              <Button variant="ghost" className="text-rose-500" onClick={() => setDialog("cancel")}>
                <Ban /> Cancel
              </Button>
            ) : null}
          </div>
        ) : null}
      </div>

      {s.status === "AWAITING_PAYMENT" ? (
        <Banner tone="pack" title="Every stretch has a partner!" body={`Pay ${s.price ? formatPaise(s.price.totalPaise) : ""} ${s.paymentDueBy ? `before ${formatDateTime(s.paymentDueBy)}` : ""} to start the relay.`} />
      ) : s.status === "MATCHING" ? (
        <Banner tone="info" title="On the open board" body={`Partners are picking up stretches of the route.${s.matchDeadline ? ` Matching closes ${formatRelative(s.matchDeadline, now)}.` : ""}`} />
      ) : s.needsReplacement ? (
        <Banner tone="danger" title="Finding a replacement partner" body="A partner dropped out. The leg is back on the board as urgent with a bonus." />
      ) : null}

      <div className="grid gap-6 lg:grid-cols-[1.35fr_1fr]">
        <div className="space-y-6">
          <Card className="overflow-hidden p-2">
            <MapView className="h-[420px]" lines={lines} markers={markers} />
            <div className="grid grid-cols-3 gap-2 p-3 text-center text-xs">
              <Metric icon={<Route />} label="Distance" value={formatDistance(s.routeDistanceM)} />
              <Metric icon={<Timer />} label="Drive time" value={formatMinutes(s.routeDurationS / 60)} />
              <Metric icon={<CalendarClock />} {...arrival(s)} />
            </div>
            {live ? (
              <p className="px-3 pb-3 text-xs text-muted">
                <span className="mr-1.5 inline-block size-2 animate-pulse rounded-full bg-sky-500" />
                Live location updated {formatRelative(live.at, now)}
              </p>
            ) : isLive ? (
              <p className="px-3 pb-3 text-xs text-muted">The live location shows here as soon as the partner with your parcel shares it.</p>
            ) : null}
          </Card>

          <Card>
            <CardHeader>
              <CardTitle>Relay chain</CardTitle>
              <span className="text-xs text-muted">{s.legs.length} leg{s.legs.length === 1 ? "" : "s"}</span>
            </CardHeader>
            <CardContent>
              {s.legs.length ? <LegChain legs={s.legs} pickedUp={Boolean(s.delivery?.pickedUpAt)} onChangePartner={admin ? undefined : setChangeLeg} /> : <p className="text-sm text-muted">Publish the parcel to open it to partners.</p>}
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle>Parcel</CardTitle>
            </CardHeader>
            <CardContent className="space-y-4">
              <PhotoStrip photos={s.photos} />
              <ItemList items={s.items} />
            </CardContent>
          </Card>
        </div>

        <div className="space-y-6">
          {pickupHandover && pickupHandover.status !== "COMPLETED" && pickupHandover.code && !admin ? (
            <motion.div initial={{ opacity: 0, scale: 0.96 }} animate={{ opacity: 1, scale: 1 }}>
              <Card className="gradient-border p-5">
                <p className="flex items-center gap-2 text-sm font-semibold">
                  <KeyRound className="size-4 text-brand-500" /> Pickup code
                </p>
                <p className="mt-3 font-mono text-4xl font-extrabold tracking-[0.3em] text-gradient">{pickupHandover.code}</p>
                <p className="mt-2 text-xs text-muted">Show this to the partner when they collect the parcel. Never share it before.</p>
                <Button asChild variant="secondary" size="sm" className="mt-4">
                  <Link href={`/handover/${pickupHandover.id}`}>Open pickup handover</Link>
                </Button>
              </Card>
            </motion.div>
          ) : null}

          <DeliveryTimeCard shipment={s} />

          <Card>
            <CardHeader>
              <CardTitle>Route</CardTitle>
            </CardHeader>
            <CardContent className="space-y-4">
              <PlaceLine icon="pickup" title={s.pickup.label ?? "Pickup"} sub={s.pickup.address} phone={s.pickup.contactPhone} />
              <PlaceLine icon="drop" title={s.drop.label ?? "Drop"} sub={[s.drop.contactName, s.drop.address].filter(Boolean).join(" · ")} phone={s.drop.contactPhone} />
              <div className="divide-y divide-border border-t border-border pt-2">
                <InfoRow label="Pickup from" value={formatDateTime(s.preferredPickupAt)} />
                <InfoRow label="Deliver by" value={formatDateTime(s.deliverBy)} />
              </div>
            </CardContent>
          </Card>

          {s.price ? (
            <Card>
              <CardHeader>
                <CardTitle>Price</CardTitle>
              </CardHeader>
              <CardContent>
                <MoneyRows rows={[["Delivery charge", s.price.deliveryChargePaise], ["Platform fee", s.price.platformFeePaise]]} total={["Total", s.price.totalPaise]} />
              </CardContent>
            </Card>
          ) : null}

          {s.handovers.length ? (
            <Card>
              <CardHeader>
                <CardTitle>Handovers</CardTitle>
              </CardHeader>
              <CardContent>
                <HandoverList handovers={s.handovers} />
              </CardContent>
            </Card>
          ) : null}

          <Card>
            <CardHeader>
              <CardTitle>Timeline</CardTitle>
            </CardHeader>
            <CardContent>{timeline.data ? <TimelineView entries={timeline.data} /> : <Skeleton className="h-32" />}</CardContent>
          </Card>
          {extra}
        </div>
      </div>

      {!admin ? (
        <>
          <CancelDialog shipment={s} open={dialog === "cancel"} onOpenChange={(o) => setDialog(o ? "cancel" : null)} />
          <ReturnDialog shipment={s} open={dialog === "return"} onOpenChange={(o) => setDialog(o ? "return" : null)} />
          <RateDialog shipmentId={s.id} open={dialog === "rate"} onOpenChange={(o) => setDialog(o ? "rate" : null)} />
          <ReportDialog shipmentId={s.id} open={dialog === "report"} onOpenChange={(o) => setDialog(o ? "report" : null)} />
          <ChangePartnerDialog shipment={s} leg={changeLeg} onOpenChange={(o) => !o && setChangeLeg(null)} />
        </>
      ) : null}
    </div>
  );
}

/** Never a clock time before the parcel is picked up: until then nobody can know it. */
function arrival(s: ShipmentDetail): { label: string; value: string } {
  if (s.deliveredAt) return { label: "Delivered", value: formatDateTime(s.deliveredAt) };
  if (s.delivery?.estimatedArrivalAt) return { label: "Arrives", value: formatDateTime(s.delivery.estimatedArrivalAt) };
  return { label: "Deliver by", value: formatDateTime(s.deliverBy) };
}

function Metric({ icon, label, value }: { icon: React.ReactNode; label: string; value: string }) {
  return (
    <div className="rounded-2xl bg-foreground/[0.03] p-3">
      <span className="mx-auto mb-1 grid size-7 place-items-center rounded-lg bg-brand-500/10 text-brand-600 dark:text-brand-300 [&_svg]:size-4">{icon}</span>
      <p className="text-muted">{label}</p>
      <p className="font-semibold text-foreground">{value}</p>
    </div>
  );
}

function Banner({ tone, title, body }: { tone: "pack" | "info" | "danger"; title: string; body: string }) {
  const cls = { pack: "border-pack-500/40 bg-pack-500/10", info: "border-cyan-500/40 bg-cyan-500/10", danger: "border-rose-500/40 bg-rose-500/10" }[tone];
  return (
    <motion.div initial={{ opacity: 0, y: -6 }} animate={{ opacity: 1, y: 0 }} className={`rounded-2xl border p-4 ${cls}`}>
      <p className="font-semibold">{title}</p>
      <p className="text-sm text-muted">{body}</p>
    </motion.div>
  );
}

