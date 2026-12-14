"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { AlertTriangle, ArrowLeft, ArrowRight, CircleCheck, Hand, Hourglass, KeyRound, LocateFixed, Navigation, Phone, Radio, XCircle } from "lucide-react";
import { motion } from "motion/react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { useMemo, useState } from "react";
import { toast } from "sonner";
import { MapView, type MapLine, type MapMarker } from "@/components/map/map-view";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Dialog } from "@/components/ui/dialog";
import { Field, Select, Textarea } from "@/components/ui/input";
import { CardSkeleton, Skeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { TierBadge } from "@/components/ui/status";
import { Switch } from "@/components/ui/switch";
import { partnerApi } from "@/lib/api/endpoints/partner";
import { ApiError } from "@/lib/api/http";
import type { PartnerHandover, PartnerLeg } from "@/lib/api/types";
import { formatDateTime, formatDistance, formatMinutes, formatPaise, formatRelative, formatTime, humanize } from "@/lib/format";
import { currentPosition } from "@/lib/geo/location";
import { decodePolyline } from "@/lib/geo/polyline";
import { useRealtime } from "@/lib/realtime/hooks";
import { cn } from "@/lib/utils";
import { ItemList, PartnerCardView, PhotoStrip } from "@/features/shipments/parts";
import { qk } from "@/hooks/use-me";
import { useNow } from "@/hooks/use-now";
import { ArrivalTimeCard } from "./arrival-time";
import { useLocationReporter } from "./location-reporter";
import { useGuidance } from "./use-guidance";

const HOLDS = new Set(["IN_CUSTODY", "HANDOFF_PENDING"]);
const CANCELLABLE = new Set(["RESERVED", "CONFIRMED", "IN_CUSTODY"]);
const SHARE_WHEN = new Set(["CONFIRMED", "IN_CUSTODY", "HANDOFF_PENDING"]);
const handoverDone = (h?: PartnerHandover | null) => h?.status === "COMPLETED" || h?.status === "COMPLETED_WITH_ISSUE";

export function MyLegDetail() {
  const { segmentId } = useParams<{ segmentId: string }>();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: qk.myLeg(segmentId), queryFn: () => partnerApi.myLeg(segmentId), refetchInterval: 30_000 });
  const leg = q.data;
  useRealtime(leg ? `/topic/shipments/${leg.shipmentId}` : null, (m) => {
    if (m.type !== "LOCATION") void qc.invalidateQueries({ queryKey: qk.myLeg(segmentId) });
  });

  if (q.isPending)
    return (
      <div className="space-y-4">
        <Skeleton className="h-10 w-1/2" />
        <Skeleton className="h-80 w-full rounded-xl3" />
        <CardSkeleton />
      </div>
    );
  if (q.isError || !leg) return <ErrorState error={q.error} onRetry={() => void q.refetch()} />;
  return <Detail leg={leg} />;
}

