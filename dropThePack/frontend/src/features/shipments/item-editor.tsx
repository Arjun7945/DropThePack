"use client";

import { useState } from "react";
import { Button } from "@/components/ui/button";
import { Dialog } from "@/components/ui/dialog";
import { Field, Input, Textarea } from "@/components/ui/input";
import { Switch } from "@/components/ui/switch";
import type { PackageCategory, PackageItem } from "@/lib/api/types";
import { CATEGORIES } from "./catalog";

const blank: PackageItem = {
  category: "OTHER",
  contentBrief: "",
  weightG: 500,
  lengthMm: 300,
  widthMm: 200,
  heightMm: 100,
  quantity: 1,
  declaredValuePaise: null,
  fragile: false,
  handlingNotes: null,
};

/** Add or edit one item of the parcel. Sizes are entered in cm and kg, stored in mm and g. */
export function ItemEditor({
  open,
  onOpenChange,
  initial,
  onSave,
}: {
  open: boolean;
  onOpenChange: (o: boolean) => void;
  initial?: PackageItem | null;
  onSave: (item: PackageItem) => void;
}) {
  const start = initial ?? blank;
  const [category, setCategory] = useState<PackageCategory>(start.category);
  const [brief, setBrief] = useState(start.contentBrief);
  const [kg, setKg] = useState(String(start.weightG / 1000));
  const [l, setL] = useState(String(start.lengthMm / 10));
  const [w, setW] = useState(String(start.widthMm / 10));
  const [h, setH] = useState(String(start.heightMm / 10));
  const [qty, setQty] = useState(String(start.quantity));
  const [value, setValue] = useState(start.declaredValuePaise ? String(start.declaredValuePaise / 100) : "");
  const [fragile, setFragile] = useState(start.fragile);
  const [notes, setNotes] = useState(start.handlingNotes ?? "");
  const [error, setError] = useState<string | null>(null);

  function save() {
    const weightG = Math.round(Number(kg) * 1000);
    const dims = [l, w, h].map((v) => Math.round(Number(v) * 10));
    const quantity = Math.round(Number(qty));
    if (brief.trim().length < 10) return setError("Describe the contents in at least 10 characters.");
    if (!(weightG >= 1 && weightG <= 30000)) return setError("Weight must be between 0.001 and 30 kg.");
    if (dims.some((d) => !(d >= 1 && d <= 2000))) return setError("Each side must be between 0.1 and 200 cm.");
    if (!(quantity >= 1 && quantity <= 20)) return setError("Quantity must be 1 to 20.");
    onSave({
      category,
      contentBrief: brief.trim(),
      weightG,
      lengthMm: dims[0],
      widthMm: dims[1],
      heightMm: dims[2],
      quantity,
      declaredValuePaise: value ? Math.round(Number(value) * 100) : null,
      fragile,
      handlingNotes: notes.trim() || null,
    });
    onOpenChange(false);
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange} title={initial ? "Edit item" : "Add an item"} description="Partners see this before they accept.">
      <div className="space-y-4">
        <div className="grid grid-cols-4 gap-2">
          {CATEGORIES.map((c) => (
            <button
              key={c.value}
              type="button"
              onClick={() => setCategory(c.value)}
              className={`flex flex-col items-center gap-1 rounded-2xl border p-2.5 text-center text-[11px] font-semibold transition ${category === c.value ? "border-brand-500 bg-brand-500/10 shadow-glow" : "border-border hover:bg-foreground/5"}`}
            >
              <span className="text-xl">{c.emoji}</span>
              <span className="line-clamp-1">{c.label.split(" (")[0]}</span>
            </button>
          ))}
        </div>
        <Field label="What's inside">
          <Textarea value={brief} onChange={(e) => setBrief(e.target.value)} placeholder="e.g. Two cotton shirts, folded" maxLength={500} className="min-h-20" />
        </Field>
        <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
          <Field label="Weight (kg)">
            <Input inputMode="decimal" value={kg} onChange={(e) => setKg(e.target.value)} />
          </Field>
          <Field label="Length (cm)">
            <Input inputMode="decimal" value={l} onChange={(e) => setL(e.target.value)} />
          </Field>
          <Field label="Width (cm)">
            <Input inputMode="decimal" value={w} onChange={(e) => setW(e.target.value)} />
          </Field>
          <Field label="Height (cm)">
            <Input inputMode="decimal" value={h} onChange={(e) => setH(e.target.value)} />
          </Field>
        </div>
        <div className="grid grid-cols-2 gap-3">
          <Field label="Quantity">
            <Input inputMode="numeric" value={qty} onChange={(e) => setQty(e.target.value)} />
          </Field>
          <Field label="Value (₹, optional)">
            <Input inputMode="decimal" value={value} onChange={(e) => setValue(e.target.value)} placeholder="0" />
          </Field>
        </div>
        <div className="flex items-center justify-between rounded-2xl border border-border p-3">
          <div>
            <p className="text-sm font-semibold">Fragile</p>
            <p className="text-xs text-muted">Partners handle it with extra care.</p>
          </div>
          <Switch checked={fragile} onCheckedChange={setFragile} label="Fragile" />
        </div>
        <Field label="Handling notes (optional)">
          <Input value={notes} onChange={(e) => setNotes(e.target.value)} placeholder="Keep upright" maxLength={200} />
        </Field>
        {error ? <p className="text-sm font-medium text-rose-500">{error}</p> : null}
        <Button className="w-full" onClick={save}>
          {initial ? "Save item" : "Add item"}
        </Button>
      </div>
    </Dialog>
  );
}
