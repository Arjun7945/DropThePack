"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { CheckCircle2, Clock, Flag, MapPin, Package, PackageCheck, Truck } from "lucide-react";
import { motion } from "motion/react";
import { useParams } from "next/navigation";
import { use, useState } from "react";
import { browser } from "react-dom";
import { toast } from "sonner";
import { ProjectCredit } from "@/components/brand/footer";
import { Logo } from "@/components/brand/logo";
import { MapView } from "@/components/map/map-view";
import { Aurora } from "@/components/motion/aurora";
import { Button } from "@/components/ui/button";
import { Dialog } from "@/components/ui/dialog";
import { Field, Select, Textarea } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { StarInput } from "@/components/ui/stars";
import { trackingApi } from "@/lib/api/endpoints/misc";
import { ApiError } from "@/lib/api/http";
import type { IncidentType, PublicTracking as Tracking } from "@/lib/api/types";
import { formatDateTime, formatRelative } from "@/lib/format";
import { cn } from "@/lib/utils";
import { INCIDENT_TYPES } from "@/features/shipments/catalog";
import { useNow } from "@/hooks/use-now";

const STEPS = [
  { key: "posted", label: "Posted", icon: Package },
  { key: "moving", label: "On the way", icon: Truck },
  { key: "delivered", label: "Delivered", icon: PackageCheck },
] as const;

function stepOf(t: Tracking): number {
  if (t.status === "DELIVERED" || t.deliveredAt) return 2;
  if (t.status === "ACTIVE" || t.status === "IN_TRANSIT" || t.status === "OUT_FOR_DELIVERY") return 1;
  return 0;
}

/** The receiver's page from the SMS link. No sign-in: the token in the link is the key. */
export function PublicTracking() {
  use(browser("The tracking page refreshes itself in the receiver's browser."));
  const { token } = useParams<{ token: string }>();
  const now = useNow(30_000);
  const q = useQuery({ queryKey: ["track", token], queryFn: () => trackingApi.get(token), refetchInterval: 30_000 });
  const [rating, setRating] = useState(false);
  const [report, setReport] = useState(false);

  return (
    <div className="relative isolate min-h-dvh overflow-hidden">
      <Aurora intensity={0.8} />
      <div className="mx-auto max-w-2xl space-y-6 px-4 py-8">
        <Logo />
        {q.isPending ? (
          <div className="space-y-4">
            <Skeleton className="h-40 rounded-3xl" />
            <Skeleton className="h-72 rounded-3xl" />
          </div>
        ) : q.isError ? (
          <ErrorState error={q.error} onRetry={() => void q.refetch()} />
        ) : (
          <Body t={q.data} now={now} onRate={() => setRating(true)} onReport={() => setReport(true)} />
        )}
        <ProjectCredit className="border-t border-border pt-5" />
      </div>
      <RateDialog token={token} open={rating} onOpenChange={setRating} />
      <ReportDialog token={token} open={report} onOpenChange={setReport} />
    </div>
  );
}

