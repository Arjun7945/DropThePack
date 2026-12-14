"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { BadgeCheck, Briefcase, Camera, ChevronRight, Home, LogOut, MapPin, Monitor, Moon, Plus, ShieldAlert, ShieldCheck, Sun, Trash2, UserRound } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useRef, useState } from "react";
import { toast } from "sonner";
import { PlacePickerDialog } from "@/components/map/place-search";
import { Avatar } from "@/components/ui/avatar";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Dialog } from "@/components/ui/dialog";
import { Field, Input, Select } from "@/components/ui/input";
import { CardSkeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { accountApi } from "@/lib/api/endpoints/account";
import { ApiError } from "@/lib/api/http";
import type { Me, PickedPlace } from "@/lib/api/types";
import { uploadPhoto } from "@/lib/media/upload";
import { getThemeChoice, setThemeChoice, type ThemeChoice } from "@/lib/theme/theme";
import { cn } from "@/lib/utils";
import { GSTIN, normalizePhone } from "@/lib/validators";
import { signOutEverywhere } from "@/components/shell/app-shell";
import { qk, roles, useMe } from "@/hooks/use-me";

export function AccountView() {
  const me = useMe();
  if (me.isPending) return <CardSkeleton rows={5} />;
  if (me.isError || !me.data) return <ErrorState error={me.error} onRetry={() => void me.refetch()} />;
  return <Account me={me.data} />;
}

const KYC_TONE = { VERIFIED: "brand", PENDING_REVIEW: "warn", INITIATED: "warn", REJECTED: "danger", EXPIRED: "danger", NONE: "neutral" } as const;

function Account({ me }: { me: Me }) {
  const router = useRouter();
  const [signingOut, setSigningOut] = useState(false);
  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <ProfileHeader me={me} />
      <div className="grid gap-6 md:grid-cols-2">
        <Link href="/account/kyc" className="block">
          <motion.div whileHover={{ y: -3 }} className="glass flex items-center gap-4 rounded-3xl p-5">
            <span className={cn("grid size-12 place-items-center rounded-2xl text-white", me.kycStatus === "VERIFIED" ? "bg-brand-gradient" : "bg-gradient-to-br from-amber-400 to-pack-500")}>
              {me.kycStatus === "VERIFIED" ? <ShieldCheck className="size-6" /> : <ShieldAlert className="size-6" />}
            </span>
            <div className="flex-1">
              <p className="font-semibold">Identity verification</p>
              <Badge tone={KYC_TONE[me.kycStatus]}>{me.kycStatus === "NONE" ? "Not started" : me.kycStatus.replaceAll("_", " ").toLowerCase()}</Badge>
            </div>
            <ChevronRight className="size-5 text-muted" />
          </motion.div>
        </Link>
        <ThemeCard />
      </div>
      <div className="grid gap-6 md:grid-cols-2">
        <ProfileForm me={me} />
        <BusinessForm me={me} />
      </div>
      <Addresses />
      <Button
        variant="ghost"
        className="w-full text-red-600"
        loading={signingOut}
        onClick={async () => {
          setSigningOut(true);
          await signOutEverywhere();
          router.replace("/login");
        }}
      >
        <LogOut className="size-4" /> Sign out
      </Button>
    </div>
  );
}

