"use client";

import { useState } from "react";
import { Button } from "@/components/ui/button";
import { Field, Input, Textarea } from "@/components/ui/input";
import type { CapacityInput, PartnerProfileInfo, TravelMode } from "@/lib/api/types";
import { cn } from "@/lib/utils";
import { TRAVEL_MODES } from "@/features/shipments/catalog";

/** How the partner usually travels and what they can carry. Sizes in cm/kg on screen, mm/g on the wire. */
export function CapacityForm({
  initial,
  handlingLimits,
  submitLabel,
  busy,
  onSubmit,
}: {
  initial?: PartnerProfileInfo | null;
  handlingLimits?: string | null;
  submitLabel: string;
  busy?: boolean;
  onSubmit: (input: CapacityInput) => void;
}) {
  const [mode, setMode] = useState<TravelMode>(initial?.defaultMode ?? "MOTORBIKE");
  const [kg, setKg] = useState(String((initial?.maxWeightG ?? 10000) / 1000));
  const [l, setL] = useState(String((initial?.maxLengthMm ?? 600) / 10));
  const [w, setW] = useState(String((initial?.maxWidthMm ?? 400) / 10));
  const [h, setH] = useState(String((initial?.maxHeightMm ?? 400) / 10));
  const [parcels, setParcels] = useState(String(initial?.maxParcels ?? 3));
  const [limits, setLimits] = useState(handlingLimits ?? "");
  const [error, setError] = useState<string | null>(null);

  return (
    <form
      className="space-y-5"
      onSubmit={(e) => {
        e.preventDefault();
        const input: CapacityInput = {
          defaultMode: mode,
          maxWeightG: Math.round(Number(kg) * 1000),
          maxLengthMm: Math.round(Number(l) * 10),
          maxWidthMm: Math.round(Number(w) * 10),
          maxHeightMm: Math.round(Number(h) * 10),
          maxParcels: Math.round(Number(parcels)),
          handlingLimits: limits.trim() || null,
        };
        if (!(input.maxWeightG >= 100 && input.maxWeightG <= 30000)) return setError("Weight must be 0.1 to 30 kg.");
        if ([input.maxLengthMm, input.maxWidthMm, input.maxHeightMm].some((d) => !(d >= 10 && d <= 3000))) return setError("Sizes must be 1 to 300 cm.");
        if (!(input.maxParcels >= 1 && input.maxParcels <= 20)) return setError("Parcels at once must be 1 to 20.");
        setError(null);
        onSubmit(input);
      }}
    >
      <div>
        <p className="mb-2 text-xs font-semibold uppercase tracking-wider text-muted">How you usually travel</p>
        <div className="grid grid-cols-3 gap-2 sm:grid-cols-7">
          {TRAVEL_MODES.map((m) => (
            <button
              type="button"
              key={m.value}
              onClick={() => setMode(m.value)}
              className={cn("flex flex-col items-center gap-1 rounded-2xl border p-3 text-[11px] font-semibold transition", mode === m.value ? "border-brand-500 bg-brand-500/10 shadow-glow" : "border-border hover:bg-foreground/5")}
            >
              <span className="text-2xl">{m.emoji}</span>
              {m.label.split(" /")[0]}
            </button>
          ))}
        </div>
      </div>
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-5">
        <Field label="Max kg">
          <Input inputMode="decimal" value={kg} onChange={(e) => setKg(e.target.value)} />
        </Field>
        <Field label="Length cm">
          <Input inputMode="decimal" value={l} onChange={(e) => setL(e.target.value)} />
        </Field>
        <Field label="Width cm">
          <Input inputMode="decimal" value={w} onChange={(e) => setW(e.target.value)} />
        </Field>
        <Field label="Height cm">
          <Input inputMode="decimal" value={h} onChange={(e) => setH(e.target.value)} />
        </Field>
        <Field label="At once">
          <Input inputMode="numeric" value={parcels} onChange={(e) => setParcels(e.target.value)} />
        </Field>
      </div>
      <Field label="Anything you won't carry? (optional)">
        <Textarea value={limits} onChange={(e) => setLimits(e.target.value)} maxLength={300} className="min-h-16" placeholder="e.g. No glass items" />
      </Field>
      {error ? <p className="text-sm font-medium text-rose-500">{error}</p> : null}
      <Button type="submit" loading={busy}>
        {submitLabel}
      </Button>
    </form>
  );
}