function Body({ t, now, onRate, onReport }: { t: Tracking; now: number; onRate: () => void; onReport: () => void }) {
  const step = stepOf(t);
  const delivered = step === 2;
  const cancelled = t.status === "CANCELLED";
  return (
    <>
      <motion.section initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }} className="glass rounded-3xl p-6">
        <p className="text-sm text-muted">
          Parcel #{t.publicCode}
          {t.senderName ? ` from ${t.senderName}` : ""}
        </p>
        <h1 className="mt-1 font-display text-3xl font-bold tracking-tight">
          {cancelled ? "This delivery was cancelled" : delivered ? "Delivered!" : step === 1 ? "Your parcel is on its way" : "Your parcel is booked"}
        </h1>
        {!delivered && !cancelled && t.eta ? (
          <p className="mt-2 flex items-center gap-2 text-lg">
            <Clock className="size-5 text-brand-500" /> Expected by <b>{formatDateTime(t.eta)}</b>
          </p>
        ) : null}
        {delivered ? <p className="mt-2 text-muted">Delivered {formatDateTime(t.deliveredAt)}</p> : null}

        <div className="mt-6 flex items-center">
          {STEPS.map((s, i) => {
            const Icon = s.icon;
            const done = i <= step && !cancelled;
            return (
              <div key={s.key} className="flex flex-1 items-center last:flex-none">
                <div className="flex flex-col items-center gap-1">
                  <motion.span
                    initial={{ scale: 0.6 }}
                    animate={{ scale: 1 }}
                    transition={{ delay: i * 0.12, type: "spring" }}
                    className={cn("relative grid size-11 place-items-center rounded-full", done ? "bg-brand-gradient text-white shadow-glow" : "bg-foreground/10 text-muted")}
                  >
                    <Icon className="size-5" />
                    {i === step && !delivered && !cancelled ? <span className="absolute inset-0 animate-ping rounded-full bg-brand-500/30" /> : null}
                  </motion.span>
                  <span className={cn("text-xs font-medium", done ? "" : "text-muted")}>{s.label}</span>
                </div>
                {i < STEPS.length - 1 ? (
                  <span className="mx-2 mb-5 h-1 flex-1 overflow-hidden rounded-full bg-foreground/10">
                    <motion.span initial={{ width: 0 }} animate={{ width: i < step && !cancelled ? "100%" : "0%" }} transition={{ delay: 0.3 + i * 0.2, duration: 0.6 }} className="block h-full bg-brand-500" />
                  </span>
                ) : null}
              </div>
            );
          })}
        </div>
      </motion.section>

      {t.approxLocation && !delivered ? (
        <section className="glass overflow-hidden rounded-3xl">
          <MapView className="h-72" markers={[{ id: "p", point: t.approxLocation, kind: "partner", label: t.partnerFirstName ?? "Parcel" }]} center={t.approxLocation} zoom={13} />
          <p className="flex items-center gap-2 p-4 text-sm text-muted">
            <MapPin className="size-4 text-sky-500" /> Approximate location{t.partnerFirstName ? ` · carried by ${t.partnerFirstName}` : ""}
            {t.partnerVehicle ? ` on a ${t.partnerVehicle.toLowerCase()}` : ""}
          </p>
        </section>
      ) : null}

      {delivered && t.deliveryPhotoUrl ? (
        <section className="glass overflow-hidden rounded-3xl">
          {/* eslint-disable-next-line @next/next/no-img-element */}
          <img src={t.deliveryPhotoUrl} alt="Parcel at delivery" className="max-h-96 w-full object-cover" />
          <p className="flex items-center gap-2 p-4 text-sm text-muted">
            <CheckCircle2 className="size-4 text-brand-500" /> Photo taken at delivery {formatRelative(t.deliveredAt, now)}
          </p>
        </section>
      ) : null}

      <section className="glass space-y-1 rounded-3xl p-5 text-sm">
        <p>
          <span className="text-muted">From</span> {t.pickupLabel}
        </p>
        <p>
          <span className="text-muted">To</span> {t.dropLabel}
        </p>
      </section>

      <div className="flex flex-wrap gap-3">
        {delivered ? (
          <Button size="lg" className="flex-1" onClick={onRate}>
            Rate this delivery
          </Button>
        ) : null}
        <Button size="lg" variant="ghost" className="flex-1" onClick={onReport}>
          <Flag className="size-4" /> Report a problem
        </Button>
      </div>
      <p className="text-center text-xs text-muted">The delivery partner will ask you for a 6-digit code sent to your phone. Only share it when the parcel is in your hands.</p>
    </>
  );
}

function RateDialog({ token, open, onOpenChange }: { token: string; open: boolean; onOpenChange: (o: boolean) => void }) {
  const [stars, setStars] = useState(5);
  const [comment, setComment] = useState("");
  const m = useMutation({
    mutationFn: () => trackingApi.rate(token, stars, comment.trim() || undefined),
    onSuccess: () => {
      toast.success("Thanks for the rating!");
      onOpenChange(false);
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title="How was your delivery?">
      <div className="space-y-4">
        <div className="flex justify-center">
          <StarInput value={stars} onChange={setStars} size={40} />
        </div>
        <Field label="Comment (optional)" htmlFor="rc">
          <Textarea id="rc" rows={3} maxLength={500} value={comment} onChange={(e) => setComment(e.target.value)} />
        </Field>
        <Button className="w-full" loading={m.isPending} onClick={() => m.mutate()}>
          Send rating
        </Button>
      </div>
    </Dialog>
  );
}

function ReportDialog({ token, open, onOpenChange }: { token: string; open: boolean; onOpenChange: (o: boolean) => void }) {
  const [type, setType] = useState<IncidentType>("DAMAGE");
  const [text, setText] = useState("");
  const m = useMutation({
    mutationFn: () => trackingApi.report(token, type, text.trim()),
    onSuccess: () => {
      toast.success("Reported. Our support team will contact you.");
      onOpenChange(false);
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title="Report a problem">
      <div className="space-y-4">
        <Field label="What happened?" htmlFor="it">
          <Select id="it" value={type} onChange={(e) => setType(e.target.value as IncidentType)}>
            {INCIDENT_TYPES.map((i) => (
              <option key={i.value} value={i.value}>
                {i.label}
              </option>
            ))}
          </Select>
        </Field>
        <Field label="Details" htmlFor="id">
          <Textarea id="id" rows={4} maxLength={1000} value={text} onChange={(e) => setText(e.target.value)} />
        </Field>
        <Button className="w-full" variant="danger" disabled={text.trim().length < 5} loading={m.isPending} onClick={() => m.mutate()}>
          Send report
        </Button>
      </div>
    </Dialog>
  );
}
