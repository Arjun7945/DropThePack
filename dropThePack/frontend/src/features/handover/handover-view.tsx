"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, Camera, CircleCheck, Flag, Handshake, KeyRound, MessageSquareText, PackageCheck, RefreshCw, ShieldCheck, UserX } from "lucide-react";
import { motion } from "motion/react";
import { useParams, useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import { celebrate } from "@/components/motion/celebrate";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Dialog } from "@/components/ui/dialog";
import { Field, Select, Textarea } from "@/components/ui/input";
import { OtpInput } from "@/components/ui/otp-input";
import { PhotoPicker, type UploadedPhoto } from "@/components/ui/photo-picker";
import { CardSkeleton, Skeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { handoverApi } from "@/lib/api/endpoints/handover";
import { ApiError } from "@/lib/api/http";
import type { HandoverState, OtpSent, PackageCondition } from "@/lib/api/types";
import { formatDateTime, formatMinutes, formatTime, humanize } from "@/lib/format";
import { useRealtime } from "@/lib/realtime/hooks";
import { cn } from "@/lib/utils";
import { CONDITIONS } from "@/features/shipments/catalog";
import { ReportDialog } from "@/features/shipments/dialogs";
import { PhotoStrip } from "@/features/shipments/parts";
import { qk } from "@/hooks/use-me";
import { useNow } from "@/hooks/use-now";

const DONE = new Set(["COMPLETED", "COMPLETED_WITH_ISSUE"]);
const TITLES = { PICKUP: "Pickup handover", RELAY: "Relay handover", FINAL: "Deliver to the receiver" } as const;

/** The moment custody changes hands: one screen for the giver, the taker and the final delivery. */
export function HandoverView() {
  const { id } = useParams<{ id: string }>();
  const router = useRouter();
  const qc = useQueryClient();
  const [reporting, setReporting] = useState(false);
  // The other side acts on their own device: the live topic is primary, a 10 s poll is the fallback.
  const q = useQuery({ queryKey: qk.handover(id), queryFn: () => handoverApi.get(id), refetchInterval: 10_000 });
  const h = q.data;
  useRealtime(h ? `/topic/shipments/${h.shipmentId}` : null, (m) => {
    if (m.type !== "LOCATION") void qc.invalidateQueries({ queryKey: qk.handover(id) });
  });

  if (q.isPending)
    return (
      <div className="mx-auto max-w-2xl space-y-4">
        <Skeleton className="h-10 w-1/2" />
        <CardSkeleton rows={4} />
      </div>
    );
  if (q.isError || !h) return <ErrorState error={q.error} onRetry={() => void q.refetch()} />;

  const done = DONE.has(h.status);
  return (
    <div className="mx-auto max-w-2xl space-y-6">
      <button type="button" onClick={() => router.back()} className="inline-flex items-center gap-1 text-sm text-muted hover:text-foreground">
        <ArrowLeft className="size-4" /> Back
      </button>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <p className="text-sm text-muted">#{h.publicCode}</p>
          <h1 className="font-display text-3xl font-bold tracking-tight">{TITLES[h.type]}</h1>
          {h.scheduledAt ? <p className="text-muted">Scheduled {formatDateTime(h.scheduledAt)}</p> : null}
        </div>
        <div className="flex items-center gap-2">
          <Badge tone={done ? "brand" : "info"} pulse={!done}>
            {humanize(h.status)}
          </Badge>
          <Button size="sm" variant="ghost" onClick={() => setReporting(true)}>
            <Flag className="size-4" /> Report
          </Button>
        </div>
      </div>

      <Progress h={h} />

      {done ? <Done h={h} /> : h.type === "FINAL" ? <FinalDelivery h={h} /> : h.role === "GIVER" || h.role === "SENDER" ? <GiverPanel h={h} /> : <TakerPanel h={h} />}

      {h.photos.length ? (
        <Card>
          <CardHeader>
            <CardTitle>Photos</CardTitle>
          </CardHeader>
          <CardContent>
            <PhotoStrip photos={h.photos} />
          </CardContent>
        </Card>
      ) : null}
      <ReportDialog shipmentId={h.shipmentId} handoverId={h.id} open={reporting} onOpenChange={setReporting} />
    </div>
  );
}

function useHandoverMutation<T>(id: string, fn: (v: T) => Promise<HandoverState | unknown>, onDone?: () => void) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: (r) => {
      if (r && typeof r === "object" && "status" in r) qc.setQueryData(qk.handover(id), r);
      void qc.invalidateQueries({ queryKey: qk.handover(id) });
      void qc.invalidateQueries({ queryKey: ["my-leg"] });
      onDone?.();
    },
    onError: (e) => {
      const err = ApiError.from(e);
      const left = err.details.attemptsLeft;
      toast.error(left != null ? `${err.message} (${String(left)} attempts left)` : err.message);
      void qc.invalidateQueries({ queryKey: qk.handover(id) });
    },
  });
}