function Detail({ leg }: { leg: PartnerLeg }) {
  const [sharing, setSharing] = useState(true);
  const [cancelOpen, setCancelOpen] = useState(false);
  const now = useNow(15_000);
  const shareEligible = SHARE_WHEN.has(leg.status);
  const reporter = useLocationReporter(shareEligible && sharing);
  const path = useMemo(() => decodePolyline(leg.legPolyline), [leg.legPolyline]);
  const holds = HOLDS.has(leg.status);
  const next = !handoverDone(leg.handoverIn) ? leg.handoverIn : !handoverDone(leg.handoverOut) ? leg.handoverOut : null;

  // guide the partner to the next stop: the parcel first, then where it is handed over
  const target = holds ? leg.end : leg.start;
  const nav = useGuidance(shareEligible ? reporter.position : null, target, leg.travelMode);
  const lines: MapLine[] = [
    ...(path.length ? [{ id: "leg", path, color: "#10b981", width: 5 }] : []),
    ...(nav && nav.path.length ? [{ id: "nav", path: nav.path, color: "#2563eb", width: 5, dashed: !holds }] : []),
  ];

  const markers: MapMarker[] = [
    { id: "s", point: leg.start, kind: "pickup", label: leg.startLabel ?? "Pick up" },
    { id: "e", point: leg.end, kind: leg.isFinal ? "drop" : "handover", label: leg.endLabel ?? "Drop" },
    ...(shareEligible && reporter.position ? [{ id: "me", point: reporter.position, kind: "me" as const, label: "You are here" }] : []),
  ];

  return (
    <div className="space-y-6">
      <Link href="/deliver/my-legs" className="inline-flex items-center gap-1 text-sm text-muted hover:text-foreground">
        <ArrowLeft className="size-4" /> My legs
      </Link>
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <div className="mb-2 flex flex-wrap gap-2">
            <Badge tone={holds ? "brand" : "info"} pulse={holds}>
              {humanize(leg.status)}
            </Badge>
            <TierBadge tier={leg.speedTier} />
            {leg.isFinal ? <Badge tone="violet">Final leg</Badge> : null}
            {leg.shipmentType === "RETURN" ? <Badge tone="warn">Return</Badge> : null}
            <Badge tone="neutral">#{leg.publicCode}</Badge>
          </div>
          <h1 className="font-display text-3xl font-bold tracking-tight md:text-4xl">
            {leg.startLabel} <span className="text-gradient">→</span> {leg.endLabel}
          </h1>
          <p className="mt-1 text-muted">
            {formatDistance(leg.distanceM)} · {formatDateTime(leg.plannedStartAt)} to {formatDateTime(leg.plannedEndAt)}
          </p>
        </div>
        <div className="glass rounded-3xl px-6 py-4 text-right">
          <p className="text-xs uppercase tracking-wider text-muted">Earning</p>
          <p className="font-display text-3xl font-bold text-brand-600 dark:text-brand-400">{formatPaise(leg.earningPaise + leg.bonusPaise)}</p>
        </div>
      </div>

      {next ? <NextStep h={next} /> : null}

      <div className="grid gap-6 lg:grid-cols-[1.4fr_1fr]">
        <Card className="overflow-hidden p-0">
          <MapView className="h-[420px]" lines={lines} markers={markers} />
          {shareEligible ? (
            <div className="flex flex-wrap items-center gap-3 border-t border-border p-4 text-sm">
              <Navigation className="size-5 text-blue-500" />
              <div className="min-w-0 flex-1">
                <p className="font-semibold">To {holds ? (leg.endLabel ?? "the drop point") : (leg.startLabel ?? "the pickup point")}</p>
                <p className="text-xs text-muted">
                  {nav
                    ? `${formatDistance(nav.distanceM)} · about ${formatMinutes(nav.durationS / 60)} · arrive ${formatTime(new Date(now + nav.durationS * 1000).toISOString())}${nav.estimated ? " · straight line, the road map is unavailable" : ""}`
                    : reporter.position
                      ? "Finding the best route…"
                      : "Share your location to see the route and arrival time."}
                </p>
              </div>
              <Button asChild size="sm" variant="secondary">
                <a href={`https://www.google.com/maps/dir/?api=1&destination=${target.lat},${target.lng}&travelmode=driving`} target="_blank" rel="noreferrer">
                  Turn-by-turn
                </a>
              </Button>
            </div>
          ) : null}
          {shareEligible ? (
            <div className="flex items-center gap-3 border-t border-border p-4">
              <span className={cn("relative grid size-10 place-items-center rounded-xl", reporter.state === "on" ? "bg-sky-500/15 text-sky-500" : "bg-foreground/5 text-muted")}>
                <Radio className="size-5" />
                {reporter.state === "on" ? <span className="absolute inset-0 animate-ping rounded-xl bg-sky-500/20" /> : null}
              </span>
              <div className="min-w-0 flex-1 text-sm">
                <p className="font-semibold">Share live location</p>
                <p className="text-xs text-muted">
                  {reporter.state === "blocked"
                    ? "Location is blocked in your browser settings."
                    : reporter.state === "unsupported"
                      ? "This browser can't share location."
                      : reporter.lastSentAt
                        ? `Sender sees you · last sent ${formatRelative(new Date(reporter.lastSentAt).toISOString(), now)}`
                        : sharing
                          ? "Keep this tab open while you ride."
                          : "Sender won't see where the parcel is."}
                </p>
              </div>
              <Switch checked={sharing} onCheckedChange={setSharing} label="Share live location" />
            </div>
          ) : null}
        </Card>

        <div className="space-y-4">
          {!leg.handoverIn && !leg.handoverOut ? <WaitingCard leg={leg} /> : null}
          <ArrivalTimeCard leg={leg} />
          <HandoverCard title="Pick up" h={leg.handoverIn} />
          <HandoverCard title={leg.isFinal ? "Deliver" : "Hand over"} h={leg.handoverOut} />
          {CANCELLABLE.has(leg.status) ? (
            <Button variant="ghost" className="w-full text-red-600" onClick={() => setCancelOpen(true)}>
              <XCircle className="size-4" /> Can&apos;t do this leg
            </Button>
          ) : null}
        </div>
      </div>

      <div className="grid gap-6 md:grid-cols-2">
        <Card>
          <CardHeader>
            <CardTitle>Items</CardTitle>
          </CardHeader>
          <CardContent>
            <ItemList items={leg.items} />
          </CardContent>
        </Card>
        {leg.photos.length ? (
          <Card>
            <CardHeader>
              <CardTitle>Photos</CardTitle>
            </CardHeader>
            <CardContent>
              <PhotoStrip photos={leg.photos} />
            </CardContent>
          </Card>
        ) : null}
      </div>

      <CancelLegDialog leg={leg} open={cancelOpen} onOpenChange={setCancelOpen} />
    </div>
  );
}

