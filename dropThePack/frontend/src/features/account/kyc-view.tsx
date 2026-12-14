"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowRight, BadgeCheck, Clock, FileCheck2, Fingerprint, Landmark, ShieldAlert, Upload } from "lucide-react";
import { motion } from "motion/react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import { celebrate } from "@/components/motion/celebrate";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Field, Select } from "@/components/ui/input";
import { PhotoPicker, type UploadedPhoto } from "@/components/ui/photo-picker";
import { CardSkeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { accountApi } from "@/lib/api/endpoints/account";
import { ApiError } from "@/lib/api/http";
import type { KycDocType, KycState } from "@/lib/api/types";
import { humanize } from "@/lib/format";
import { cn } from "@/lib/utils";
import { safeNext } from "@/features/auth/login-flow";
import { qk } from "@/hooks/use-me";

const DOCS: { v: KycDocType; label: string }[] = [
  { v: "AADHAAR", label: "Aadhaar" },
  { v: "DRIVING_LICENCE", label: "Driving licence" },
  { v: "PAN", label: "PAN card" },
  { v: "VOTER_ID", label: "Voter ID" },
  { v: "PASSPORT", label: "Passport" },
];

export function KycView() {
  const qc = useQueryClient();
  const params = useSearchParams();
  const returned = params.get("status");
  const asked = params.get("next");
  // DigiLocker sends the user back without our query string, so the destination waits in this tab's storage
  const [remembered] = useState(() => (returned ? recallNext() : null));
  const next = asked ? safeNext(asked) : remembered ? safeNext(remembered) : null;
  const q = useQuery({ queryKey: qk.kyc, queryFn: accountApi.kyc });
  const announced = useRef(false);

  useEffect(() => {
    if (!returned || announced.current) return;
    announced.current = true;
    void qc.invalidateQueries({ queryKey: qk.kyc });
    void qc.invalidateQueries({ queryKey: qk.me });
    if (returned === "VERIFIED") {
      toast.success("You're verified through DigiLocker.");
      void celebrate("fireworks");
    } else if (returned === "FAILED" || returned === "REJECTED") toast.error("DigiLocker couldn't verify you. Try again or upload a document.");
  }, [returned, qc]);

  if (q.isPending) return <CardSkeleton rows={4} />;
  if (q.isError) return <ErrorState error={q.error} onRetry={() => void q.refetch()} />;
  const k = q.data;
  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <div>
        <h1 className="font-display text-3xl font-bold tracking-tight">Verify your identity</h1>
        <p className="text-muted">Everyone who sends or carries a parcel is verified. It keeps every handover accountable.</p>
      </div>
      <StatusHero k={k} />
      {k.status === "VERIFIED" ? (
        next ? (
          <Button asChild size="lg" className="w-full">
            <Link href={next}>
              Continue <ArrowRight className="size-4" />
            </Link>
          </Button>
        ) : null
      ) : k.status === "PENDING_REVIEW" ? null : (
        <div className="grid gap-6 md:grid-cols-2">
          <DigiLockerCard next={next} />
          <ManualCard />
        </div>
      )}
    </div>
  );
}