function Progress({ h }: { h: HandoverState }) {
  const steps =
    h.type === "FINAL"
      ? [
          ["Photo", h.photos.length > 0 || ["PHOTO_CAPTURED", "OTP_SENT", "LOCKED"].includes(h.status) || DONE.has(h.status)],
          ["Code sent", h.status === "OTP_SENT" || h.status === "LOCKED" || DONE.has(h.status)],
          ["Delivered", DONE.has(h.status)],
        ]
      : [
          ["Code", ["CODE_VERIFIED", "CONDITION_RECORDED"].includes(h.status) || DONE.has(h.status)],
          ["Condition", h.status === "CONDITION_RECORDED" || DONE.has(h.status)],
          ["Confirmed", DONE.has(h.status)],
        ];
  return (
    <div className="flex items-center gap-2">
      {steps.map(([label, ok], i) => (
        <div key={String(label)} className="flex flex-1 items-center gap-2">
          <motion.span
            initial={false}
            animate={{ scale: ok ? [1, 1.25, 1] : 1 }}
            className={cn("grid size-8 shrink-0 place-items-center rounded-full text-xs font-bold", ok ? "bg-brand-gradient text-white shadow-glow" : "bg-foreground/10 text-muted")}
          >
            {ok ? <CircleCheck className="size-4" /> : i + 1}
          </motion.span>
          <span className={cn("text-xs font-medium", ok ? "text-foreground" : "text-muted")}>{label}</span>
          {i < steps.length - 1 ? <span className={cn("h-0.5 flex-1 rounded-full", ok ? "bg-brand-500" : "bg-foreground/10")} /> : null}
        </div>
      ))}
    </div>
  );
}

function Done({ h }: { h: HandoverState }) {
  const fired = useRef(false);
  useEffect(() => {
    if (fired.current || h.status !== "COMPLETED") return;
    fired.current = true;
    void celebrate(h.type === "FINAL" ? "fireworks" : "burst");
  }, [h.status, h.type]);
  const issue = h.status === "COMPLETED_WITH_ISSUE";
  return (
    <motion.div initial={{ opacity: 0, scale: 0.95 }} animate={{ opacity: 1, scale: 1 }} className="glass gradient-border rounded-3xl p-8 text-center">
      <motion.div initial={{ rotate: -20, scale: 0 }} animate={{ rotate: 0, scale: 1 }} transition={{ type: "spring", stiffness: 260, damping: 14 }} className="mx-auto mb-4 grid size-20 place-items-center rounded-full bg-brand-gradient text-white shadow-glow">
        <PackageCheck className="size-10" />
      </motion.div>
      <h2 className="font-display text-2xl font-bold">{h.type === "FINAL" ? "Delivered!" : "Handover complete"}</h2>
      <p className="mt-2 text-muted">
        {issue
          ? `Completed with a condition issue (${humanize(h.condition ?? "OTHER")}). Support has been told.`
          : h.type === "FINAL"
            ? "The parcel reached its receiver. Great work."
            : h.role === "GIVER" || h.role === "SENDER"
              ? "The parcel is no longer in your care."
              : "You now have the parcel. Travel safe."}
      </p>
    </motion.div>
  );
}