function WaitingCard({ leg }: { leg: PartnerLeg }) {
  const text =
    leg.shipmentStatus === "AWAITING_PAYMENT"
      ? "The whole route is covered. We're waiting for the sender to pay, then your pickup is confirmed."
      : leg.status === "RESERVED"
        ? "You're booked on this stretch. We're still finding partners for the rest of the route."
        : "Handover details appear here once the route is confirmed.";
  return (
    <Card className="overflow-hidden">
      <CardContent className="flex gap-4 pt-5">
        <span className="relative grid size-12 shrink-0 place-items-center rounded-2xl bg-amber-500/15 text-amber-600">
          <Hourglass className="size-6 animate-pulse" />
        </span>
        <div>
          <p className="font-semibold">Almost there</p>
          <p className="text-sm text-muted">{text} You&apos;ll get a notification the moment it changes.</p>
        </div>
      </CardContent>
    </Card>
  );
}

function NextStep({ h }: { h: PartnerHandover }) {
  const verb = h.type === "FINAL" ? "Deliver to the receiver" : h.role === "TAKE" ? "Collect the parcel" : "Hand the parcel over";
  return (
    <motion.div initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} className="relative overflow-hidden rounded-3xl bg-brand-gradient p-[1px] shadow-glow">
      <div className="flex flex-wrap items-center gap-4 rounded-[calc(1.5rem-1px)] bg-background/90 p-5 backdrop-blur">
        <span className="grid size-12 place-items-center rounded-2xl bg-brand-gradient text-white">
          <Hand className="size-6" />
        </span>
        <div className="min-w-0 flex-1">
          <p className="text-xs font-semibold uppercase tracking-wider text-brand-600 dark:text-brand-400">Next step</p>
          <p className="font-display text-xl font-bold">{verb}</p>
          <p className="text-sm text-muted">
            {h.address ?? "At the meeting point"} {h.scheduledAt ? `· ${formatDateTime(h.scheduledAt)}` : ""}
          </p>
        </div>
        <Button asChild size="lg">
          <Link href={`/handover/${h.id}`}>
            Open handover <ArrowRight className="size-4" />
          </Link>
        </Button>
      </div>
    </motion.div>
  );
}

