"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { BadgeCheck, Plus, Trash2 } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import { useState } from "react";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Dialog } from "@/components/ui/dialog";
import { Field, Input } from "@/components/ui/input";
import { partnerApi } from "@/lib/api/endpoints/partner";
import { ApiError } from "@/lib/api/http";
import type { VehicleInfo } from "@/lib/api/types";
import { cn } from "@/lib/utils";
import { VEHICLE_REG } from "@/lib/validators";
import { VEHICLE_TYPES, vehicleEmoji } from "@/features/shipments/catalog";
import { qk } from "@/hooks/use-me";

export function VehicleList({ vehicles }: { vehicles: VehicleInfo[] }) {
  const qc = useQueryClient();
  const [adding, setAdding] = useState(false);
  const remove = useMutation({
    mutationFn: (id: string) => partnerApi.removeVehicle(id),
    onSuccess: () => qc.invalidateQueries({ queryKey: qk.partnerMe }),
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  const active = vehicles.filter((v) => v.active);
  return (
    <div className="space-y-3">
      <AnimatePresence initial={false}>
        {active.map((v) => (
          <motion.div key={v.id} layout initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, x: 30 }} className="flex items-center gap-3 rounded-2xl border border-border p-3">
            <span className="grid size-12 place-items-center rounded-2xl bg-foreground/5 text-2xl">{vehicleEmoji(v.type)}</span>
            <div className="min-w-0 flex-1">
              <p className="font-semibold">{[v.color, v.name ?? v.type].filter(Boolean).join(" ")}</p>
              <p className="text-xs text-muted">{v.regNumber || "No registration"}</p>
            </div>
            {v.verified ? (
              <Badge tone="brand">
                <BadgeCheck /> Verified
              </Badge>
            ) : (
              <Badge>Unverified</Badge>
            )}
            <button aria-label="Remove vehicle" onClick={() => remove.mutate(v.id)} className="rounded-lg p-2 text-muted hover:bg-rose-500/10 hover:text-rose-500">
              <Trash2 className="size-4" />
            </button>
          </motion.div>
        ))}
      </AnimatePresence>
      <Button variant="secondary" onClick={() => setAdding(true)}>
        <Plus /> Add vehicle
      </Button>
      <AddVehicleDialog open={adding} onOpenChange={setAdding} />
    </div>
  );
}

/** Vehicles with a number plate; the backend insists on it too. */
const NEEDS_PLATE = new Set(["MOTORBIKE", "SCOOTER", "CAR", "VAN"]);

function AddVehicleDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (o: boolean) => void }) {
  const qc = useQueryClient();
  const [type, setType] = useState("SCOOTER");
  const [name, setName] = useState("");
  const [reg, setReg] = useState("");
  const [color, setColor] = useState("");
  const needsPlate = NEEDS_PLATE.has(type);
  const regOk = VEHICLE_REG.test(reg.trim()) && (!needsPlate || reg.trim() !== "");
  const m = useMutation({
    mutationFn: () => partnerApi.addVehicle({ type, name: name.trim() || undefined, regNumber: reg.trim().toUpperCase(), color: color.trim() || undefined }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: qk.partnerMe });
      toast.success("Vehicle added");
      onOpenChange(false);
      setName("");
      setReg("");
      setColor("");
    },
  });
  // shown in the form, next to the field it is about, until something changes
  const serverError = m.isError ? ApiError.from(m.error).message : null;
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title="Add a vehicle" description="Senders see the type and colour so they can spot you.">
      <div className="space-y-4">
        <div className="grid grid-cols-4 gap-2">
          {VEHICLE_TYPES.map((v) => (
            <button
              key={v.value}
              type="button"
              onClick={() => {
                setType(v.value);
                m.reset();
              }}
              className={cn("flex flex-col items-center gap-1 rounded-2xl border p-2.5 text-[11px] font-semibold transition", type === v.value ? "border-brand-500 bg-brand-500/10 shadow-glow" : "border-border hover:bg-foreground/5")}
            >
              <span className="text-2xl">{v.emoji}</span>
              {v.label}
            </button>
          ))}
        </div>
        <div className="grid grid-cols-2 gap-3">
          <Field label="Name (optional)">
            <Input value={name} onChange={(e) => setName(e.target.value)} placeholder="Activa" maxLength={80} />
          </Field>
          <Field label="Colour (optional)">
            <Input value={color} onChange={(e) => setColor(e.target.value)} placeholder="Red" maxLength={30} />
          </Field>
        </div>
        <Field
          label={needsPlate ? "Registration number" : "Registration number (optional)"}
          hint={needsPlate ? "As on the number plate." : "Leave empty for walking, bicycle, bus or train."}
          error={reg && !VEHICLE_REG.test(reg.trim()) ? "That doesn't look like a registration number" : serverError}
        >
          <Input
            value={reg}
            onChange={(e) => {
              setReg(e.target.value);
              m.reset();
            }}
            placeholder="KL 07 AB 1234"
          />
        </Field>
        <Button className="w-full" loading={m.isPending} disabled={!regOk} onClick={() => m.mutate()}>
          Add vehicle
        </Button>
      </div>
    </Dialog>
  );
}