function GiverPanel({ h }: { h: HandoverState }) {
  const now = useNow(1_000);
  const refresh = useHandoverMutation(h.id, () => handoverApi.refreshCode(h.id));
  const confirm = useHandoverMutation(h.id, () => handoverApi.confirm(h.id));
  const verified = h.status === "CODE_VERIFIED" || h.status === "CONDITION_RECORDED";
  const expired = h.codeExpiresAt ? new Date(h.codeExpiresAt).getTime() < now : false;
  const secondsLeft = h.codeExpiresAt ? Math.max(0, Math.round((new Date(h.codeExpiresAt).getTime() - now) / 1000)) : 0;
  return (
    <div className="space-y-4">
      <Card className="overflow-hidden">
        <div className="bg-brand-gradient p-6 text-center text-white">
          <p className="flex items-center justify-center gap-2 text-sm font-medium opacity-90">
            <KeyRound className="size-4" /> Your handover code
          </p>
          {h.code && !expired && !verified ? (
            <>
              <div className="mt-3 flex justify-center gap-2">
                {h.code.split("").map((d, i) => (
                  <motion.span
                    key={`${h.code}-${i}`}
                    initial={{ rotateX: 90, opacity: 0 }}
                    animate={{ rotateX: 0, opacity: 1 }}
                    transition={{ delay: i * 0.06 }}
                    className={cn("grid h-16 w-12 place-items-center rounded-xl bg-white/20 font-mono text-4xl font-bold backdrop-blur", i === 2 && "mr-3")}
                  >
                    {d}
                  </motion.span>
                ))}
              </div>
              <p className="mt-3 text-sm opacity-90">
                Valid until {formatTime(h.codeExpiresAt)}{now > 0 ? ` (${secondsLeft >= 3600 ? formatMinutes(secondsLeft / 60) : `${Math.floor(secondsLeft / 60)}:${String(secondsLeft % 60).padStart(2, "0")}`} left)` : ""}. Say it only to the partner in front of you.
              </p>
            </>
          ) : (
            <p className="mt-3 text-lg font-semibold">
              {verified ? "Code verified. The partner is checking the parcel." : h.status === "LOCKED" ? "Too many wrong attempts. Get a new code." : "Your code has expired."}
            </p>
          )}
        </div>
        {!verified ? (
          <CardContent className="pt-4">
            <Button variant="outline" className="w-full" loading={refresh.isPending} onClick={() => refresh.mutate(undefined)}>
              <RefreshCw className="size-4" /> Get a new code
            </Button>
          </CardContent>
        ) : null}
      </Card>
      {h.status === "CONDITION_RECORDED" ? (
        <Card>
          <CardContent className="space-y-3 pt-5">
            <p className="text-sm">
              Parcel condition: <b>{humanize(h.condition ?? "GOOD")}</b>
              {h.conditionNotes ? `: ${h.conditionNotes}` : ""}
            </p>
            {h.type === "RELAY" && !h.giverConfirmed ? (
              <Button size="lg" className="w-full" loading={confirm.isPending} onClick={() => confirm.mutate(undefined)}>
                <Handshake className="size-5" /> I handed over the parcel
              </Button>
            ) : (
              <p className="text-center text-sm text-muted">Waiting for the partner to confirm.</p>
            )}
          </CardContent>
        </Card>
      ) : null}
    </div>
  );
}