function HandoverCard({ title, h }: { title: string; h?: PartnerHandover | null }) {
  if (!h) return null;
  const done = handoverDone(h);
  return (
    <Card className={cn(done && "opacity-80")}>
      <CardHeader className="flex-row items-center justify-between">
        <CardTitle className="flex items-center gap-2">
          {done ? <CircleCheck className="size-5 text-brand-500" /> : <Navigation className="size-5 text-sky-500" />}
          {title}
        </CardTitle>
        <Badge tone={done ? "brand" : "neutral"}>{humanize(h.status)}</Badge>
      </CardHeader>
      <CardContent className="space-y-3 text-sm">
        {h.address ? <p>{h.address}</p> : null}
        {h.scheduledAt ? <p className="text-muted">{formatDateTime(h.scheduledAt)}</p> : null}
        {h.counterpart ? (
          <div className="flex flex-wrap items-center justify-between gap-2">
            <PartnerCardView partner={h.counterpart} compact />
            {h.counterpartPhone ? (
              <a href={`tel:${h.counterpartPhone}`} className="inline-flex items-center gap-1 font-semibold text-brand-600">
                <Phone className="size-4" /> {h.counterpartPhone}
              </a>
            ) : null}
          </div>
        ) : null}
        {h.contact?.name || h.contact?.phone ? (
          <div className="flex items-center justify-between rounded-xl bg-foreground/5 p-3">
            <span>{h.contact.name ?? "Contact"}</span>
            {h.contact.phone ? (
              <a href={`tel:${h.contact.phone}`} className="inline-flex items-center gap-1 font-semibold text-brand-600">
                <Phone className="size-4" /> Call
              </a>
            ) : null}
          </div>
        ) : null}
        {h.role === "GIVE" && h.code && !done ? (
          <p className="flex items-center gap-2 rounded-xl border border-dashed border-brand-500/50 p-3">
            <KeyRound className="size-4 text-brand-500" /> Your code: <span className="font-mono text-lg font-bold tracking-[0.3em]">{h.code}</span>
          </p>
        ) : null}
        {!done ? (
          <Button asChild variant="outline" className="w-full">
            <Link href={`/handover/${h.id}`}>Open</Link>
          </Button>
        ) : null}
      </CardContent>
    </Card>
  );
}

const REASONS = [
  ["PLAN_CHANGED", "My plans changed"],
  ["VEHICLE_ISSUE", "Vehicle problem"],
  ["HEALTH", "Health reasons"],
  ["UNSAFE", "Unsafe to continue"],
  ["EMERGENCY", "Personal emergency"],
  ["OTHER", "Other"],
] as const;

function CancelLegDialog({ leg, open, onOpenChange }: { leg: PartnerLeg; open: boolean; onOpenChange: (o: boolean) => void }) {
  const qc = useQueryClient();
  const [reason, setReason] = useState<string>("PLAN_CHANGED");
  const [text, setText] = useState("");
  const [emergency, setEmergency] = useState(false);
  const holds = HOLDS.has(leg.status);
  const cancel = useMutation({
    mutationFn: async () => {
      const here = holds ? await currentPosition().catch(() => null) : null;
      return partnerApi.cancel(leg.segmentId, {
        reasonCode: reason,
        reasonText: text.trim() || undefined,
        emergency: emergency || reason === "EMERGENCY",
        location: here ? { lat: here.lat, lng: here.lng } : null,
      });
    },
    onSuccess: () => {
      toast.success(holds ? "We're finding a replacement partner to collect from you." : "Leg released back to the board.");
      onOpenChange(false);
      void qc.invalidateQueries({ queryKey: ["my-legs"] });
      void qc.invalidateQueries({ queryKey: ["my-leg"] });
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title="Can't do this leg?" description="Cancelling late affects your reliability score, unless it's a genuine emergency.">
      <div className="space-y-4">
        {holds ? (
          <p className="flex gap-2 rounded-xl bg-amber-500/10 p-3 text-sm text-amber-700 dark:text-amber-300">
            <AlertTriangle className="size-4 shrink-0" /> You have the parcel. Stay where you are: a replacement partner will collect it from you.
          </p>
        ) : null}
        <Field label="Reason" htmlFor="reason">
          <Select
            id="reason"
            value={reason}
            onChange={(e) => {
              setReason(e.target.value);
              if (e.target.value === "EMERGENCY") setEmergency(true);
            }}
          >
            {REASONS.map(([v, l]) => (
              <option key={v} value={v}>
                {l}
              </option>
            ))}
          </Select>
        </Field>
        <Field label="Anything to add?" htmlFor="rt">
          <Textarea id="rt" rows={3} maxLength={500} value={text} onChange={(e) => setText(e.target.value)} />
        </Field>
        <label className="flex items-center justify-between gap-3 rounded-xl border border-border p-3 text-sm">
          <span className="flex items-center gap-2">
            <LocateFixed className="size-4 text-red-500" /> This is an emergency
          </span>
          <Switch checked={emergency} onCheckedChange={setEmergency} label="Emergency" />
        </label>
        <Button variant="danger" className="w-full" loading={cancel.isPending} onClick={() => cancel.mutate()}>
          Cancel leg
        </Button>
      </div>
    </Dialog>
  );
}
