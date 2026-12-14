"use client";

import { useQuery } from "@tanstack/react-query";
import { AlertTriangle, ArrowLeft, ArrowRight, Check, MapPin, Pencil, Plus, Rocket, Trash2 } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useMemo, useState } from "react";
import { toast } from "sonner";
import { MapView } from "@/components/map/map-view";
import { PlacePickerDialog } from "@/components/map/place-search";
import { celebrate } from "@/components/motion/celebrate";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Field, Input } from "@/components/ui/input";
import { PhotoPicker, type UploadedPhoto } from "@/components/ui/photo-picker";
import { Skeleton } from "@/components/ui/skeleton";
import { TIER_META } from "@/components/ui/status";
import { shipmentsApi } from "@/lib/api/endpoints/shipments";
import { ApiError } from "@/lib/api/http";
import type { DraftInput, PackageItem, PickedPlace, SpeedTier } from "@/lib/api/types";
import { formatDistance, formatMinutes, formatPaise, formatSize, formatWeight, toLocalInput } from "@/lib/format";
import { decodePolyline } from "@/lib/geo/polyline";
import { cn, newIdempotencyKey } from "@/lib/utils";
import { normalizePhone } from "@/lib/validators";
import { roles, useMe } from "@/hooks/use-me";
import { categoryOf } from "./catalog";
import { ItemEditor } from "./item-editor";
import { MoneyRows } from "./parts";

const STEPS = ["Route", "Parcel", "Speed", "Review"] as const;

interface End {
  place: PickedPlace | null;
  address: string;
  name: string;
  phone: string;
}

function defaultTimes() {
  const now = Date.now();
  return { pickupAt: toLocalInput(new Date(now + 30 * 60_000)), deliverBy: toLocalInput(new Date(now + 26 * 3_600_000)) };
}