function TakerPanel({ h }: { h: HandoverState }) {
  const [code, setCode] = useState("");
  const [condition, setCondition] = useState<PackageCondition>("GOOD");
  const [notes, setNotes] = useState("");
  const [photos, setPhotos] = useState<UploadedPhoto[]>([]);
  const [issuePhotos, setIssuePhotos] = useState<UploadedPhoto[]>([]);
  const verify = useHandoverMutation(h.id, (c: string) => handoverApi.verify(h.id, c), () => setCode(""));
  const record = useHandoverMutation(h.id, () =>
    handoverApi.recordCondition(h.id, {
      condition,
      notes: notes.trim() || undefined,
      photoMediaIds: photos.map((p) => p.mediaId),
      issuePhotoMediaIds: issuePhotos.map((p) => p.mediaId),
    }),
  );
  const confirm = useHandoverMutation(h.id, () => handoverApi.confirm(h.id));

  if (h.status === "SCHEDULED" || h.status === "CODE_ISSUED")
    return (
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2">
            <KeyRound className="size-5 text-brand-500" /> Enter the handover code
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <p className="text-sm text-muted">{h.type === "PICKUP" ? "Ask the sender for their 6-digit code." : "Ask the partner handing over for their 6-digit code."}</p>
          <OtpInput value={code} onChange={setCode} autoFocus invalid={verify.isError} onComplete={(c) => verify.mutate(c)} />
          <p className="text-center text-xs text-muted">{h.attemptsLeft} attempts left</p>
          <Button size="lg" className="w-full" disabled={code.length !== 6} loading={verify.isPending} onClick={() => verify.mutate(code)}>
            <ShieldCheck className="size-5" /> Verify code
          </Button>
        </CardContent>
      </Card>
    );
  if (h.status === "LOCKED")
    return <p className="rounded-2xl bg-red-500/10 p-4 text-sm text-red-600">Too many wrong codes. Ask the other person to get a new code, then try again.</p>;
  if (h.status === "CODE_VERIFIED") {
    // The backend checks each photo was taken for this step: PICKUP at the sender's door, HANDOVER between partners.
    const photoPurpose = h.type === "PICKUP" ? "PICKUP" : "HANDOVER";
    const issue = condition !== "GOOD";
    const ready = photos.length > 0 && (!issue || notes.trim().length > 0);
    return (
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2">
            <Camera className="size-5 text-brand-500" /> Check the parcel
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <p className="text-sm text-muted">Compare it with the sender&apos;s photos, then photograph it.</p>
          <div className="flex flex-wrap gap-2">
            {CONDITIONS.map((c) => (
              <button
                key={c.value}
                type="button"
                onClick={() => setCondition(c.value)}
                className={cn(
                  "rounded-full border px-3 py-1.5 text-sm transition",
                  condition === c.value ? (c.value === "GOOD" ? "border-brand-500 bg-brand-500 text-white" : "border-red-500 bg-red-500 text-white") : "border-border hover:border-foreground/30",
                )}
              >
                {c.label}
              </button>
            ))}
          </div>
          <PhotoPicker purpose={photoPurpose} photos={photos} onChange={setPhotos} max={4} label="Parcel photos" />
          {issue ? (
            <>
              <Field label="What's wrong?" htmlFor="cn">
                <Textarea id="cn" rows={3} value={notes} onChange={(e) => setNotes(e.target.value)} maxLength={500} />
              </Field>
              <PhotoPicker purpose={photoPurpose} photos={issuePhotos} onChange={setIssuePhotos} max={4} label="Close-ups of the problem" />
            </>
          ) : null}
          <Button size="lg" className="w-full" disabled={!ready} loading={record.isPending} onClick={() => record.mutate(undefined)}>
            Save condition
          </Button>
        </CardContent>
      </Card>
    );
  }
  if (h.status === "CONDITION_RECORDED")
    return (
      <Card>
        <CardContent className="space-y-3 pt-5">
          <p className="text-sm text-muted">{h.type === "RELAY" && !h.giverConfirmed ? "Waiting for the other partner to confirm. You can confirm now too." : "Confirm once the parcel is in your hands."}</p>
          {!h.takerConfirmed ? (
            <Button size="lg" className="w-full" loading={confirm.isPending} onClick={() => confirm.mutate(undefined)}>
              <PackageCheck className="size-5" /> I have the parcel
            </Button>
          ) : null}
        </CardContent>
      </Card>
    );
  return <p className="text-sm text-muted">Status: {humanize(h.status)}</p>;
}