function StatusHero({ k }: { k: KycState }) {
  const meta = {
    VERIFIED: { icon: <BadgeCheck />, title: "Verified", body: k.verifiedName ? `Verified as ${k.verifiedName}${k.maskedDocNumber ? ` · ${k.maskedDocNumber}` : ""}` : "You're all set.", tone: "bg-brand-gradient" },
    PENDING_REVIEW: { icon: <Clock />, title: "Under review", body: "We're checking your document. This usually takes a few hours.", tone: "bg-gradient-to-br from-amber-400 to-pack-500" },
    INITIATED: { icon: <Fingerprint />, title: "Started", body: "Finish with DigiLocker, or upload a document instead.", tone: "bg-gradient-to-br from-sky-400 to-indigo-500" },
    REJECTED: { icon: <ShieldAlert />, title: "Not accepted", body: k.rejectReason ?? "Please try again with a clear document.", tone: "bg-gradient-to-br from-rose-400 to-red-600" },
    EXPIRED: { icon: <ShieldAlert />, title: "Expired", body: "Please verify again.", tone: "bg-gradient-to-br from-rose-400 to-red-600" },
    NONE: { icon: <Fingerprint />, title: "Not verified yet", body: "Takes about a minute with DigiLocker.", tone: "bg-gradient-to-br from-slate-400 to-slate-600" },
  }[k.status];
  return (
    <motion.div initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} className="glass flex items-center gap-5 rounded-3xl p-6">
      <motion.span
        initial={{ scale: 0, rotate: -30 }}
        animate={{ scale: 1, rotate: 0 }}
        transition={{ type: "spring", stiffness: 260, damping: 15 }}
        className={cn("grid size-16 shrink-0 place-items-center rounded-2xl text-white shadow-lg [&>svg]:size-8", meta.tone)}
      >
        {meta.icon}
      </motion.span>
      <div>
        <p className="font-display text-2xl font-bold">{meta.title}</p>
        <p className="text-muted">{meta.body}</p>
        {k.provider ? <p className="mt-1 text-xs text-muted">via {humanize(k.provider)}</p> : null}
      </div>
    </motion.div>
  );
}

const NEXT_KEY = "dtp.kyc.next";

function recallNext(): string | null {
  try {
    return window.sessionStorage.getItem(NEXT_KEY);
  } catch {
    return null;
  }
}

function rememberNext(next: string | null) {
  try {
    if (next) window.sessionStorage.setItem(NEXT_KEY, next);
    else window.sessionStorage.removeItem(NEXT_KEY);
  } catch {
    // storage blocked: the user continues from the menu
  }
}

function DigiLockerCard({ next }: { next: string | null }) {
  const start = useMutation({
    mutationFn: accountApi.startDigiLocker,
    onSuccess: (r) => {
      rememberNext(next);
      window.location.assign(r.consentUrl);
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <Card className="gradient-border">
      <CardHeader className="flex-col gap-1">
        <CardTitle className="flex items-center gap-2">
          <Landmark className="size-5 text-brand-500" /> DigiLocker
        </CardTitle>
        <CardDescription>Recommended. Instant, using the Government of India&apos;s DigiLocker. We only receive your name and a masked document number.</CardDescription>
      </CardHeader>
      <CardContent>
        <Button size="lg" className="w-full" loading={start.isPending} onClick={() => start.mutate()}>
          <Fingerprint className="size-5" /> Verify with DigiLocker
        </Button>
      </CardContent>
    </Card>
  );
}

function ManualCard() {
  const qc = useQueryClient();
  const [doc, setDoc] = useState<KycDocType>("AADHAAR");
  const [photos, setPhotos] = useState<UploadedPhoto[]>([]);
  const submit = useMutation({
    mutationFn: () => accountApi.submitManualKyc(doc, photos[0]!.mediaId),
    onSuccess: (k) => {
      qc.setQueryData(qk.kyc, k);
      void qc.invalidateQueries({ queryKey: qk.me });
      toast.success("Document sent for review.");
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <Card>
      <CardHeader className="flex-col gap-1">
        <CardTitle className="flex items-center gap-2">
          <Upload className="size-5 text-pack-500" /> Upload a document
        </CardTitle>
        <CardDescription>A clear photo of one ID. Reviewed by our team.</CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">
        <Field label="Document" htmlFor="doc">
          <Select id="doc" value={doc} onChange={(e) => setDoc(e.target.value as KycDocType)}>
            {DOCS.map((d) => (
              <option key={d.v} value={d.v}>
                {d.label}
              </option>
            ))}
          </Select>
        </Field>
        <PhotoPicker purpose="KYC" photos={photos} onChange={setPhotos} max={1} label="Document photo" />
        <Button variant="secondary" className="w-full" disabled={photos.length === 0} loading={submit.isPending} onClick={() => submit.mutate()}>
          <FileCheck2 className="size-4" /> Submit for review
        </Button>
      </CardContent>
    </Card>
  );
}