export function CreateWizard() {
  const router = useRouter();
  const { data: me } = useMe();
  const [step, setStep] = useState(0);
  const [dir, setDir] = useState(1);
  const [pickup, setPickup] = useState<End>({ place: null, address: "", name: "", phone: "" });
  const [drop, setDrop] = useState<End>({ place: null, address: "", name: "", phone: "" });
  const [picking, setPicking] = useState<"pickup" | "drop" | null>(null);
  const [items, setItems] = useState<PackageItem[]>([]);
  const [editing, setEditing] = useState<{ index: number | null } | null>(null);
  const [photos, setPhotos] = useState<UploadedPhoto[]>([]);
  const [tier, setTier] = useState<SpeedTier>("NORMAL");
  const [times, setTimes] = useState(defaultTimes);
  const [accepted, setAccepted] = useState<string[]>([]);
  const [publishing, setPublishing] = useState(false);
  const [draftId, setDraftId] = useState<string | null>(null);
  const [idemKey] = useState(() => newIdempotencyKey());
  const [error, setError] = useState<string | null>(null);

  const pickupName = pickup.name || roles.displayName(me);
  const pickupPhone = pickup.phone || me?.phone || "";
  const totalWeight = items.reduce((s, i) => s + i.weightG * i.quantity, 0);

  const quote = useQuery({
    queryKey: ["quote", pickup.place?.point, drop.place?.point, totalWeight],
    queryFn: () => shipmentsApi.quote(pickup.place!.point, drop.place!.point, Math.max(totalWeight, 100)),
    enabled: Boolean(pickup.place && drop.place),
  });
  const declarations = useQuery({ queryKey: ["declarations"], queryFn: shipmentsApi.declarations, staleTime: 3_600_000 });
  const route = useMemo(() => decodePolyline(quote.data?.routePolyline), [quote.data?.routePolyline]);
  const chosenQuote = quote.data?.tiers.find((t) => t.tier === tier);

  const routeError =
    !pickup.place || !drop.place
      ? "Choose both pickup and drop."
      : !drop.name.trim()
        ? "Add the receiver's name."
        : !normalizePhone(drop.phone)
          ? "Add the receiver's mobile number."
          : !pickupName.trim() || !normalizePhone(pickupPhone)
            ? "Add a pickup contact."
            : quote.isError
              ? ApiError.from(quote.error).message
              : null;
  const parcelError = items.length === 0 ? "Add at least one item." : photos.length === 0 ? "Add at least one photo of the parcel." : null;
  const speedError = new Date(times.deliverBy) <= new Date(times.pickupAt) ? "Deliver-by must be after pickup." : null;
  const reviewError = declarations.data && accepted.length < declarations.data.items.length ? "Accept the declarations to publish." : null;
  const stepError = [routeError, parcelError, speedError, reviewError][step];

  function go(to: number) {
    setDir(to > step ? 1 : -1);
    setStep(to);
    setError(null);
  }

  function draft(): DraftInput {
    return {
      speedTier: tier,
      pickup: {
        location: pickup.place!.point,
        address: pickup.address.trim() || pickup.place!.address,
        label: pickup.place!.label,
        contactName: pickupName.trim(),
        contactPhone: normalizePhone(pickupPhone)!,
      },
      drop: {
        location: drop.place!.point,
        address: drop.address.trim() || drop.place!.address,
        label: drop.place!.label,
        contactName: drop.name.trim(),
        contactPhone: normalizePhone(drop.phone)!,
      },
      preferredPickupAt: new Date(times.pickupAt).toISOString(),
      deliverBy: new Date(times.deliverBy).toISOString(),
      items,
    };
  }

  async function publish() {
    if (!declarations.data) return;
    setPublishing(true);
    setError(null);
    try {
      let id = draftId;
      let current = id ? await shipmentsApi.update(id, draft()) : await shipmentsApi.create(draft(), idemKey);
      id = current.id;
      setDraftId(id);
      const attached = new Set(current.photos.map((p) => p.mediaId));
      for (const p of photos) if (!attached.has(p.mediaId)) current = await shipmentsApi.addPhoto(id, p.mediaId);
      await shipmentsApi.acceptDeclarations(id, accepted, declarations.data.version);
      const published = await shipmentsApi.publish(id);
      void celebrate("fireworks");
      toast.success("Your parcel is live!", { description: "It's on every partner's open board now." });
      router.replace(`/send/${published.id}`);
    } catch (e) {
      const err = ApiError.from(e);
      setError(err.code === "KYC_REQUIRED" ? "Verify your identity before sending a parcel." : err.message);
    } finally {
      setPublishing(false);
    }
  }

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <div>
        <Link href="/send" className="inline-flex items-center gap-1.5 text-sm font-semibold text-muted hover:text-foreground">
          <ArrowLeft className="size-4" /> Your parcels
        </Link>
        <h1 className="mt-2 font-display text-3xl font-bold tracking-tight">Send a parcel</h1>
      </div>

      {me && me.kycStatus !== "VERIFIED" ? (
        <motion.div initial={{ opacity: 0, y: -8 }} animate={{ opacity: 1, y: 0 }} className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-pack-500/40 bg-pack-500/10 p-4 text-sm">
          <span className="flex items-center gap-2 font-medium">
            <AlertTriangle className="size-4 text-pack-600" /> Verify your identity once before your first parcel goes live.
          </span>
          <Button asChild size="sm" variant="pack">
            <Link href="/account/kyc?next=/send/new">Verify now</Link>
          </Button>
        </motion.div>
      ) : null}

      {/* progress */}
      <div className="glass flex items-center gap-2 rounded-2xl p-2">
        {STEPS.map((label, i) => (
          <button
            key={label}
            onClick={() => i < step && go(i)}
            className={cn("relative flex flex-1 items-center justify-center gap-2 rounded-xl py-2.5 text-sm font-semibold transition", i === step ? "text-white" : i < step ? "text-brand-600 dark:text-brand-300" : "text-muted")}
          >
            {i === step ? <motion.span layoutId="wizard-step" className="absolute inset-0 rounded-xl bg-brand-gradient shadow-glow" /> : null}
            <span className={cn("relative grid size-6 place-items-center rounded-full text-xs", i < step ? "bg-brand-500 text-white" : i === step ? "bg-white/25" : "bg-foreground/10")}>
              {i < step ? <Check className="size-3.5" /> : i + 1}
            </span>
            <span className="relative hidden sm:inline">{label}</span>
          </button>
        ))}
      </div>

      <AnimatePresence mode="wait" custom={dir} initial={false}>
        <motion.div
          key={step}
          custom={dir}
          initial={{ opacity: 0, x: dir * 40 }}
          animate={{ opacity: 1, x: 0 }}
          exit={{ opacity: 0, x: dir * -40 }}
          transition={{ duration: 0.3, ease: [0.22, 1, 0.36, 1] }}
        >
          {step === 0 ? (
            <div className="grid gap-5 lg:grid-cols-[1fr_1.1fr]">
              <div className="space-y-4">
                <EndCard
                  kind="pickup"
                  end={pickup}
                  onPick={() => setPicking("pickup")}
                  onChange={setPickup}
                  namePlaceholder={roles.displayName(me) || "Your name"}
                  phonePlaceholder={me?.phone ?? "+91…"}
                />
                <EndCard kind="drop" end={drop} onPick={() => setPicking("drop")} onChange={setDrop} namePlaceholder="Receiver's name" phonePlaceholder="Receiver's mobile" />
              </div>
              <Card className="overflow-hidden p-2">
                <MapView
                  className="h-80 lg:h-full lg:min-h-96"
                  lines={route.length ? [{ id: "route", path: route }] : []}
                  animateAlong={route.length ? route : undefined}
                  markers={[
                    ...(pickup.place ? [{ id: "p", point: pickup.place.point, kind: "pickup" as const, label: pickup.place.label }] : []),
                    ...(drop.place ? [{ id: "d", point: drop.place.point, kind: "drop" as const, label: drop.place.label }] : []),
                  ]}
                />
                {quote.data ? (
                  <p className="px-3 py-2 text-sm text-muted">
                    {formatDistance(quote.data.routeDistanceM)} · about {formatMinutes(quote.data.routeDurationS / 60)} on the road
                  </p>
                ) : null}
              </Card>
            </div>
          ) : step === 1 ? (
            <div className="grid gap-5 lg:grid-cols-2">
              <Card className="p-5">
                <div className="mb-4 flex items-center justify-between">
                  <h2 className="font-display text-lg font-semibold">What are you sending?</h2>
                  <Button size="sm" variant="secondary" onClick={() => setEditing({ index: null })} disabled={items.length >= 10}>
                    <Plus /> Add item
                  </Button>
                </div>
                {items.length === 0 ? (
                  <button onClick={() => setEditing({ index: null })} className="grid w-full place-items-center gap-2 rounded-2xl border-2 border-dashed border-border py-10 text-sm text-muted hover:border-brand-500/50">
                    <span className="text-3xl">📦</span> Add the first item
                  </button>
                ) : (
                  <ul className="space-y-2">
                    <AnimatePresence initial={false}>
                      {items.map((it, i) => (
                        <motion.li key={i} layout initial={{ opacity: 0, scale: 0.95 }} animate={{ opacity: 1, scale: 1 }} exit={{ opacity: 0, x: 40 }} className="flex items-center gap-3 rounded-2xl border border-border p-3">
                          <span className="text-2xl">{categoryOf(it.category).emoji}</span>
                          <div className="min-w-0 flex-1">
                            <p className="truncate text-sm font-semibold">{it.contentBrief}</p>
                            <p className="text-xs text-muted">
                              {formatWeight(it.weightG)} · {formatSize(it.lengthMm, it.widthMm, it.heightMm)} {it.quantity > 1 ? `· ×${it.quantity}` : ""} {it.fragile ? "· fragile" : ""}
                            </p>
                          </div>
                          <button aria-label="Edit item" onClick={() => setEditing({ index: i })} className="rounded-lg p-2 text-muted hover:bg-foreground/5">
                            <Pencil className="size-4" />
                          </button>
                          <button aria-label="Remove item" onClick={() => setItems(items.filter((_, j) => j !== i))} className="rounded-lg p-2 text-muted hover:bg-rose-500/10 hover:text-rose-500">
                            <Trash2 className="size-4" />
                          </button>
                        </motion.li>
                      ))}
                    </AnimatePresence>
                  </ul>
                )}
                {items.length ? <p className="mt-3 text-right text-sm text-muted">Total {formatWeight(totalWeight)}</p> : null}
              </Card>
              <Card className="p-5">
                <h2 className="font-display text-lg font-semibold">Photos of the parcel</h2>
                <p className="mb-4 mt-1 text-sm text-muted">Partners check the parcel against these at pickup. Up to 5.</p>
                <PhotoPicker purpose="PACKAGE" photos={photos} onChange={setPhotos} max={5} at={pickup.place?.point} />
              </Card>
            </div>
          ) : step === 2 ? (
            <div className="space-y-5">
              <div className="grid gap-4 md:grid-cols-3">
                {quote.isPending
                  ? [0, 1, 2].map((i) => <Skeleton key={i} className="h-44 rounded-xl3" />)
                  : quote.data?.tiers.map((t) => {
                      const meta = TIER_META[t.tier];
                      const on = t.tier === tier;
                      return (
                        <motion.button
                          key={t.tier}
                          whileHover={{ y: -4 }}
                          whileTap={{ scale: 0.98 }}
                          onClick={() => setTier(t.tier)}
                          className={cn("glass relative overflow-hidden rounded-xl3 p-5 text-left transition", on ? "gradient-border shadow-glow" : "hover:border-brand-500/30")}
                        >
                          {on ? <motion.span layoutId="tier-check" className="absolute right-4 top-4 grid size-6 place-items-center rounded-full bg-brand-500 text-white"><Check className="size-4" /></motion.span> : null}
                          <span className="text-3xl">{meta.emoji}</span>
                          <p className="mt-3 font-display text-lg font-bold">{meta.label}</p>
                          <p className="text-xs text-muted">{meta.blurb}</p>
                          <p className="mt-4 font-display text-3xl font-extrabold">{formatPaise(t.totalPaise)}</p>
                          <p className="text-xs text-muted">about {formatMinutes(t.expectedTransitMinutes)} in transit</p>
                        </motion.button>
                      );
                    })}
              </div>
              <Card className="grid gap-4 p-5 sm:grid-cols-2">
                <Field label="Ready for pickup from">
                  <Input type="datetime-local" value={times.pickupAt} onChange={(e) => setTimes({ ...times, pickupAt: e.target.value })} />
                </Field>
                <Field label="Deliver by" error={speedError}>
                  <Input type="datetime-local" value={times.deliverBy} onChange={(e) => setTimes({ ...times, deliverBy: e.target.value })} />
                </Field>
              </Card>
            </div>
          ) : (
            <div className="grid gap-5 lg:grid-cols-[1.2fr_1fr]">
              <Card className="space-y-5 p-5">
                <h2 className="font-display text-lg font-semibold">Check and publish</h2>
                <div className="grid gap-3 text-sm sm:grid-cols-2">
                  <Summary label="Pickup" value={pickup.place?.label} sub={`${pickupName} · ${pickupPhone}`} />
                  <Summary label="Drop" value={drop.place?.label} sub={`${drop.name} · ${drop.phone}`} />
                  <Summary label="Parcel" value={`${items.length} item${items.length > 1 ? "s" : ""} · ${formatWeight(totalWeight)}`} sub={`${photos.length} photo${photos.length > 1 ? "s" : ""}`} />
                  <Summary label="Speed" value={`${TIER_META[tier].emoji} ${TIER_META[tier].label}`} sub={`by ${new Date(times.deliverBy).toLocaleString("en-IN", { dateStyle: "medium", timeStyle: "short" })}`} />
                </div>
                <div className="space-y-2">
                  {declarations.data?.items.map((d) => {
                    const on = accepted.includes(d.code);
                    return (
                      <label key={d.code} className={cn("flex cursor-pointer gap-3 rounded-2xl border p-4 text-sm transition", on ? "border-brand-500/50 bg-brand-500/5" : "border-border")}>
                        <input
                          type="checkbox"
                          className="mt-0.5 size-4 accent-emerald-500"
                          checked={on}
                          onChange={() => setAccepted(on ? accepted.filter((c) => c !== d.code) : [...accepted, d.code])}
                        />
                        <span>{d.text}</span>
                      </label>
                    );
                  })}
                </div>
              </Card>
              <Card className="h-fit space-y-4 p-5">
                <h3 className="font-display font-semibold">Price</h3>
                {chosenQuote ? (
                  <MoneyRows rows={[["Delivery charge", chosenQuote.deliveryChargePaise], ["Platform fee", chosenQuote.platformFeePaise]]} total={["Total", chosenQuote.totalPaise]} />
                ) : (
                  <Skeleton className="h-24" />
                )}
                <p className="text-xs text-muted">You pay only after every stretch of the route has a partner. Nothing is charged now.</p>
                <AnimatePresence>{error ? <motion.p initial={{ opacity: 0, height: 0 }} animate={{ opacity: 1, height: "auto" }} className="rounded-xl bg-rose-500/10 p-3 text-sm font-medium text-rose-600">{error}</motion.p> : null}</AnimatePresence>
                <Button size="lg" className="w-full" disabled={Boolean(reviewError) || !declarations.data} loading={publishing} onClick={() => void publish()}>
                  <Rocket /> Publish parcel
                </Button>
              </Card>
            </div>
          )}
        </motion.div>
      </AnimatePresence>

      <div className="flex items-center justify-between gap-3">
        <Button variant="ghost" onClick={() => go(step - 1)} disabled={step === 0}>
          <ArrowLeft /> Back
        </Button>
        {stepError ? <p className="hidden text-sm text-muted sm:block">{stepError}</p> : <span />}
        {step < STEPS.length - 1 ? (
          <Button onClick={() => go(step + 1)} disabled={Boolean(stepError) || (step === 0 && quote.isPending)}>
            Next <ArrowRight />
          </Button>
        ) : (
          <span />
        )}
      </div>

      <PlacePickerDialog
        key={picking ?? "none"}
        open={picking !== null}
        onOpenChange={(o) => !o && setPicking(null)}
        title={picking === "pickup" ? "Pickup point" : "Drop point"}
        initial={picking === "pickup" ? pickup.place : drop.place}
        onPicked={(place) => (picking === "pickup" ? setPickup({ ...pickup, place }) : setDrop({ ...drop, place }))}
      />
      {editing ? (
        <ItemEditor
          key={editing.index ?? "new"}
          open
          onOpenChange={(o) => !o && setEditing(null)}
          initial={editing.index !== null ? items[editing.index] : null}
          onSave={(item) => setItems(editing.index !== null ? items.map((x, j) => (j === editing.index ? item : x)) : [...items, item])}
        />
      ) : null}
    </div>
  );
}