function FinalDelivery({ h }: { h: HandoverState }) {
  const [sent, setSent] = useState<OtpSent | null>(null);
  const [otp, setOtp] = useState("");
  const [photos, setPhotos] = useState<UploadedPhoto[]>([]);
  const [unavailable, setUnavailable] = useState(false);
  const photoTaken = h.photos.length > 0 || ["PHOTO_CAPTURED", "OTP_SENT", "LOCKED"].includes(h.status);
  const otpSent = sent != null || h.status === "OTP_SENT";
  const closing = useHandoverMutation(h.id, (mediaId: string) => handoverApi.closingPhoto(h.id, mediaId));
  const send = useHandoverMutation(h.id, async () => {
    const r = await handoverApi.sendOtp(h.id);
    setSent(r);
    return r;
  });
  const deliver = useHandoverMutation(h.id, (c: string) => handoverApi.deliver(h.id, c));

  return (
    <div className="space-y-4">
      <Step n={1} title="Photograph the parcel at the door" done={photoTaken}>
        <PhotoPicker
          purpose="DELIVERY"
          photos={photos}
          max={1}
          label={photoTaken ? "Retake photo" : "Delivery photo"}
          onChange={(p) => {
            setPhotos(p);
            const last = p.at(-1);
            if (last) closing.mutate(last.mediaId);
          }}
        />
      </Step>
      <Step n={2} title="Send the delivery code to the receiver" done={otpSent}>
        {sent ? (
          <p className="mb-2 text-sm text-muted">
            Sent to {sent.maskedPhone}. {sent.sendsLeft} resend(s) left.
          </p>
        ) : null}
        <Button variant={otpSent ? "outline" : "primary"} className="w-full" disabled={!photoTaken} loading={send.isPending} onClick={() => send.mutate(undefined)}>
          <MessageSquareText className="size-4" /> {otpSent ? "Resend code" : "Send code"}
        </Button>
      </Step>
      <Step n={3} title="Enter the code the receiver tells you" done={false}>
        <div className={cn("space-y-3", !otpSent && "pointer-events-none opacity-50")}>
          <OtpInput value={otp} onChange={setOtp} invalid={deliver.isError} onComplete={(c) => deliver.mutate(c)} />
          {h.testCode ? (
            <button
              type="button"
              onClick={() => setOtp(h.testCode!)}
              className="mx-auto block rounded-full border border-dashed border-brand-500/50 bg-brand-500/5 px-4 py-1.5 text-xs font-semibold text-brand-700 dark:text-brand-300"
            >
              Development only: the receiver&apos;s code is {h.testCode} · tap to fill
            </button>
          ) : null}
          <Button size="lg" className="w-full" disabled={!otpSent || otp.length !== 6} loading={deliver.isPending} onClick={() => deliver.mutate(otp)}>
            <PackageCheck className="size-5" /> Complete delivery
          </Button>
        </div>
      </Step>
      <Button variant="ghost" className="w-full text-red-600" disabled={!photoTaken} onClick={() => setUnavailable(true)}>
        <UserX className="size-4" /> Receiver not available
      </Button>
      <UnavailableDialog id={h.id} open={unavailable} onOpenChange={setUnavailable} />
    </div>
  );
}

function Step({ n, title, done, children }: { n: number; title: string; done: boolean; children: React.ReactNode }) {
  return (
    <Card className={cn("transition", done && "border-brand-500/40")}>
      <CardHeader className="items-center justify-start gap-3">
        <span className={cn("grid size-8 place-items-center rounded-full text-sm font-bold", done ? "bg-brand-gradient text-white" : "bg-foreground/10")}>{done ? <CircleCheck className="size-4" /> : n}</span>
        <CardTitle className="text-base">{title}</CardTitle>
      </CardHeader>
      <CardContent>{children}</CardContent>
    </Card>
  );
}

function UnavailableDialog({ id, open, onOpenChange }: { id: string; open: boolean; onOpenChange: (o: boolean) => void }) {
  const [notes, setNotes] = useState("");
  const [reason, setReason] = useState("Nobody answered the door");
  const record = useHandoverMutation(
    id,
    () => handoverApi.receiverUnavailable(id, [reason, notes.trim()].filter(Boolean).join(". ")),
    () => {
      toast.message("Recorded. Keep the parcel safe; the sender and support have been told.");
      onOpenChange(false);
    },
  );
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title="Receiver not available" description="We'll tell the sender and support what happened.">
      <div className="space-y-4">
        <Field label="What happened?" htmlFor="ru">
          <Select id="ru" value={reason} onChange={(e) => setReason(e.target.value)}>
            <option>Nobody answered the door</option>
            <option>Phone not reachable</option>
            <option>Wrong address</option>
            <option>Receiver refused the parcel</option>
          </Select>
        </Field>
        <Field label="Notes" htmlFor="rn">
          <Textarea id="rn" rows={3} value={notes} onChange={(e) => setNotes(e.target.value)} maxLength={500} />
        </Field>
        <Button variant="danger" className="w-full" loading={record.isPending} onClick={() => record.mutate(undefined)}>
          Record
        </Button>
      </div>
    </Dialog>
  );
}