function ProfileHeader({ me }: { me: Me }) {
  const qc = useQueryClient();
  const file = useRef<HTMLInputElement>(null);
  const photo = useMutation({
    mutationFn: async (f: File) => accountApi.update({ photoMediaId: await uploadPhoto(f, "PROFILE") }),
    onSuccess: (m) => {
      qc.setQueryData(qk.me, m);
      toast.success("Photo updated.");
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <motion.div initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} className="relative overflow-hidden rounded-xl3 bg-brand-gradient p-8 text-white shadow-glow">
      <div className="bg-dots pointer-events-none absolute inset-0 opacity-20" />
      <div className="relative flex flex-wrap items-center gap-6">
        <button type="button" onClick={() => file.current?.click()} className="group relative" aria-label="Change photo">
          <Avatar name={roles.displayName(me)} src={me.photoUrl} size={88} className="ring-4 ring-white/40" />
          <span className="absolute inset-0 grid place-items-center rounded-full bg-black/40 opacity-0 transition group-hover:opacity-100">
            <Camera className="size-6" />
          </span>
          {photo.isPending ? <span className="absolute inset-0 animate-pulse rounded-full bg-white/30" /> : null}
        </button>
        <input
          ref={file}
          type="file"
          accept="image/*"
          hidden
          onChange={(e) => {
            const f = e.target.files?.[0];
            if (f) photo.mutate(f);
            e.target.value = "";
          }}
        />
        <div>
          <h1 className="font-display text-3xl font-bold">{roles.displayName(me)}</h1>
          <p className="opacity-90">{me.phone}</p>
          <div className="mt-2 flex flex-wrap gap-2">
            {me.roles.map((r) => (
              <span key={r} className="rounded-full bg-white/20 px-2.5 py-0.5 text-xs font-semibold backdrop-blur">
                {r.toLowerCase()}
              </span>
            ))}
            {me.kycStatus === "VERIFIED" ? (
              <span className="inline-flex items-center gap-1 rounded-full bg-white/20 px-2.5 py-0.5 text-xs font-semibold">
                <BadgeCheck className="size-3.5" /> verified
              </span>
            ) : null}
          </div>
        </div>
      </div>
    </motion.div>
  );
}

function ThemeCard() {
  const [choice, setChoice] = useState<ThemeChoice>(getThemeChoice);
  const opts: { v: ThemeChoice; icon: React.ReactNode; label: string }[] = [
    { v: "light", icon: <Sun className="size-4" />, label: "Light" },
    { v: "dark", icon: <Moon className="size-4" />, label: "Dark" },
    { v: "system", icon: <Monitor className="size-4" />, label: "System" },
  ];
  return (
    <div className="glass rounded-3xl p-5">
      <p className="mb-3 font-semibold">Appearance</p>
      <div className="grid grid-cols-3 gap-2">
        {opts.map((o) => (
          <button
            key={o.v}
            type="button"
            onClick={() => {
              setChoice(o.v);
              setThemeChoice(o.v);
            }}
            className={cn("relative flex items-center justify-center gap-1.5 rounded-xl py-2 text-sm font-medium transition", choice === o.v ? "text-white" : "bg-foreground/5 text-muted hover:text-foreground")}
          >
            {choice === o.v ? <motion.span layoutId="theme-pill" className="absolute inset-0 rounded-xl bg-brand-gradient" /> : null}
            <span className="relative flex items-center gap-1.5">
              {o.icon} {o.label}
            </span>
          </button>
        ))}
      </div>
    </div>
  );
}

function ProfileForm({ me }: { me: Me }) {
  const qc = useQueryClient();
  const [name, setName] = useState(me.fullName ?? "");
  const [email, setEmail] = useState(me.email ?? "");
  const [emergency, setEmergency] = useState(me.emergencyContact ?? "");
  const save = useMutation({
    mutationFn: () => {
      const em = emergency.trim() ? normalizePhone(emergency) : null;
      if (emergency.trim() && !em) throw new ApiError("VALIDATION_FAILED", "Enter a valid 10-digit mobile number for the emergency contact.");
      return accountApi.update({ fullName: name.trim(), email: email.trim() || undefined, emergencyContact: em ?? undefined });
    },
    onSuccess: (m) => {
      qc.setQueryData(qk.me, m);
      toast.success("Profile saved.");
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  const err = save.error ? ApiError.from(save.error).fieldErrors : {};
  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2">
          <UserRound className="size-5 text-brand-500" /> Profile
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        <Field label="Full name" htmlFor="fn" error={err.fullName}>
          <Input id="fn" value={name} onChange={(e) => setName(e.target.value)} maxLength={120} />
        </Field>
        <Field label="Email" htmlFor="em" error={err.email}>
          <Input id="em" type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
        </Field>
        <Field label="Emergency contact" hint="Called only if something goes wrong on a leg." htmlFor="ec" error={err.emergencyContact}>
          <Input id="ec" inputMode="tel" value={emergency} onChange={(e) => setEmergency(e.target.value)} />
        </Field>
        <Button className="w-full" disabled={name.trim().length < 2} loading={save.isPending} onClick={() => save.mutate()}>
          Save profile
        </Button>
      </CardContent>
    </Card>
  );
}

function BusinessForm({ me }: { me: Me }) {
  const qc = useQueryClient();
  const [name, setName] = useState(me.business?.businessName ?? "");
  const [gstin, setGstin] = useState(me.business?.gstin ?? "");
  const gstOk = GSTIN.test(gstin.trim().toUpperCase());
  const save = useMutation({
    mutationFn: () => accountApi.saveBusiness(name.trim(), gstin.trim().toUpperCase() || undefined),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: qk.me });
      toast.success("Business details saved.");
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <Card>
      <CardHeader className="flex-col gap-1">
        <CardTitle className="flex items-center gap-2">
          <Briefcase className="size-5 text-pack-500" /> Business
        </CardTitle>
        <CardDescription>Shop or company? Add your GSTIN for tax invoices.</CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">
        {me.business ? <Badge tone={me.business.verificationStatus === "VERIFIED" ? "brand" : "warn"}>{me.business.verificationStatus.toLowerCase()}</Badge> : null}
        <Field label="Business name" htmlFor="bn">
          <Input id="bn" value={name} onChange={(e) => setName(e.target.value)} maxLength={160} />
        </Field>
        <Field label="GSTIN (optional)" htmlFor="gst" error={gstin && !gstOk ? "15 characters, like 29ABCDE1234F1Z5" : null}>
          <Input id="gst" value={gstin} onChange={(e) => setGstin(e.target.value.toUpperCase())} maxLength={15} />
        </Field>
        <Button variant="secondary" className="w-full" disabled={name.trim().length < 2 || !gstOk} loading={save.isPending} onClick={() => save.mutate()}>
          Save business
        </Button>
      </CardContent>
    </Card>
  );
}

function Addresses() {
  const qc = useQueryClient();
  const [adding, setAdding] = useState(false);
  const q = useQuery({ queryKey: ["addresses"], queryFn: accountApi.addresses });
  const del = useMutation({
    mutationFn: (id: string) => accountApi.deleteAddress(id),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["addresses"] }),
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <Card>
      <CardHeader className="flex-row items-center justify-between">
        <div>
          <CardTitle className="flex items-center gap-2">
            <MapPin className="size-5 text-sky-500" /> Saved places
          </CardTitle>
          <CardDescription>One tap when you post a parcel.</CardDescription>
        </div>
        <Button size="sm" variant="secondary" onClick={() => setAdding(true)}>
          <Plus className="size-4" /> Add
        </Button>
      </CardHeader>
      <CardContent>
        {q.isPending ? (
          <CardSkeleton rows={2} />
        ) : (q.data?.length ?? 0) === 0 ? (
          <p className="text-sm text-muted">No saved places yet.</p>
        ) : (
          <ul className="space-y-2">
            <AnimatePresence initial={false}>
              {q.data?.map((a) => (
                <motion.li key={a.id} layout initial={{ opacity: 0, y: 6 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, x: 30 }} className="flex items-center gap-3 rounded-2xl border border-border p-3">
                  <span className="grid size-10 place-items-center rounded-xl bg-foreground/5">
                    <Home className="size-4" />
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="font-semibold">
                      {a.label} <span className="text-xs font-normal text-muted">· {a.kind === "PICKUP" ? "pickup" : "receiver"}</span>
                    </p>
                    <p className="truncate text-xs text-muted">{a.line}</p>
                  </div>
                  <Button size="icon" variant="ghost" aria-label="Delete" onClick={() => del.mutate(a.id)}>
                    <Trash2 className="size-4" />
                  </Button>
                </motion.li>
              ))}
            </AnimatePresence>
          </ul>
        )}
      </CardContent>
      <AddAddressDialog open={adding} onOpenChange={setAdding} />
    </Card>
  );
}

function AddAddressDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (o: boolean) => void }) {
  const qc = useQueryClient();
  const [label, setLabel] = useState("Home");
  const [kind, setKind] = useState<"PICKUP" | "RECEIVER">("PICKUP");
  const [place, setPlace] = useState<PickedPlace | null>(null);
  const [picking, setPicking] = useState(false);
  const [contactName, setContactName] = useState("");
  const [contactPhone, setContactPhone] = useState("");
  const add = useMutation({
    mutationFn: () => {
      const phone = contactPhone.trim() ? normalizePhone(contactPhone) : null;
      if (contactPhone.trim() && !phone) throw new ApiError("VALIDATION_FAILED", "Enter a valid 10-digit mobile number.");
      return accountApi.addAddress({
        label: label.trim(),
        kind,
        line: place!.address,
        placeLabel: place!.label,
        point: place!.point,
        contactName: contactName.trim() || undefined,
        contactPhone: phone ?? undefined,
      });
    },
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ["addresses"] });
      toast.success("Place saved.");
      onOpenChange(false);
      setPlace(null);
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <>
      <Dialog open={open} onOpenChange={onOpenChange} title="Save a place">
        <div className="space-y-4">
          <Field label="Name" htmlFor="al">
            <Input id="al" value={label} onChange={(e) => setLabel(e.target.value)} maxLength={40} />
          </Field>
          <Field label="Used for" htmlFor="ak">
            <Select id="ak" value={kind} onChange={(e) => setKind(e.target.value as "PICKUP" | "RECEIVER")}>
              <option value="PICKUP">Picking up from here</option>
              <option value="RECEIVER">Delivering to here</option>
            </Select>
          </Field>
          <button type="button" onClick={() => setPicking(true)} className="flex w-full items-center gap-3 rounded-2xl border border-border p-3 text-left hover:border-brand-400">
            <MapPin className="size-5 text-brand-500" />
            <span className="min-w-0 flex-1 truncate">{place?.address ?? "Choose on the map"}</span>
          </button>
          {kind === "RECEIVER" ? (
            <div className="grid grid-cols-2 gap-3">
              <Field label="Contact name" htmlFor="cn">
                <Input id="cn" value={contactName} onChange={(e) => setContactName(e.target.value)} />
              </Field>
              <Field label="Contact phone" htmlFor="cp">
                <Input id="cp" inputMode="tel" value={contactPhone} onChange={(e) => setContactPhone(e.target.value)} />
              </Field>
            </div>
          ) : null}
          <Button className="w-full" disabled={!place || !label.trim()} loading={add.isPending} onClick={() => add.mutate()}>
            Save place
          </Button>
        </div>
      </Dialog>
      <PlacePickerDialog open={picking} onOpenChange={setPicking} title="Pick the place" initial={place} onPicked={setPlace} />
    </>
  );
}