function EndCard({
  kind,
  end,
  onPick,
  onChange,
  namePlaceholder,
  phonePlaceholder,
}: {
  kind: "pickup" | "drop";
  end: End;
  onPick: () => void;
  onChange: (e: End) => void;
  namePlaceholder: string;
  phonePlaceholder: string;
}) {
  return (
    <Card className="space-y-3 p-5">
      <div className="flex items-center gap-2">
        <span className={cn("grid size-8 place-items-center rounded-xl text-white", kind === "pickup" ? "bg-brand-500" : "bg-pack-500")}>
          <MapPin className="size-4" />
        </span>
        <h2 className="font-display font-semibold">{kind === "pickup" ? "Pick up from" : "Deliver to"}</h2>
      </div>
      <motion.button
        whileHover={{ scale: 1.01 }}
        whileTap={{ scale: 0.99 }}
        onClick={onPick}
        className={cn("w-full rounded-2xl border p-4 text-left transition", end.place ? "border-brand-500/40 bg-brand-500/5" : "border-dashed border-border hover:border-brand-500/50")}
      >
        {end.place ? (
          <>
            <p className="font-semibold">{end.place.label}</p>
            <p className="text-xs text-muted">{end.place.address}</p>
          </>
        ) : (
          <p className="text-sm text-muted">Search or pin on the map</p>
        )}
      </motion.button>
      <Input placeholder="House / flat, street (optional)" value={end.address} onChange={(e) => onChange({ ...end, address: e.target.value })} />
      <div className="grid grid-cols-2 gap-2">
        <Input placeholder={namePlaceholder} value={end.name} onChange={(e) => onChange({ ...end, name: e.target.value })} />
        <Input placeholder={phonePlaceholder} inputMode="tel" value={end.phone} onChange={(e) => onChange({ ...end, phone: e.target.value })} />
      </div>
    </Card>
  );
}

function Summary({ label, value, sub }: { label: string; value?: string | null; sub?: string }) {
  return (
    <div className="rounded-2xl border border-border p-3">
      <p className="text-[11px] font-semibold uppercase tracking-wider text-muted">{label}</p>
      <p className="mt-1 font-semibold">{value ?? "—"}</p>
      {sub ? <p className="text-xs text-muted">{sub}</p> : null}
    </div>
  );
}
